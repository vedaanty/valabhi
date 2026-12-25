package dev.archiver.core

import java.io.File
import java.io.IOException
import java.io.InputStream
import java.nio.file.Files
import java.nio.file.StandardCopyOption
import java.security.MessageDigest
import java.time.Instant
import java.time.temporal.ChronoUnit
import java.util.UUID
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow

data class NewPage(val width: Int, val height: Int, val open: () -> InputStream)
data class Hit(val item: Item, val page: Int, val snippet: String)

/** Items as plain folders under [root]. The folder is the only record (adr-0002). */
class Store(private val root: File, private val now: () -> String = { Instant.now().truncatedTo(ChronoUnit.SECONDS).toString() }) {
    private val lock = Any()
    private val state = MutableStateFlow<List<Item>>(emptyList())
    val items: StateFlow<List<Item>> = state

    init {
        root.mkdirs()
        // A folder without item.json is a capture that never finished being saved.
        root.listFiles { f -> f.isDirectory }?.forEach { if (!File(it, "item.json").exists()) it.deleteRecursively() }
        state.value = root.listFiles { f -> f.isDirectory }.orEmpty().mapNotNull { dir ->
            runCatching { ArchiveJson.decodeFromString<Item>(File(dir, "item.json").readText()) }.getOrNull()?.takeIf { it.id == dir.name }
        }.sortedByDescending { it.createdAt }
    }

    fun folder(id: String) = File(root, id)
    fun pageFile(id: String, page: PageRef) = File(folder(id), page.image)
    fun get(id: String): Item? = state.value.firstOrNull { it.id == id }

    fun create(title: String, language: Language, type: ContentType, style: TranslationStyle, pages: List<NewPage>): Item {
        require(pages.isNotEmpty())
        val id = UUID.randomUUID().toString()
        val dir = folder(id)
        try {
            File(dir, "pages").mkdirs()
            val refs = pages.mapIndexed { i, p ->
                val name = "pages/page_%03d.jpg".format(java.util.Locale.ROOT, i + 1)
                val sha = MessageDigest.getInstance("SHA-256")
                p.open().use { input ->
                    File(dir, name).outputStream().use { out ->
                        val buffer = ByteArray(1 shl 16)
                        while (true) { val n = input.read(buffer); if (n < 0) break; sha.update(buffer, 0, n); out.write(buffer, 0, n) }
                        out.fd.sync()
                    }
                }
                PageRef(i + 1, name, sha.digest().hex(), p.width, p.height)
            }
            val at = now()
            val item = Item(id, title.trim().ifEmpty { "Untitled" }, language.code, type, style, at, pages = refs,
                batches = batchesFor(refs.size), history = listOf(HistoryEvent(at, "Scanned ${refs.size} ${if (refs.size == 1) "page" else "pages"}")))
            synchronized(lock) {
                write(File(dir, "item.json"), ArchiveJson.encodeToString(Item.serializer(), item))
                state.value = (state.value + item).sortedByDescending { it.createdAt }
            }
            return item
        } catch (e: Exception) { dir.deleteRecursively(); throw e }
    }

    /** Applies [change] and saves. Returns null if the item has been deleted. */
    fun update(id: String, event: String? = null, change: (Item) -> Item): Item? = synchronized(lock) {
        val old = get(id) ?: return null
        var new = change(old)
        if (event != null) new = new.copy(history = new.history + HistoryEvent(now(), event))
        if (new == old) return old
        write(File(folder(id), "item.json"), ArchiveJson.encodeToString(Item.serializer(), new))
        state.value = state.value.map { if (it.id == id) new else it }
        new
    }

    fun delete(id: String) = synchronized(lock) {
        state.value = state.value.filter { it.id != id }
        folder(id).deleteRecursively()
        Unit
    }

    /** Clears everything made from the scans and queues the item again. Scans and description stay. */
    fun reprocess(id: String, language: Language, type: ContentType, style: TranslationStyle): Item? = synchronized(lock) {
        val old = get(id) ?: return null
        val new = update(id, "Queued to be read again as ${language.english}") {
            it.copy(language = language.code, contentType = type, style = style, status = Status.QUEUED, error = null,
                run = old.run + 1, batches = batchesFor(it.pages.size), translatedPages = 0)
        }
        File(folder(id), "text").deleteRecursively()
        File(folder(id), "audio").deleteRecursively()
        new
    }

    private fun textFile(id: String, page: Int) = File(folder(id), "text/page_%03d.json".format(java.util.Locale.ROOT, page))

    fun text(id: String, page: Int): PageText? = textFile(id, page).takeIf { it.exists() }
        ?.let { f -> runCatching { ArchiveJson.decodeFromString<PageText>(f.readText()) }.getOrNull() }

    /** Saves page text unless the item was deleted or queued again since [run] began. */
    fun saveText(id: String, run: Int, page: PageText): Boolean = synchronized(lock) {
        if (get(id)?.run != run) return false
        write(textFile(id, page.number), ArchiveJson.encodeToString(PageText.serializer(), page))
        true
    }

    fun audioFile(id: String, page: Int, block: Int, track: Track) =
        File(folder(id), "audio/${track.folder}/p%03d_%03d.mp3".format(java.util.Locale.ROOT, page, block))

    fun saveAudio(id: String, run: Int, page: Int, block: Int, track: Track, bytes: ByteArray): File? = synchronized(lock) {
        if (get(id)?.run != run) return null
        audioFile(id, page, block, track).also { write(it, bytes) }
    }

    fun search(query: String): List<Hit> {
        val q = query.trim()
        if (q.isEmpty()) return emptyList()
        return state.value.flatMap { item ->
            item.pages.mapNotNull { p ->
                val t = text(item.id, p.number) ?: return@mapNotNull null
                t.blocks.asSequence().flatMap { sequenceOf(Text.plain(it.text), it.english?.let(Text::plain)) }.filterNotNull()
                    .firstNotNullOfOrNull { snippet(it, q) }?.let { Hit(item, p.number, it) }
            }
        }
    }

    private fun snippet(text: String, q: String): String? {
        val at = text.indexOf(q, ignoreCase = true)
        if (at < 0) return null
        var from = maxOf(0, at - 40)
        if (from > 0) from = text.indexOf(' ', from).let { if (it in from until at) it + 1 else at }
        val to = minOf(text.length, at + q.length + 80)
        return (if (from > 0) "…" else "") + text.substring(from, to).replace('\n', ' ') + if (to < text.length) "…" else ""
    }

    private fun batchesFor(pages: Int) = (1..pages step BATCH_PAGES).map { Batch(it, minOf(BATCH_PAGES, pages - it + 1)) }

    private fun write(file: File, text: String) = write(file, text.toByteArray())
    private fun write(file: File, bytes: ByteArray) {
        file.parentFile.mkdirs()
        val tmp = File(file.parentFile, file.name + ".tmp")
        tmp.outputStream().use { it.write(bytes); it.fd.sync() }
        try { Files.move(tmp.toPath(), file.toPath(), StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING) }
        catch (e: IOException) { tmp.delete(); throw e }
    }
}

fun ByteArray.hex() = joinToString("") { "%02x".format(it) }
