package dev.valabhi.core

import java.awt.image.BufferedImage
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.IOException
import java.nio.file.Files
import java.security.MessageDigest
import java.util.Base64
import java.util.zip.ZipInputStream
import javax.imageio.ImageIO
import kotlin.test.*
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import mockwebserver3.*

fun jpeg(w: Int = 600, h: Int = 800, type: Int = BufferedImage.TYPE_INT_RGB): ByteArray =
    ByteArrayOutputStream().also { ImageIO.write(BufferedImage(w, h, type), "jpg", it) }.toByteArray()

fun tempDir(): File = Files.createTempDirectory("valabhi").toFile().also { it.deleteOnExit() }

fun Store.sample(pages: Int = 1, language: Language = Language.HINDI, title: String = "नगर गज़ट 1931") =
    create(title, language, ContentType.PRINTED, TranslationStyle.FAITHFUL, List(pages) { NewPage(600, 800) { ByteArrayInputStream(jpeg()) } })

/** Makes a block too long to travel with the short lines. */
const val LONG = " और यह वाक्य इतना लम्बा है कि इसे अलग से भेजा जाता है, दूसरी छोटी पंक्तियों के साथ नहीं"

class FakeApi : SarvamApi {
    val keys = mutableListOf<String>(); val zips = mutableListOf<List<String>>(); val bytes = mutableListOf<List<Byte>>()
    var translated = 0; var spoken = mutableListOf<String>()
    var jobStatus = "completed"
    var onTranslate: (String) -> String = { it.lines().joinToString("\n") { l -> "EN($l)" } }
    var results: (Int) -> ParseResults = { n ->
        ParseResults(listOf(ParsedDocument((1..n).map { p -> ParsedPage(p, "completed", listOf(
            ParsedBlock("b2", "दूसरा पृष्ठ $p" + LONG, "paragraph", 2, listOf(.1f, .3f, .9f, .5f)),
            ParsedBlock("b1", "शीर्षक", "headline", 1, listOf(.1f, .1f, .9f, .2f)))) })))
    }
    override suspend fun submitParse(zip: File, language: Language, contentType: ContentType, idempotencyKey: String): String {
        bytes += zip.readBytes().toList(); keys += idempotencyKey
        zips += ZipInputStream(zip.inputStream()).use { z -> generateSequence { z.nextEntry }.map { it.name }.toList() }
        submitError?.invoke()
        return "job${keys.size}"
    }
    var gone = mutableSetOf<String>()
    override suspend fun parseStatus(jobId: String): JobStatus { if (jobId in gone) throw SarvamException(SarvamException.Kind.GONE, "gone"); return JobStatus(jobStatus) }
    override suspend fun parseResults(jobId: String) = results(zips[jobId.removePrefix("job").toInt() - 1].size)
    override suspend fun translate(text: String, from: Language, style: TranslationStyle): String { translated++; return onTranslate(text) }
    var asked = 0; var answer = "{}"; var speakDelay = 0L; var submitError: (() -> Unit)? = null
    override suspend fun ask(system: String, user: String, schema: kotlinx.serialization.json.JsonObject, temperature: Double): String { asked++; if (answer == "FAIL") throw SarvamException(SarvamException.Kind.DAILY_LIMIT, "limit"); return answer }
    override suspend fun speak(text: String, language: Language, pace: Float): ByteArray { kotlinx.coroutines.delay(speakDelay); spoken += "${language.code}:$text"; return byteArrayOf(1, 2, 3) }
}

