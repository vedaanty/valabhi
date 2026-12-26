package dev.valabhi.core

import java.io.File
import java.io.IOException
import java.util.concurrent.ConcurrentHashMap
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.sync.withPermit

/** Takes an item from scans to text, English and a catalogue draft. Safe to stop at any point and call again. */
class Pipeline(
    private val store: Store, private val api: SarvamApi, private val temp: File,
    private val pollMs: Long = 2000, private val pollLimitMs: Long = 8 * 60_000,
) {
    enum class Outcome { DONE, TRY_LATER, FAILED }

    private class Superseded : CancellationException("The item was deleted or queued again")
    private class PageReadFailure(message: String) : Exception(message)

    private val locks = ConcurrentHashMap<String, Mutex>()
    private fun lock(key: String) = locks.getOrPut(key) { Mutex() }

    /** Only one run works on an item at a time; a second caller waits and then finds it done. */
    suspend fun process(id: String): Outcome = lock(id).withLock {
        val start = store.get(id) ?: return Outcome.DONE
        val run = start.run
        if (start.status == Status.READY) return Outcome.DONE
        try {
            read(id, run)
            translate(id, run)
            draft(id, run)
            change(id, run, "Read and ready") { it.copy(status = Status.READY, error = null) }
            Outcome.DONE
        } catch (_: Superseded) {
            if (store.get(id) == null) Outcome.DONE else Outcome.TRY_LATER
        } catch (e: SarvamException) {
            when (e.kind) {
                SarvamException.Kind.BUSY, SarvamException.Kind.SERVER, SarvamException.Kind.GONE, SarvamException.Kind.CONFLICT -> Outcome.TRY_LATER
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
        val finished = item.pagesRead == item.pages.size && (!item.needsEnglish || item.translatedPages == item.pages.size)
        if (finished) store.updateRun(id, item.run, "Read and ready, without a catalogue draft") { it.copy(status = Status.READY, error = null) }
        else if (item.status != Status.READY && item.status != Status.FAILED) fail(id, item.run, "Could not reach Sarvam. Check the connection and try again.")
    }

    private fun fail(id: String, run: Int, why: String): Outcome {
        try { change(id, run, "Stopped: $why") { it.copy(status = Status.FAILED, error = why) } } catch (_: Superseded) {}
        return Outcome.FAILED
    }

    private fun change(id: String, run: Int, event: String? = null, f: (Item) -> Item): Item =
        store.updateRun(id, run, event, f) ?: throw Superseded()

    private suspend fun read(id: String, run: Int) {
        var item = change(id, run) { it.copy(status = Status.READING, error = null) }
        for (index in item.batches.indices) {
            fun batch() = item.batches[index]
            fun save(b: Batch) { item = change(id, run) { it.copy(batches = it.batches.mapIndexed { i, old -> if (i == index) b else old }) } }
            /** The next submission must be a new job. */
            fun forget() = save(batch().copy(jobId = null, attempt = batch().attempt + 1))
            if (batch().done) continue
            if (batch().jobId == null) {
                val zip = zip(item, batch())
                try {
                    save(batch().copy(jobId = api.submitParse(zip, item.lang, item.contentType, "$id-$run-$index-${batch().attempt}")))
                } catch (e: SarvamException) {
                    if (e.kind == SarvamException.Kind.CONFLICT || e.kind == SarvamException.Kind.REJECTED) forget()
                    throw e
                } finally { zip.delete() }
            }
            val jobId = batch().jobId!!
            val pages = "pages ${batch().first} to ${batch().first + batch().count - 1}"
            val results = try {
                var status = api.parseStatus(jobId)
                var waited = 0L
                while (!status.terminal) {
                    if (waited >= pollLimitMs) throw SarvamException(SarvamException.Kind.BUSY, "Sarvam is still reading $pages.")
                    delay(pollMs); waited += pollMs
                    change(id, run) { it }
                    status = api.parseStatus(jobId)
                }
                if (!status.hasResults) { forget(); throw PageReadFailure("Sarvam could not read $pages.") }
                api.parseResults(jobId)
            } catch (e: SarvamException) {
                if (e.kind == SarvamException.Kind.GONE) forget()
                throw e
            }
            val read = pagesOf(results, batch())
            if (read == null || read.all { it.failed }) { forget(); throw PageReadFailure("Sarvam could not read $pages.") }
            read.forEach { if (!store.saveText(id, run, it)) throw Superseded() }
            save(batch().copy(done = true))
        }
    }

    /** The same pages always make the same bytes, so a resent request matches its idempotency key. */
    private fun zip(item: Item, batch: Batch): File {
        val file = File(temp.apply { mkdirs() }, "${item.id}-${batch.first}.zip")
        ZipOutputStream(file.outputStream().buffered()).use { zip ->
            zip.setMethod(ZipOutputStream.STORED) // JPEGs do not shrink, and the server can check plain bytes
            for (n in batch.first until batch.first + batch.count) {
                val page = item.pages[n - 1]
                zip.putNextEntry(ZipEntry(page.image.substringAfterLast('/')).apply {
                    val image = store.pageFile(item.id, page)
                    time = FIXED_TIME; size = image.length()
                    crc = java.util.zip.CRC32().also { sum -> image.inputStream().use { i -> val b = ByteArray(1 shl 16); while (true) { val r = i.read(b); if (r < 0) break; sum.update(b, 0, r) } } }.value
                })
                store.pageFile(item.id, page).inputStream().use { it.copyTo(zip) }
                zip.closeEntry()
            }
        }
        return file
    }

    /** Null if the reply cannot be matched to our pages with certainty: text must never land on the wrong scan. */
    private fun pagesOf(results: ParseResults, batch: Batch): List<PageText>? {
        val pages = results.documents.singleOrNull()?.pages ?: return null
        val found = pages.associateBy { it.page_num - 1 }
        if (found.size != pages.size || found.keys.any { it !in 0 until batch.count }) return null
        return (0 until batch.count).map { i ->
            val page = found[i]
            PageText(batch.first + i, blocksOf(page), failed = page == null || page.status in setOf("failed", "error"))
        }
    }

    private fun blocksOf(page: ParsedPage?): List<Block> {
        val out = mutableListOf<Block>()
        var initial: Block? = null
        page?.blocks.orEmpty().sortedBy { it.reading_order ?: Int.MAX_VALUE }.forEachIndexed { n, b ->
            val text = b.text?.trim().orEmpty()
            if (text.isEmpty()) return@forEachIndexed
            var block = Block(b.block_id.ifEmpty { "b${n + 1}" }, b.layout_tag ?: "paragraph", text,
                b.bbox_norm?.takeIf { it.size == 4 && it[2] > it[0] && it[3] > it[1] }?.map { it.coerceIn(0f, 1f) }.orEmpty())
            // A large decorated first letter comes back as its own picture; it belongs to the next paragraph.
            if (b.layout_tag == "image" && text.length <= 3 && Text.needsEnglish(text)) { initial?.let { out += it }; initial = block; return@forEachIndexed }
            initial?.let { cap ->
                if (block.kind == BlockKind.BODY) block = block.copy(text = cap.text + block.text, box = union(cap.box, block.box)) else out += cap
                initial = null
            }
            out += block
        }
        initial?.let { out += it }
        return out
    }

    private fun union(a: List<Float>, b: List<Float>) =
        if (a.size != 4 || b.size != 4) b else listOf(minOf(a[0], b[0]), minOf(a[1], b[1]), maxOf(a[2], b[2]), maxOf(a[3], b[3]))

    private suspend fun translate(id: String, run: Int) {
        var item = store.get(id) ?: throw Superseded()
        if (!item.needsEnglish) return
        item = change(id, run) { it.copy(status = Status.TRANSLATING) }
        val memory = store.memory(id)
        val gate = Semaphore(4)
        for (page in item.pages) {
            val text = store.text(id, page.number) ?: continue
            if (text.blocks.any { it.english == null && !it.translationFailed }) {
                // A lone word translates badly. A page's short lines go together, so each gives the others context.
                val short = text.blocks.filter { it.english == null && !it.translationFailed }.mapNotNull { shortLine(it) }.filter { Text.needsEnglish(it) && Text.longestWord(it) > 1 }.distinct()
                val together = try { cells(short, item, memory) } catch (e: SarvamException) {
                    if (e.kind == SarvamException.Kind.REJECTED) emptyMap() else throw e
                }
                val done = coroutineScope {
                    text.blocks.map { b -> async { if (b.english != null || b.translationFailed) b else together[shortLine(b)]?.let { b.copy(english = it) } ?: gate.withPermit { english(b, item, memory) } } }.awaitAll()
                }
                if (!store.saveText(id, run, text.copy(blocks = done))) throw Superseded()
            }
            change(id, run) { it.copy(translatedPages = page.number) }
        }
    }

    private fun shortLine(b: Block): String? =
        (Text.segments(b.text).singleOrNull() as? Text.Prose)?.let { Text.flow(it.text) }?.takeIf { it.length < 60 && '\n' !in it }

    private suspend fun english(b: Block, item: Item, memory: Store.Memory): Block = try {
        val parts = Text.segments(b.text).map { seg ->
            when (seg) {
                is Text.Prose -> passage(Text.flow(seg.text), item, memory)
                is Text.Table -> {
                    val cells = seg.rows.flatten().filter { Text.needsEnglish(it) && Text.longestWord(it) > 1 }.distinct()
                    val known = cells(cells, item, memory)
                    Text.tableHtml(seg.rows.map { row -> row.map { known[it] ?: Text.latinDigits(it) } })
                }
            }
        }
        b.copy(english = parts.joinToString("\n"))
    } catch (e: SarvamException) {
        // One odd block must not sink the document; the viewer says it has no translation.
        if (e.kind == SarvamException.Kind.REJECTED) b.copy(translationFailed = true) else throw e
    }

    private suspend fun passage(text: String, item: Item, memory: Store.Memory): String =
        Text.chunks(text, translateLimit(item.lang, item.style)).map { piece ->
            // A lone letter has no meaning to translate; the model invents one. It stays as printed.
            if (Text.needsEnglish(piece) && Text.longestWord(piece) > 1) buy(piece, item, memory) else Text.latinDigits(piece.trim())
        }.joinToString(" ").trim()

    private suspend fun buy(piece: String, item: Item, memory: Store.Memory): String {
        val key = "${item.language}|${item.style}|$piece"
        memory[key]?.let { return it }
        val reply = Text.withoutChatter(api.translate(piece, item.lang, item.style))
            // A reply far longer than its source is explanation or invention, not translation.
            ?.takeIf { it.length <= piece.length * 4 + 20 }
            ?: throw SarvamException(SarvamException.Kind.REJECTED, "The translator did not translate this text.")
        memory.put(key, reply)
        return reply
    }

    /** Sends many short cells in one request, one per line, and checks that as many lines came back. */
    private suspend fun cells(cells: List<String>, item: Item, memory: Store.Memory): Map<String, String> {
        val limit = translateLimit(item.lang, item.style)
        val groups = mutableListOf<MutableList<String>>()
        for (c in cells) {
            val last = groups.lastOrNull()
            if (last != null && last.size < 30 && last.sumOf { it.length + 1 } + c.length < limit * 2 / 3) last += c else groups += mutableListOf(c)
        }
        val out = HashMap<String, String>()
        for (g in groups) {
            val reply = if (g.size > 1 && g.none { '\n' in it }) try { buy(g.joinToString("\n"), item, memory) } catch (e: SarvamException) {
                if (e.kind == SarvamException.Kind.REJECTED) "" else throw e
            } else ""
            val lines = reply.lines().map { it.trim() }
            if (lines.size == g.size && lines.none { it.isEmpty() } &&
                // A number that moved to another line means the lines no longer match up.
                g.zip(lines).all { (from, to) -> Text.numbers(from).all { it in Text.numbers(to) || it.length < 2 } }) g.zip(lines).toMap(out)
            else g.filter { Text.longestWord(it) > 2 || g.size == 1 }.forEach { cell ->
                // An abbreviation the translator refuses stays as printed; it must not cost the rest of the table.
                try { out[cell] = passage(cell, item, memory) } catch (e: SarvamException) { if (e.kind != SarvamException.Kind.REJECTED) throw e }
            }
        }
        return out
    }

    /** A draft is a help, not a requirement: if the model refuses or answers badly, the item is still ready. */
    private suspend fun draft(id: String, run: Int) {
        val item = store.get(id) ?: throw Superseded()
        if (item.draft != null || item.catalogued) return
        val pages = item.pages.mapNotNull { store.text(id, it.number) }
        val draft = try { Cataloguer(api).draft(item, pages) } catch (_: SarvamException) { null } ?: return
        change(id, run, "Catalogue entry drafted by Sarvam 105B") { it.copy(draft = draft) }
    }

    /** Whether [block] is read aloud on [track], and the words to speak. */
    fun spoken(block: Block, track: Track): String? {
        if (block.kind == BlockKind.FURNITURE) return null
        return block.on(track)?.let(Text::plain)?.takeIf(Text::hasWords)
    }

    /** Returns the block's audio, making and saving it on first use. */
    suspend fun speak(item: Item, page: Int, index: Int, track: Track): File? {
        val file = store.audioFile(item.id, page, index, track)
        return lock(file.path).withLock {
            if (file.exists()) return@withLock file
            val block = store.text(item.id, page)?.blocks?.getOrNull(index) ?: return@withLock null
            val words = spoken(block, track) ?: return@withLock null
            val language = if (track == Track.ENGLISH) Language.ENGLISH else item.lang
            if (language.voice == null) return@withLock null
            store.saveAudio(item.id, item.run, page, index, track, api.speak(words, language))
        }
    }

    private companion object { const val FIXED_TIME = 1_600_000_000_000L }
}
