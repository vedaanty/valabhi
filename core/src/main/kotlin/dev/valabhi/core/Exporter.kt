package dev.valabhi.core

import java.io.File
import java.io.OutputStream
import java.security.DigestOutputStream
import java.security.MessageDigest
import java.time.LocalDate
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

/** Turns an item into files that need no special software. */
class Exporter(private val store: Store, private val today: () -> String = { LocalDate.now().toString() }) {

    fun pdf(item: Item, out: OutputStream) = PdfWriter(out, item.title, item.creator, item.lang.htmlTag).use { pdf ->
        item.pages.forEach { p -> pdf.page(store.pageFile(item.id, p), p.width, p.height, store.text(item.id, p.number)?.blocks.orEmpty()) }
    }

    /**
     * A zipped BagIt bag (RFC 8493): the files under data/, and a checksum for every one.
     * Paths inside the bag stay ASCII (gotcha-0001); only the outer folder carries the title.
     */
    fun bag(item: Item, out: OutputStream, progress: (Float) -> Unit = {}) {
        val name = Text.fileName(item.title)
        val pages = item.pages.map { it to (store.text(item.id, it.number) ?: PageText(it.number)) }
        val audio = Track.entries.associateWith { track ->
            pages.mapNotNull { (p, t) ->
                val clips = t.blocks.indices.map { store.audioFile(item.id, p.number, it, track) }.filter { it.exists() }
                if (clips.isEmpty()) null else p.number to clips
            }.toMap()
        }
        val steps = pages.size * 2 + 3f
        var step = 0
        ZipOutputStream(out.buffered()).use { zip ->
            zip.setLevel(1)
            val manifest = StringBuilder(); val tags = StringBuilder()
            var octets = 0L; var files = 0
            fun entry(path: String, list: StringBuilder, write: (OutputStream) -> Unit) {
                zip.putNextEntry(ZipEntry("$name/$path"))
                val digest = DigestOutputStream(object : OutputStream() { // PdfWriter closes its stream; the zip must stay open
                    override fun write(b: Int) = write(byteArrayOf(b.toByte()), 0, 1)
                    override fun write(b: ByteArray, off: Int, len: Int) { zip.write(b, off, len); if (list === manifest) octets += len }
                }, MessageDigest.getInstance("SHA-256"))
                write(digest); digest.flush()
                zip.closeEntry()
                if (list === manifest) files++
                list.append(digest.messageDigest.digest().hex()).append("  ").append(path).append('\n')
                progress((++step / steps).coerceAtMost(1f))
            }
            fun data(path: String, write: (OutputStream) -> Unit) = entry("data/$path", manifest, write)
            fun text(path: String, body: String) = data(path) { it.write(body.toByteArray()) }

            text("README.txt", readme(item, audio))
            text("description.json", ArchiveJson.encodeToString(Description.serializer(), Description.of(item)))
            data("document.pdf") { pdf(item, it) }
            text("index.html", html(item, pages, audio))
            text("text/original.md", markdown(item, pages, Track.ORIGINAL))
            if (item.needsEnglish) text("text/english.md", markdown(item, pages, Track.ENGLISH))
            pages.forEach { (p, t) ->
                data(p.image) { o -> store.pageFile(item.id, p).inputStream().use { it.copyTo(o) } }
                text("text/layout/page_%03d.json".format(java.util.Locale.ROOT, p.number), ArchiveJson.encodeToString(PageText.serializer(), t))
            }
            audio.forEach { (track, byPage) -> byPage.forEach { (n, clips) -> data(audioPath(track, n)) { it.write(Mp3.join(clips.map(File::readBytes))) } } }

            fun tag(path: String, body: String) = entry(path, tags) { it.write(body.toByteArray()) }
            tag("bagit.txt", "BagIt-Version: 1.0\nTag-File-Character-Encoding: UTF-8\n")
            tag("bag-info.txt", buildString {
                append("Bagging-Date: ${today()}\nPayload-Oxum: $octets.$files\nExternal-Identifier: ${item.id}\n")
                append("External-Description: ${oneLine(item.title)}\nBag-Software-Agent: Valabhi\n")
            })
            tag("manifest-sha256.txt", manifest.toString())
            entry("tagmanifest-sha256.txt", StringBuilder()) { it.write(tags.toString().toByteArray()) }
        }
        progress(1f)
    }