class TextTest {
    @Test fun `chunks lose nothing and respect the limit`() {
        val s = "यह पहला वाक्य है। यह दूसरा है।\nनई पंक्ति। ".repeat(200) + "क्षि".repeat(900)
        val c = Text.chunks(s, 1000)
        assertEquals(s, c.joinToString("")); assertTrue(c.all { it.length <= 1000 && it.isNotEmpty() })
    }
    @Test fun `tables round trip`() {
        val rows = Text.tableRows("<table><thead><tr><th>क्र.</th></tr></thead><tr><td colspan=2>a &amp; b</td><td>5<br/>6</td></tr></table>")
        assertEquals(listOf(listOf("क्र."), listOf("a & b", "", "5 6")), rows)
        assertEquals(rows, Text.tableRows(Text.tableHtml(rows)))
    }
    @Test fun `merged cells keep columns lined up`() = assertEquals(
        listOf(listOf("Rice", "5", "6"), listOf("", "7", "8"), listOf("Total", "", "26")),
        Text.tableRows("<table><tr><td rowspan=\"2\">Rice</td><td>5</td><td>6</td></tr><tr><td>7</td><td>8</td></tr><tr><td colspan='2'>Total</td><td>26</td></tr></table>"))
    @Test fun `printed lines are mended but verse is kept`() {
        assertEquals("भारतवर्ष के रसायन शास्त्र का इतिहास", Text.flow("भारतवर्ष के रसा-\nयन शास्त्र का\nइतिहास"))
        assertEquals("पहली पंक्ति,\nदूसरी पंक्ति।\nतीसरी", Text.flow("पहली पंक्ति,\nदूसरी पंक्ति।\nतीसरी"))
    }
    @Test fun `markdown from a page cannot pose as structure`() =
        assertEquals("\\# Fake\n\\<script>\n!\\[x\\](u)\n1\\. a", Text.markdown("# Fake\n<script>\n![x](u)\n1. a"))
    @Test fun `model chatter is dropped or refused`() {
        assertEquals("Part 1.", Text.withoutChatter("Here is the translation of the given Marathi text to English:\n\nPart 1."))
        assertNull(Text.withoutChatter("The translation of the input text \"सम्पादक\" from English to Nepali is \"editor\"."))
        listOf("Here is the translation: Editor", "The input text \"सम्पादक\" means editor.", "• The correct translation is: Bhau Ramchandra Katkar").forEach { assertNull(Text.withoutChatter(it), it) }
        assertEquals("Here is the house.", Text.withoutChatter("Here is the house."))
    }
    @Test fun `real sentences about translation survive`() = listOf(
        "Here is the English translation of the Gita,\nprinted at Bombay,\nprice two annas.", "The society published a translation of the given verses in 1905.").forEach { assertEquals(it, Text.withoutChatter(it)) }
    @Test fun `letterheads and English hyphens survive`() {
        assertEquals("A well-known Anglo-Indian paper of the day", Text.flow("A well-\nknown Anglo-\nIndian paper\nof the day"))
        // A short line keeps its break after it. The one before it was full width, so it may simply run on.
        assertEquals("Office of the Collector of Poona District Poona\n4 March 1931", Text.flow("Office of the Collector of Poona District\nPoona\n4 March 1931"))
        assertEquals("ایک مصرع،\nدوسرا مصرع۔\nتیسرا", Text.flow("ایک مصرع،\nدوسرا مصرع۔\nتیسرا"))
    }
    @Test fun `a table cut short is still a table`() = assertEquals(listOf(listOf("क", "ख"), listOf("ग")), Text.tableRows("<table><tr><td>क</td><td>ख</td></tr><tr><td>ग"))
        .also { assertIs<Text.Table>(Text.segments("<table><tr><td>क</td><td>ख").single()) }
    @Test fun `regional calendars are not odd`() = listOf("১৩১২", "۱۳۲۳", "1080").forEach { assertFalse(Text.oddYear(it), it) }
    @Test fun `misread years are flagged`() { assertTrue(Text.oddYear("१६०५")); assertFalse(Text.oddYear("16 July 1920")); assertFalse(Text.oddYear("शके १७९०")) }
    @Test fun `a silently corrected date is caught`() {
        assertTrue(Suggestion("January 1905", "जनवरी, १६०५", 2, true).differs); assertFalse(Suggestion("January 1905", "जनवरी, १९०५", 2, true).differs)
        listOf("19 January 1905", "5 January 1905").forEach { assertTrue(Suggestion(it, "जनवरी १९०५", 2, true).differs, it) }
    }
    @Test fun `less-than signs in prose survive`() = assertEquals("a < b and c > d", Text.plain("a < b and c > d"))
    @Test fun `file names are safe and keep scripts`() {
        assertEquals("नगर गज़ट 1931", Text.fileName("नगर/गज़ट: 1931"))
        assertEquals("Untitled", Text.fileName("../.."))
    }
}

