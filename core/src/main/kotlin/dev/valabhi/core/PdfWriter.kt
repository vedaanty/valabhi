package dev.valabhi.core

import java.io.ByteArrayOutputStream
import java.io.Closeable
import java.io.File
import java.io.OutputStream
import java.util.Locale
import java.util.zip.Deflater
import java.util.zip.DeflaterOutputStream
import kotlin.math.ceil
import kotlin.math.sqrt

/**
 * Writes a PDF of page images with an invisible text layer. Each UTF-16 unit is its own character
 * code with an exact Unicode mapping, so searching and copying Indian scripts works however the
 * script is shaped. The font has no visible glyphs (the method Tesseract uses).
 */
class PdfWriter(out: OutputStream, title: String, author: String, language: String) : Closeable {
    private val out = out.buffered()
    private var pos = 0L
    private val offsets = sortedMapOf<Int, Long>()
    private val pages = mutableListOf<Int>()
    private var next = 10

    init {
        raw("%PDF-1.7\n%âãÏÓ\n")
        obj(1, "<< /Type /Catalog /Pages 2 0 R /Lang ${string(language)} /ViewerPreferences << /DisplayDocTitle true >> >>")
        obj(3, "<< /Title ${string(title)} /Author ${string(author)} /Producer ${string("Valabhi")} >>")
        obj(4, "<< /Type /Font /Subtype /Type0 /BaseFont /GlyphLessFont /Encoding /Identity-H /DescendantFonts [5 0 R] /ToUnicode 6 0 R >>")
        obj(5, "<< /Type /Font /Subtype /CIDFontType2 /BaseFont /GlyphLessFont /CIDToGIDMap 7 0 R /DW 500 " +
            "/CIDSystemInfo << /Registry (Adobe) /Ordering (Identity) /Supplement 0 >> /FontDescriptor 8 0 R >>")
        stream(6, "", TO_UNICODE.toByteArray(Charsets.ISO_8859_1))
        stream(7, "", ByteArray(1 shl 17) { if (it % 2 == 1) 1 else 0 })
        obj(8, "<< /Type /FontDescriptor /FontName /GlyphLessFont /Flags 5 /FontBBox [0 0 500 1000] /Ascent 1000 /Descent -1 /CapHeight 1000 /ItalicAngle 0 /StemV 80 /FontFile2 9 0 R >>")
        val font = PdfWriter::class.java.getResourceAsStream("/glyphless.ttf")!!.use { it.readBytes() }
        stream(9, "/Length1 ${font.size}", font)
    }

    fun page(jpeg: File, width: Int, height: Int, blocks: List<Block>) {
        val w = if (width <= height) 595.0 else 842.0
        val h = w * height / width
        val image = next++; val content = next++; val page = next++
        begin(image)
        raw("<< /Type /XObject /Subtype /Image /Width $width /Height $height /ColorSpace ${colourSpace(jpeg)} /BitsPerComponent 8 /Filter /DCTDecode /Length ${jpeg.length()} >>\nstream\n")
        jpeg.inputStream().use { input -> val buf = ByteArray(1 shl 16); while (true) { val n = input.read(buf); if (n < 0) break; out.write(buf, 0, n); pos += n } }
        raw("\nendstream\nendobj\n")
        val text = buildString {
            append("q ${n(w)} 0 0 ${n(h)} 0 0 cm /Im0 Do Q\n")
            blocks.forEach { append(layer(it, w, h)) }
        }
        stream(content, "", text.toByteArray(Charsets.ISO_8859_1))
        obj(page, "<< /Type /Page /Parent 2 0 R /MediaBox [0 0 ${n(w)} ${n(h)}] /Contents $content 0 R /Resources << /XObject << /Im0 $image 0 R >> /Font << /F1 4 0 R >> >> >>")
        pages += page
    }

    /** Document AI locates blocks, not lines, so lines are spread evenly over the block's box. */
    private fun layer(block: Block, w: Double, h: Double): String {
        val text = Text.printed(block.text).filterNot { it.isSurrogate() } // one code per UTF-16 unit cannot carry a pair
        if (text.isBlank()) return ""
        val box = block.box.takeIf { it.size == 4 } ?: listOf(0.05f, 0.05f, 0.95f, 0.95f)
        val bw = (box[2] - box[0]) * w; val bh = (box[3] - box[1]) * h
        if (bw < 1 || bh < 1) return ""
        val paragraphs = text.lines().filter { it.isNotBlank() }
        val guess = ceil(sqrt(text.length * 0.55 * bh / bw)).toInt().coerceIn(1, 200)
        val perLine = ceil(text.length.toDouble() / guess).toInt().coerceAtLeast(8)
        // Document AI keeps printed line breaks; only a block returned as one long line needs a guess.
        val lines = if (paragraphs.size > 1) paragraphs.map { it.trim() + " " } else paragraphs.flatMap { wrap(it, perLine) }
        val step = bh / lines.size
        val size = (step * 0.8).coerceIn(1.0, 72.0)
        return buildString {
            append("BT 3 Tr /F1 ${n(size)} Tf\n")
            lines.forEachIndexed { i, line ->
                val natural = line.length * size * 0.5
                val scale = (bw / natural * 100).coerceIn(5.0, 400.0)
                append("${n(scale)} Tz 1 0 0 1 ${n(box[0] * w)} ${n(h - box[1] * h - step * (i + 0.8))} Tm <")
                visual(line).forEach { append("%04X".format(Locale.ROOT, it.code)) }
                append("> Tj\n")
            }
            append("ET\n")
        }
    }