    private fun audioPath(track: Track, page: Int) = "audio/${track.folder}/page_%03d.mp3".format(java.util.Locale.ROOT, page)
    private fun oneLine(s: String) = s.replace(Regex("[\\r\\n]+"), " ")

    fun markdown(item: Item, pages: List<Pair<PageRef, PageText>>, track: Track): String = buildString {
        append("# ${Text.markdown(oneLine(item.title))}\n\n")
        if (track == Track.ENGLISH) append("*Machine translation from ${item.lang.english}. Check against the original before quoting.*\n\n")
        pages.forEach { (p, t) ->
            append("---\n\n**Page ${p.number}**\n\n")
            if (t.failed) append("*This page could not be read.*\n\n")
            t.blocks.forEach { b ->
                val s = b.on(track)
                fun line(x: String) = Text.markdown(oneLine(Text.plain(x)))
                when {
                    s == null -> append("*[Not translated]* ${Text.markdown(Text.plain(b.text))}")
                    b.kind == BlockKind.TITLE -> append("## ${line(s)}")
                    b.kind == BlockKind.HEADING -> append("### ${line(s)}")
                    b.kind == BlockKind.PICTURE -> append("*[Picture, machine description: ${line(s)}]*")
                    else -> append(Text.segments(s).joinToString("\n\n") { seg ->
                        when (seg) {
                            is Text.Prose -> Text.markdown(Text.flow(seg.text)).replace("\n", "  \n")
                            is Text.Table -> markdownTable(seg.rows)
                        }
                    })
                }
                append("\n\n")
            }
        }
    }

    private fun markdownTable(rows: List<List<String>>): String {
        val width = rows.maxOf { it.size }
        return rows.mapIndexed { i, r ->
            "| ${(0 until width).joinToString(" | ") { c -> Text.markdown(oneLine(r.getOrElse(c) { "" })) }} |" + if (i == 0) "\n|${" --- |".repeat(width)}" else ""
        }.joinToString("\n")
    }

    private fun htmlBlock(b: Block, track: Track): String {
        val s = b.on(track) ?: return "<p class=note>Not translated.</p>"
        val body = Text.escape(Text.plain(s)).replace("\n", "<br>")
        return when (b.kind) {
            BlockKind.TITLE -> "<h3>$body</h3>"
            BlockKind.HEADING -> "<h4>$body</h4>"
            BlockKind.PICTURE -> "<p class=note>Picture, machine description: $body</p>"
            BlockKind.FURNITURE -> "<p class=note>$body</p>"
            BlockKind.TABLE, BlockKind.BODY -> Text.segments(s).joinToString("") { seg ->
                when (seg) {
                    is Text.Prose -> "<p>${Text.escape(Text.flow(seg.text)).replace("\n", "<br>")}</p>"
                    is Text.Table -> "<div class=scroll>${Text.tableHtml(seg.rows)}</div>"
                }
            }
        }
    }

