package dev.archiver.core

import java.io.File
import java.io.IOException
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit

/** Takes an item from scans to text and English. Safe to stop at any point and call again. */
class Pipeline(private val store: Store, private val api: SarvamApi, private val temp: File, private val pollMs: Long = 3000) {
    enum class Outcome { DONE, TRY_LATER, FAILED }

    private class Superseded : CancellationException("The item was deleted or queued again")

    suspend fun process(id: String): Outcome {
        val run = store.get(id)?.run ?: return Outcome.DONE
        if (store.get(id)?.status == Status.READY) return Outcome.DONE
        return try {
            read(id, run)
            translate(id, run)
            change(id, run, "Read and ready") { it.copy(status = Status.READY, error = null) }
            Outcome.DONE
        } catch (_: Superseded) {
            Outcome.DONE
        } catch (e: SarvamException) {
            when (e.kind) {
                SarvamException.Kind.BUSY, SarvamException.Kind.SERVER -> Outcome.TRY_LATER
                else -> fail(id, run, e.detail)
            }
        } catch (e: PageReadFailure) {
            fail(id, run, e.message!!)
        } catch (_: IOException) {
            Outcome.TRY_LATER
        }
    }

    /** Called when retries are exhausted, so an item never sits in "reading" for ever. */
    fun giveUp(id: String) {
        val item = store.get(id) ?: return
        if (item.status != Status.READY) fail(id, item.run, "Could not reach Sarvam. Check the connection and try again.")
    }

    private fun fail(id: String, run: Int, why: String): Outcome {
        store.update(id, "Stopped: $why") { if (it.run == run) it.copy(status = Status.FAILED, error = why) else it }
        return Outcome.FAILED
    }

    private class PageReadFailure(message: String) : Exception(message)

    private fun change(id: String, run: Int, event: String? = null, f: (Item) -> Item): Item {
        if (store.get(id)?.run != run) throw Superseded()
        return store.update(id, event) { if (it.run == run) f(it) else it }?.takeIf { it.run == run } ?: throw Superseded()
    }

    private suspend fun read(id: String, run: Int) {
        var item = change(id, run) { it.copy(status = Status.READING, error = null) }
        for (index in item.batches.indices) {
            var batch = item.batches[index]
            if (batch.done) continue
            fun save(b: Batch) { item = change(id, run) { it.copy(batches = it.batches.mapIndexed { i, old -> if (i == index) b else old }) }; batch = b }
            if (batch.jobId == null) {
                val zip = zip(item, batch)
                try { save(batch.copy(jobId = api.submitParse(zip, item.lang, item.contentType, "$id-$run-$index-${batch.attempt}"))) }
                finally { zip.delete() }
            }
            val jobId = batch.jobId!!
            var status = api.parseStatus(jobId)
            while (!status.terminal) { delay(pollMs); change(id, run) { it }; status = api.parseStatus(jobId) }
            if (!status.hasResults) {
                // Forget the job, so "Try again" submits afresh.
                change(id, run) { it.copy(batches = it.batches.mapIndexed { i, b -> if (i == index) b.copy(jobId = null, attempt = b.attempt + 1) else b }) }
                throw PageReadFailure("Sarvam could not read pages ${batch.first} to ${batch.first + batch.count - 1}.")
            }
            pagesOf(api.parseResults(jobId), batch).forEach { if (!store.saveText(id, run, it)) throw Superseded() }
            save(batch.copy(done = true))
        }
    }

    private fun zip(item: Item, batch: Batch): File {
        temp.mkdirs()
        val file = File.createTempFile("pages", ".zip", temp)
        ZipOutputStream(file.outputStream().buffered()).use { zip ->
            zip.setLevel(0) // JPEGs do not shrink
            for (n in batch.first until batch.first + batch.count) {
                val page = item.pages[n - 1]
                zip.putNextEntry(ZipEntry(page.image.substringAfterLast('/')))
                store.pageFile(item.id, page).inputStream().use { it.copyTo(zip) }
                zip.closeEntry()
            }
        }
        return file
    }

    /** Maps results to our page numbers, whether the archive came back as one document or one per page. */
    private fun pagesOf(results: ParseResults, batch: Batch): List<PageText> {
        val docs = results.documents.map { it.pages.orEmpty() }
        val found = HashMap<Int, ParsedPage>()
        if (docs.size == batch.count && docs.all { it.size <= 1 }) docs.forEachIndexed { i, d -> d.firstOrNull()?.let { found[i] = it } }
        else docs.flatten().forEach { found[it.page_num - 1] = it }
        return (0 until batch.count).map { i ->
            val page = found[i]
            val number = batch.first + i
            val blocks = page?.blocks.orEmpty().sortedBy { it.reading_order ?: Int.MAX_VALUE }.mapIndexedNotNull { n, b ->
                val text = b.text?.trim().orEmpty()
                if (text.isEmpty()) null
                else Block(b.block_id.ifEmpty { "b${n + 1}" }, b.layout_tag ?: "paragraph", text,
                    b.bbox_norm?.takeIf { it.size == 4 && it[2] > it[0] && it[3] > it[1] }?.map { it.coerceIn(0f, 1f) }.orEmpty())
            }
            PageText(number, blocks, failed = page == null || page.status in setOf("failed", "error"))
        }
    }

    private suspend fun translate(id: String, run: Int) {
        var item = store.get(id) ?: throw Superseded()
        if (!item.needsEnglish) return
        item = change(id, run) { it.copy(status = Status.TRANSLATING) }
        val gate = Semaphore(4)
        for (page in item.pages) {
            val text = store.text(id, page.number) ?: continue
            if (text.blocks.any { it.english == null && !it.translationFailed }) {
                val done = coroutineScope {
                    text.blocks.map { b -> async { if (b.english != null || b.translationFailed) b else gate.withPermit { english(b, item) } } }.awaitAll()
                }
                if (!store.saveText(id, run, text.copy(blocks = done))) throw Superseded()
            }
            change(id, run) { it.copy(translatedPages = page.number) }
        }
    }

    private suspend fun english(b: Block, item: Item): Block = try {
        when {
            !Text.hasWords(Text.strip(b.text)) -> b.copy(english = b.text)
            b.kind == BlockKind.TABLE && Text.tableRows(b.text).isNotEmpty() -> {
                val rows = Text.tableRows(b.text).map { row ->
                    row.map { if (Text.hasWords(it)) api.translate(it, item.lang, item.style) else it }
                }
                b.copy(english = Text.tableHtml(rows))
            }
            else -> b.copy(english = api.translate(Text.plain(b.text), item.lang, item.style))
        }
    } catch (e: SarvamException) {
        // One odd block must not sink the document; the viewer says it has no translation.
        if (e.kind == SarvamException.Kind.REJECTED) b.copy(translationFailed = true) else throw e
    }

    /** Whether [block] is read aloud on [track], and the words to speak. */
    fun spoken(block: Block, track: Track): String? {
        if (block.kind == BlockKind.FURNITURE) return null
        return block.on(track)?.let(Text::plain)?.takeIf(Text::hasWords)
    }

    /** Returns the block's audio, making and saving it on first use. */
    suspend fun speak(item: Item, page: Int, index: Int, track: Track): File? {
        val file = store.audioFile(item.id, page, index, track)
        if (file.exists()) return file
        val block = store.text(item.id, page)?.blocks?.getOrNull(index) ?: return null
        val words = spoken(block, track) ?: return null
        val language = if (track == Track.ENGLISH) Language.ENGLISH else item.lang
        if (language.voice == null) return null
        return store.saveAudio(item.id, item.run, page, index, track, api.speak(words, language))
    }
}