class StoreTest {
    @Test fun `scan is saved byte for byte and survives a restart`() {
        val root = tempDir(); val bytes = jpeg()
        val item = Store(root).create("A", Language.TAMIL, ContentType.PRINTED, TranslationStyle.FAITHFUL, listOf(NewPage(600, 800) { ByteArrayInputStream(bytes) }))
        val again = Store(root)
        assertEquals(item, again.items.value.single())
        assertContentEquals(bytes, again.pageFile(item.id, item.pages[0]).readBytes())
        assertEquals(MessageDigest.getInstance("SHA-256").digest(bytes).hex(), item.pages[0].sha256)
    }
    @Test fun `half saved capture is cleaned up`() {
        val root = tempDir()
        assertFailsWith<IOException> { Store(root).create("A", Language.TAMIL, ContentType.PRINTED, TranslationStyle.FAITHFUL, listOf(NewPage(1, 1) { throw IOException() })) }
        assertEquals(0, root.listFiles()!!.size)
        File(root, "stray/pages").mkdirs(); Store(root); assertEquals(1, root.listFiles()!!.size)
        File(root, "stray").setLastModified(1); Store(root); assertEquals(0, root.listFiles()!!.size)
    }
    @Test fun `stale run cannot write text after reprocess`() {
        val s = Store(tempDir()); val i = s.sample()
        s.reprocess(i.id, Language.MARATHI, ContentType.PRINTED, TranslationStyle.EVERYDAY)
        assertFalse(s.saveText(i.id, i.run, PageText(1))); assertNull(s.text(i.id, 1))
        assertEquals("mr-IN", s.get(i.id)!!.language)
    }
    @Test fun `search finds original and english`() {
        val s = Store(tempDir()); val i = s.sample()
        s.saveText(i.id, 1, PageText(1, listOf(Block("a", "paragraph", "शहर में प्लेग फैला", english = "The plague spread in the city"))))
        assertEquals(1, s.search("प्लेग").size); assertEquals(1, s.search("PLAGUE").size); assertEquals(0, s.search("xyz").size); assertEquals(1, s.search("plag-ue").size)
    }
}

class PipelineTest {
    private val store = Store(tempDir()); private val api = FakeApi()
    private val pipe = Pipeline(store, api, tempDir(), 1)

    @Test fun `45 pages go in nine batches and land on the right pages`() = runBlocking {
        val i = store.sample(45)
        assertEquals(Pipeline.Outcome.DONE, pipe.process(i.id))
        assertEquals(List(9) { 5 }, api.zips.map { it.size }); assertEquals("page_006.jpg", api.zips[1][0])
        assertEquals("दूसरा पृष्ठ 5$LONG", store.text(i.id, 45)!!.blocks[1].text)
        assertEquals(listOf("headline", "paragraph"), store.text(i.id, 1)!!.blocks.map { it.tag })
        assertEquals("EN(शीर्षक)", store.text(i.id, 1)!!.blocks[0].english)
        assertEquals(Status.READY, store.get(i.id)!!.status); assertEquals(45, store.get(i.id)!!.pagesRead)
    }
    @Test fun `interrupted translation resumes without paying twice`() = runBlocking {
        val i = store.sample(3); var n = 0
        api.onTranslate = { if (++n == 3) throw IOException("offline") else "EN" }
        assertEquals(Pipeline.Outcome.TRY_LATER, pipe.process(i.id))
        api.onTranslate = { "EN" }; api.translated = 0
        assertEquals(Pipeline.Outcome.DONE, pipe.process(i.id))
        assertEquals(1, api.keys.size); assertTrue(api.translated <= 2)
    }
    @Test fun `failed job is reported and retry submits a new job`() = runBlocking {
        val i = store.sample(); api.jobStatus = "failed"
        assertEquals(Pipeline.Outcome.FAILED, pipe.process(i.id)); assertEquals(Status.FAILED, store.get(i.id)!!.status)
        api.jobStatus = "completed"
        assertEquals(Pipeline.Outcome.DONE, pipe.process(i.id)); assertEquals(2, api.keys.toSet().size)
    }
    @Test fun `rejected block does not sink the document`() = runBlocking {
        val i = store.sample(); api.onTranslate = { if (it == "शीर्षक") throw SarvamException(SarvamException.Kind.REJECTED, "x") else "EN" }
        assertEquals(Pipeline.Outcome.DONE, pipe.process(i.id))
        assertTrue(store.text(i.id, 1)!!.blocks[0].translationFailed)
    }
    @Test fun `missing page is marked, not dropped`() = runBlocking {
        val i = store.sample(2); api.results = { ParseResults(listOf(ParsedDocument(listOf(ParsedPage(2, "completed", emptyList()))))) }
        pipe.process(i.id)
        assertTrue(store.text(i.id, 1)!!.failed); assertFalse(store.text(i.id, 2)!!.failed)
    }
    @Test fun `english documents are not translated`() = runBlocking {
        val i = store.sample(1, Language.ENGLISH); pipe.process(i.id); assertEquals(0, api.translated)
    }
    @Test fun `table numbers are not sent for translation`() = runBlocking {
        val i = store.sample(); api.results = { ParseResults(listOf(ParsedDocument(listOf(ParsedPage(1, "completed", listOf(ParsedBlock("t", "<table><tr><td>चावल</td><td>1,850.00</td></tr></table>", "table"))))))) }
        pipe.process(i.id)
        assertEquals(listOf(listOf("EN(चावल)", "1,850.00")), Text.tableRows(store.text(i.id, 1)!!.blocks[0].english!!)); assertEquals(1, api.translated)
    }
    private fun onePage(vararg b: ParsedBlock) { api.results = { ParseResults(listOf(ParsedDocument(listOf(ParsedPage(1, "completed", b.toList()))))) } }