    fun html(item: Item, pages: List<Pair<PageRef, PageText>>, audio: Map<Track, Map<Int, List<File>>>): String = buildString {
        val title = Text.escape(item.title)
        append("<!doctype html><html lang=en><head><meta charset=utf-8><meta name=viewport content=\"width=device-width,initial-scale=1\"><title>$title</title><style>$CSS</style></head><body>")
        append("<a class=skip href=#main>Skip to the document</a><header><h1>$title</h1><dl>")
        listOf("Language" to item.lang.english, "Creator" to item.creator, "Date" to item.date, "Type" to item.kind, "Subjects" to item.subjects.joinToString(", "), "Source" to item.source, "Rights" to item.rights.ifBlank { "Not stated" }, "Notes" to item.notes)
            .filter { it.second.isNotBlank() }.forEach { (k, v) -> append("<dt>$k</dt><dd>${Text.escape(v)}</dd>") }
        append("</dl>")
        if (!item.catalogued) append("<p class=note>This catalogue entry has not been checked by a person.</p>")
        append("<p class=note>Text read by machine from the page images")
        if (item.needsEnglish) append(" and translated by machine into English")
        append(". Check the image before quoting.</p></header><main id=main>")
        pages.forEach { (p, t) ->
            append("<section aria-labelledby=p${p.number}><h2 id=p${p.number}>Page ${p.number}</h2><div class=page>")
            append("<a href=\"${p.image}\"><img loading=lazy src=\"${p.image}\" width=${p.width} height=${p.height} alt=\"Scan of page ${p.number}. Its text follows.\"></a>")
            fun column(track: Track, heading: String, lang: String, rtl: Boolean) {
                append("<div lang=$lang${if (rtl) " dir=rtl" else ""}><p class=label lang=en dir=ltr>$heading</p>")
                if (audio[track]?.containsKey(p.number) == true)
                    append("<audio controls preload=none src=\"${audioPath(track, p.number)}\" aria-label=\"Page ${p.number} read aloud, $heading\"></audio>")
                if (t.blocks.isEmpty()) append("<p class=note lang=en>${if (t.failed) "This page could not be read." else "No text found."}</p>")
                t.blocks.forEach { append(htmlBlock(it, track)) }
                append("</div>")
            }
            column(Track.ORIGINAL, item.lang.english, item.lang.htmlTag, item.lang.rightToLeft)
            if (item.needsEnglish) column(Track.ENGLISH, "English translation", "en", false)
            append("</div></section>")
        }
        append("</main></body></html>")
    }

    private fun readme(item: Item, audio: Map<Track, Map<Int, List<File>>>) = buildString {
        append("${item.title}\n\nThis folder needs no special software.\n\n")
        append("index.html          The document with its text, for reading or a screen reader\n")
        append("document.pdf        Searchable PDF of the scans\n")
        append("pages/              The scans, exactly as saved\n")
        append("text/original.md    The text in ${item.lang.english}\n")
        if (item.needsEnglish) append("text/english.md     Machine translation into English\n")
        append("text/layout/        The text with its position on each page (0 to 1, from the top left)\n")
        if (audio.values.any { it.isNotEmpty() }) append("audio/              Pages read aloud by a synthetic voice\n")
        append("description.json    What this is, and its history\n\n")
        append("The text was read by Sarvam Document AI")
        if (item.needsEnglish) append(" and translated by ${if (item.style == TranslationStyle.EVERYDAY && item.lang.mayura) "Mayura" else "Sarvam Translate"}")
        append(". Machines make mistakes: the scans are the record.\n")
        append("manifest-sha256.txt, next to the data folder, lists a checksum for every file (BagIt, RFC 8493).\n")
    }

    companion object {
        private const val CSS = ":root{color-scheme:light dark}body{font:1.05rem/1.7 system-ui,sans-serif;max-width:90rem;margin:auto;padding:1.5rem}" +
            "h1{line-height:1.2}.page{display:grid;gap:2rem;grid-template-columns:repeat(auto-fit,minmax(min(100%,20rem),1fr))}img{width:100%;height:auto;border:1px solid #8888}" +
            "section{border-top:1px solid #8886;margin-top:2rem}.note,.label{opacity:.75;font-size:.92rem}.label{font-weight:600}audio{width:100%}.scroll{overflow-x:auto}" +
            "table{border-collapse:collapse}td{border:1px solid #8888;padding:.3rem .6rem}dl{display:grid;grid-template-columns:max-content 1fr;gap:.2rem 1rem}dt{font-weight:600}dd{margin:0}" +
            ".skip{position:absolute;left:-99rem}.skip:focus{left:1rem}"
    }
}

/** The published description: Item without the app's own bookkeeping. */
@kotlinx.serialization.Serializable
data class Description(
    val id: String, val title: String, val creator: String, val date: String, val language: String, val languageCode: String,
    val rights: String, val notes: String, val scannedAt: String, val pages: List<PageRef>, val history: List<HistoryEvent>,
    val kind: String, val subjects: List<String>, val source: String, val checkedByPerson: Boolean, val uncheckedDraft: CatalogueDraft?,
) {
    companion object {
        fun of(i: Item) = Description(i.id, i.title, i.creator, i.date, i.lang.english, i.language, i.rights, i.notes, i.createdAt, i.pages, i.history,
            i.kind, i.subjects, i.source, i.catalogued, i.draft.takeUnless { i.catalogued })
    }
}