    /** PDF readers expect characters left to right as drawn, so Urdu, Sindhi and Kashmiri are reordered. */
    private fun visual(line: String): String {
        val chars = line.toCharArray()
        if (!java.text.Bidi.requiresBidi(chars, 0, chars.size)) return line
        val bidi = java.text.Bidi(line, java.text.Bidi.DIRECTION_DEFAULT_LEFT_TO_RIGHT)
        val order = Array(chars.size) { it }
        java.text.Bidi.reorderVisually(ByteArray(chars.size) { bidi.getLevelAt(it).toByte() }, 0, order, 0, order.size)
        return String(CharArray(chars.size) { chars[order[it]] })
    }

    private fun wrap(s: String, width: Int): List<String> {
        val lines = mutableListOf<String>()
        val line = StringBuilder()
        for (word in s.trim().split(Regex("\\s+"))) {
            if (line.isNotEmpty() && line.length + word.length + 1 > width) { lines += "$line "; line.clear() }
            if (line.isNotEmpty()) line.append(' ')
            line.append(word)
        }
        if (line.isNotEmpty()) lines += line.toString()
        return lines
    }

    override fun close() {
        obj(2, "<< /Type /Pages /Count ${pages.size} /Kids [${pages.joinToString(" ") { "$it 0 R" }}] >>")
        val xref = pos
        raw("xref\n0 $next\n0000000000 65535 f \n")
        for (i in 1 until next) raw("%010d 00000 n \n".format(Locale.ROOT, offsets.getValue(i)))
        raw("trailer\n<< /Size $next /Root 1 0 R /Info 3 0 R >>\nstartxref\n$xref\n%%EOF\n")
        out.close()
    }

    private fun raw(s: String) { val b = s.toByteArray(Charsets.ISO_8859_1); out.write(b); pos += b.size }
    private fun begin(id: Int) { offsets[id] = pos; raw("$id 0 obj\n") }
    private fun obj(id: Int, body: String) { begin(id); raw("$body\nendobj\n") }
    private fun stream(id: Int, extra: String, data: ByteArray) {
        val packed = ByteArrayOutputStream().also { b -> DeflaterOutputStream(b, Deflater(9)).use { it.write(data) } }.toByteArray()
        begin(id); raw("<< /Length ${packed.size} /Filter /FlateDecode $extra >>\nstream\n")
        out.write(packed); pos += packed.size
        raw("\nendstream\nendobj\n")
    }
    private fun string(s: String) = "<FEFF" + s.toByteArray(Charsets.UTF_16BE).hex().uppercase() + ">"
    private fun n(d: Double) = "%.2f".format(Locale.ROOT, d)

    companion object {
        /** Reads the JPEG header: greyscale scans need a different colour space. */
        fun colourSpace(jpeg: File): String = java.io.DataInputStream(jpeg.inputStream().buffered()).use { s ->
            try {
                if (s.readUnsignedShort() != 0xFFD8) return "/DeviceRGB"
                while (true) {
                    if (s.readUnsignedByte() != 0xFF) return "/DeviceRGB"
                    var marker = s.readUnsignedByte()
                    while (marker == 0xFF) marker = s.readUnsignedByte()
                    if (marker == 0xD9 || marker == 0xDA) return "/DeviceRGB"
                    val body = ByteArray(maxOf(0, s.readUnsignedShort() - 2)).also(s::readFully)
                    if (marker in 0xC0..0xCF && marker !in setOf(0xC4, 0xC8, 0xCC) && body.size >= 6)
                        return when (body[5].toInt()) { 1 -> "/DeviceGray"; 4 -> "/DeviceCMYK"; else -> "/DeviceRGB" }
                }
                @Suppress("UNREACHABLE_CODE") "/DeviceRGB"
            } catch (_: java.io.EOFException) { "/DeviceRGB" }
        }

        private const val TO_UNICODE = "/CIDInit /ProcSet findresource begin\n12 dict begin\nbegincmap\n" +
            "/CIDSystemInfo << /Registry (Adobe) /Ordering (UCS) /Supplement 0 >> def\n/CMapName /Adobe-Identity-UCS def\n/CMapType 2 def\n" +
            "1 begincodespacerange\n<0000> <FFFF>\nendcodespacerange\n1 beginbfrange\n<0000> <FFFF> <0000>\nendbfrange\n" +
            "endcmap\nCMapName currentdict /CMap defineresource pop\nend\nend\n"
    }
}