    @Test fun `lost submit reply resends identical bytes under the same key`() = runBlocking {
        val i = store.sample(2); api.submitError = { throw IOException("reply lost") }
        assertEquals(Pipeline.Outcome.TRY_LATER, pipe.process(i.id)); Thread.sleep(2100); api.submitError = null
        assertEquals(Pipeline.Outcome.DONE, pipe.process(i.id))
        assertEquals(1, api.keys.toSet().size); assertEquals(api.bytes[0], api.bytes[1])
    }
    @Test fun `conflict and expired jobs start a new job`() = runBlocking {
        val i = store.sample(); api.submitError = { throw SarvamException(SarvamException.Kind.CONFLICT, "reused") }
        assertEquals(Pipeline.Outcome.TRY_LATER, pipe.process(i.id)); api.submitError = null; api.gone += "job2"
        assertEquals(Pipeline.Outcome.TRY_LATER, pipe.process(i.id)); assertEquals(Pipeline.Outcome.DONE, pipe.process(i.id))
        assertEquals(3, api.keys.toSet().size)
    }
    @Test fun `half a page of translations is kept`() = runBlocking {
        val i = store.sample(); onePage(*Array(40) { ParsedBlock("b$it", "वाक्य संख्या $it$LONG", "paragraph", it) })
        var n = 0; api.onTranslate = { if (++n == 30) throw SarvamException(SarvamException.Kind.NO_CREDITS, "no") else "EN" }
        assertEquals(Pipeline.Outcome.FAILED, pipe.process(i.id)); val bought = n - 1
        api.onTranslate = { "EN" }; api.translated = 0; pipe.process(i.id)
        assertTrue(api.translated <= 40 - bought + 3, "bought ${api.translated} after $bought")
    }
    @Test fun `big table takes few calls and keeps its numbers`() = runBlocking {
        val i = store.sample(); api.onTranslate = { it.lines().joinToString("\n") { l -> "E:$l" } }
        onePage(ParsedBlock("t", "मूल्य <table>" + (1..200).joinToString("") { "<tr><td>वस्तु $it</td><td>$it.50</td></tr>" } + "</table> हस्ताक्षर", "table"))
        pipe.process(i.id); val en = store.text(i.id, 1)!!.blocks[0].english!!
        assertTrue(api.translated <= 9, "${api.translated}"); assertContains(en, "E:मूल्य"); assertContains(en, "E:हस्ताक्षर")
        assertEquals(listOf("E:वस्तु 77", "77.50"), Text.tableRows(en)[76])
    }
    @Test fun `table falls back when lines do not match`() = runBlocking {
        val i = store.sample(); api.onTranslate = { if ('\n' in it) "merged" else "E:$it" }
        onePage(ParsedBlock("t", "<table><tr><td>चावल</td><td>खजूर</td></tr></table>", "table")); pipe.process(i.id)
        assertEquals(listOf(listOf("E:चावल", "E:खजूर")), Text.tableRows(store.text(i.id, 1)!!.blocks[0].english!!))
    }
    @Test fun `one refused cell does not cost the table`() = runBlocking {
        val i = store.sample(); api.onTranslate = { if ("खजूर" in it) throw SarvamException(SarvamException.Kind.REJECTED, "x") else "E:$it" }
        onePage(ParsedBlock("t", "<table><tr><td>चावल</td><td>खजूर</td></tr></table>", "table")); pipe.process(i.id)
        assertEquals(listOf(listOf("E:चावल", "खजूर")), Text.tableRows(store.text(i.id, 1)!!.blocks[0].english!!))
    }
    @Test fun `abbreviations are never given an invented meaning`() = runBlocking {
        val i = store.sample(); api.onTranslate = { "The name \"Thithi\" comes from a Sanskrit word which means a period of time." }
        onePage(ParsedBlock("t", "<table><tr><td>தி</td><td>தி-56-53</td><td>வாரம்</td></tr></table>", "table", 1), ParsedBlock("b", "र", "page-number", 2)); pipe.process(i.id)
        val b = store.text(i.id, 1)!!.blocks
        assertEquals(listOf(listOf("தி", "தி-56-53", "வாரம்")), Text.tableRows(b[0].english!!)); assertEquals("र", b[1].english)
    }
    @Test fun `two runs at once do the work once`() = runBlocking {
        val i = store.sample(3)
        kotlinx.coroutines.coroutineScope { repeat(3) { launch(kotlinx.coroutines.Dispatchers.Default) { pipe.process(i.id) } } }
        assertEquals(4, api.translated, "3 bodies and one repeated heading"); assertEquals(1, store.get(i.id)!!.history.count { it.what == "Read and ready" })
        api.speakDelay = 20; val item = store.get(i.id)!!
        kotlinx.coroutines.coroutineScope { repeat(3) { launch { pipe.speak(item, 1, 0, Track.ORIGINAL) } } }; assertEquals(1, api.spoken.size)
    }
    @Test fun `unmatched or empty results fail and are not called ready`() = runBlocking {
        val i = store.sample(3); api.results = { ParseResults(List(2) { ParsedDocument(listOf(ParsedPage(1, "completed", emptyList()))) }) }
        assertEquals(Pipeline.Outcome.FAILED, pipe.process(i.id))
        api.results = { ParseResults(listOf(ParsedDocument(emptyList()))) }; assertEquals(Pipeline.Outcome.FAILED, pipe.process(i.id))
        assertEquals(Status.FAILED, store.get(i.id)!!.status)
    }
    @Test fun `decorated first letter rejoins its word`() = runBlocking {
        val i = store.sample(); onePage(ParsedBlock("a", "प्र", "image", 1, listOf(.5f, .5f, .6f, .6f)), ParsedBlock("b", "शान्त महासागर", "paragraph", 2, listOf(.6f, .5f, .8f, .6f)))
        pipe.process(i.id); val b = store.text(i.id, 1)!!.blocks.single(); assertEquals("प्रशान्त महासागर", b.text); assertEquals(.5f, b.box[0])
    }
    @Test fun `catalogue draft quotes are checked by code`() = runBlocking {
        val i = store.sample(); onePage(ParsedBlock("a", "सरस्वती, जनवरी, १९०५", "headline", 1))
        api.answer = """{"title":{"value":"Saraswati","quote":"सरस्वती"},"creator":{"value":"Dwivedi","quote":"द्विवेदी"},"date":{"value":"January 1905","quote":"जनवरी, १९०५"},"kind":"Periodical","subjects":["Science"],"summary":"A monthly."}"""
        pipe.process(i.id); val d = store.get(i.id)!!.draft!!
        assertTrue(d.title.found && d.date.found); assertFalse(d.creator.found); assertEquals(1, d.date.page); assertFalse(store.get(i.id)!!.catalogued)
    }
    @Test fun `no draft never blocks a finished record`() = runBlocking {
        val i = store.sample(); api.answer = "FAIL"
        assertEquals(Pipeline.Outcome.DONE, pipe.process(i.id)); assertEquals(Status.READY, store.get(i.id)!!.status); assertNull(store.get(i.id)!!.draft)
    }
    @Test fun `lines whose numbers moved are sent one by one`() = runBlocking {
        val i = store.sample(); api.onTranslate = { if ('\n' in it) "Price 12\nPart" else "E:$it" }
        onePage(ParsedBlock("a", "भाग", "paragraph", 1), ParsedBlock("b", "मूल्य १२", "paragraph", 2)); pipe.process(i.id)
        assertEquals(listOf("E:भाग", "E:मूल्य १२"), store.text(i.id, 1)!!.blocks.map { it.english })
    }
    @Test fun `bad catalogue answer still leaves the item ready`() = runBlocking {
        val i = store.sample(); api.answer = "sorry"; assertEquals(Pipeline.Outcome.DONE, pipe.process(i.id)); assertNull(store.get(i.id)!!.draft)
    }

    @Test fun `audio is made once`() = runBlocking {
        val i = store.sample(); pipe.process(i.id); val item = store.get(i.id)!!
        repeat(2) { assertNotNull(pipe.speak(item, 1, 0, Track.ORIGINAL)) }
        pipe.speak(item, 1, 0, Track.ENGLISH)
        assertEquals(listOf("hi-IN:शीर्षक", "en-IN:EN(शीर्षक)"), api.spoken)
    }
}

class ExportTest {
    private val store = Store(tempDir()); private val api = FakeApi(); private val pipe = Pipeline(store, api, tempDir(), 1)

    @Test fun `bag checksums match and links resolve`() = runBlocking {
        val i = store.sample(2, title = "नगर <b>गज़ट</b> 1931"); pipe.process(i.id); val item = store.get(i.id)!!
        pipe.speak(item, 1, 0, Track.ENGLISH); pipe.speak(item, 1, 1, Track.ENGLISH)
        val out = ByteArrayOutputStream(); Exporter(store).bag(item, out)
        System.getProperty("bag.out")?.let { File(it).writeBytes(out.toByteArray()) }
        val files = ZipInputStream(out.toByteArray().inputStream()).use { z -> generateSequence { z.nextEntry }.associate { it.name.substringAfter('/') to z.readBytes() } }
        fun lines(n: String) = files.getValue(n).decodeToString().trim().lines().map { it.split("  ", limit = 2) }
        val manifest = lines("manifest-sha256.txt")
        assertEquals(files.keys.filter { it.startsWith("data/") }.toSet(), manifest.map { it[1] }.toSet())
        (manifest + lines("tagmanifest-sha256.txt")).forEach { (h, p) -> assertEquals(h, MessageDigest.getInstance("SHA-256").digest(files.getValue(p)).hex(), p) }
        val oxum = manifest.sumOf { files.getValue(it[1]).size }
        assertContains(files.getValue("bag-info.txt").decodeToString(), "Payload-Oxum: $oxum.${manifest.size}")
        val html = files.getValue("data/index.html").decodeToString()
        Regex("(?:src|href)=\"([^\"#]+)\"").findAll(html).forEach { assertContains(files.keys, "data/" + it.groupValues[1]) }
        assertFalse("<b>" in html); assertContains(files.keys, "data/audio/english/page_001.mp3")
    }

    @Test fun `pdf text is found exactly in every script`() {
        val pdftotext = File("/usr/bin/pdftotext"); if (!pdftotext.exists()) return
        val words = Language.entries.map { it.native } + listOf("क्षत्रिय विद्यार्थी", "தமிழ்நாடு", "یہ 1931 کی کتاب ہے")
        val item = store.sample()
        val f = File.createTempFile("arca", ".pdf"); val img = store.pageFile(item.id, item.pages[0])
        PdfWriter(f.outputStream(), "नगर", "", "hi-IN").use { pdf -> words.forEach { pdf.page(img, 600, 800, listOf(Block("a", "paragraph", it, listOf(.1f, .1f, .9f, .3f)))) } }
        val p = ProcessBuilder(pdftotext.path, "-enc", "UTF-8", f.path, "-").redirectErrorStream(true).start()
        val text = p.inputStream.readBytes().decodeToString(); assertEquals(0, p.waitFor())
        assertFalse("Error" in text, text.take(500))
        val flat = text.replace(Regex("[\\u200e\\u200f\\u202a-\\u202e\\f]"), "").replace(Regex("\\s+"), " ")
        // pdftotext may move a number inside a right-to-left line, so mixed lines are checked word by word.
        words.flatMap { if ("1931" in it) it.split(" ") else listOf(it) }.forEach { assertContains(flat, it) }
    }
    @Test fun `greyscale jpeg is declared grey`() {
        val f = File.createTempFile("arcg", ".jpg").apply { writeBytes(jpeg(type = BufferedImage.TYPE_BYTE_GRAY)) }
        assertEquals("/DeviceGray", PdfWriter.colourSpace(f))
        f.writeBytes(jpeg()); assertEquals("/DeviceRGB", PdfWriter.colourSpace(f))
    }
}

class SarvamClientTest {
    private val server = MockWebServer().apply { start() }
    private val client = SarvamClient(server.url("/").toString().trimEnd('/'), backoffMs = 1) { "sk_test" }
    private fun reply(body: String, code: Int = 200) = server.enqueue(MockResponse.Builder().code(code).body(body).build())
    @AfterTest fun stop() = server.close()

    @Test fun `parse request has the documented fields`() = runBlocking {
        reply("""{"job_id":"j1","status":"pending"}""")
        val zip = File.createTempFile("arcp", ".zip").apply { writeBytes(byteArrayOf(1)) }
        assertEquals("j1", client.submitParse(zip, Language.ODIA, ContentType.MIXED, "k"))
        val r = server.takeRequest(); val body = r.body!!.utf8()
        assertEquals("/doc-ai/v1/job/parse", r.url.encodedPath); assertEquals("sk_test", r.headers["api-subscription-key"]); assertEquals("k", r.headers["Idempotency-Key"])
        listOf("name=\"file\"", "name=\"language\"", "od-IN", "name=\"content_type\"", "mixed").forEach { assertContains(body, it) }
    }
    @Test fun `faithful and everyday use different models`() = runBlocking {
        repeat(3) { reply("""{"translated_text":"Hello"}""") }
        client.translate("नमस्ते", Language.HINDI, TranslationStyle.FAITHFUL)
        client.translate("नमस्ते", Language.HINDI, TranslationStyle.EVERYDAY)
        client.translate("नमस्ते", Language.SANSKRIT, TranslationStyle.EVERYDAY)
        assertEquals(listOf("sarvam-translate:v1", "mayura:v1", "sarvam-translate:v1"), List(3) { Regex("\"model\":\"([^\"]+)").find(server.takeRequest().body!!.utf8())!!.groupValues[1] })
    }
    @Test fun `busy is retried, bad key and no credits are not`() = runBlocking {
        reply("{}", 429); reply("{}", 503); reply("""{"translated_text":"Hi"}""")
        assertEquals("Hi", client.translate("क", Language.HINDI, TranslationStyle.FAITHFUL)); assertEquals(3, server.requestCount)
        reply("{}", 403); assertEquals(SarvamException.Kind.BAD_KEY, assertFailsWith<SarvamException> { client.parseStatus("x") }.kind)
        reply("{}", 402); assertEquals(SarvamException.Kind.NO_CREDITS, assertFailsWith<SarvamException> { client.parseStatus("x") }.kind)
        reply("""{"error":{"message":"bad text"}}""", 400); assertEquals("bad text", assertFailsWith<SarvamException> { client.parseStatus("x") }.detail)
    }
    @Test fun `documented results decode`() = runBlocking {
        reply("""{"job_id":"j","type":"digitise","documents":[{"filename":"a","pages":[{"page_num":1,"status":"completed","image_width":10,"image_height":10,"blocks":[{"block_id":"p1-b1","text":"INVOICE","layout_tag":"section-title","reading_order":1,"coordinates":{"x1":80,"y1":74,"x2":505,"y2":134},"bbox_norm":[0.048,0.0592,0.3029,0.1072]}]}]}]}""")
        assertEquals("INVOICE", client.parseResults("j").documents[0].pages!![0].blocks!![0].text)
    }
    @Test fun `speech is decoded`() = runBlocking {
        reply("""{"audios":["${Base64.getEncoder().encodeToString(byteArrayOf(9, 8))}"]}""")
        assertContentEquals(byteArrayOf(9, 8), client.speak("नमस्ते", Language.HINDI)); assertContains(server.takeRequest().body!!.utf8(), "bulbul:v4-flash")
    }
    @Test fun `joining mp3 drops tags and length frames`() {
        val frame = ByteArray(417).also { it[0] = -1; it[1] = 0xFB.toByte(); it[2] = 0x90.toByte() }
        val info = frame.copyOf().also { "Info".toByteArray().copyInto(it, 36) }
        val id3 = "ID3".toByteArray() + byteArrayOf(4, 0, 0, 0, 0, 0, 5) + ByteArray(5)
        assertContentEquals(frame + frame, Mp3.join(List(2) { id3 + info + frame }))
    }
}
