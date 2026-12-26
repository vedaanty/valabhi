package dev.valabhi.core

object Text {
    private val rowRe = Regex("<tr[^>]*>(.*?)(?:</tr>|(?=<tr)|$)", setOf(RegexOption.IGNORE_CASE, RegexOption.DOT_MATCHES_ALL))
    private val cellRe = Regex("<t[dh](\\s[^>]*)?>(.*?)(?:</t[dh]>|(?=<t[dh][\\s>])|$)", setOf(RegexOption.IGNORE_CASE, RegexOption.DOT_MATCHES_ALL))
    private val tableRe = Regex("<table[^>]*>.*?(?:</table>|$)", setOf(RegexOption.IGNORE_CASE, RegexOption.DOT_MATCHES_ALL))
    private val breakRe = Regex("<br\\s*/?>", RegexOption.IGNORE_CASE)
    private val tagRe = Regex("</?[a-zA-Z][^>]*>")

    sealed interface Segment
    data class Prose(val text: String) : Segment
    data class Table(val rows: List<List<String>>) : Segment

    /** Splits block text into prose and tables, in order, losing neither. */
    fun segments(s: String): List<Segment> {
        val out = mutableListOf<Segment>()
        var at = 0
        for (m in tableRe.findAll(s)) {
            s.substring(at, m.range.first).takeIf { it.isNotBlank() }?.let { out += Prose(prose(it)) }
            val rows = tableRows(m.value)
            if (rows.isNotEmpty()) out += Table(rows) else strip(m.value).takeIf { it.isNotBlank() }?.let { out += Prose(it) }
            at = m.range.last + 1
        }
        s.substring(at).takeIf { it.isNotBlank() }?.let { out += Prose(prose(it)) }
        return out
    }

    private fun prose(s: String) = s.replace(breakRe, "\n").trim()

    /** Rows of equal meaning by column: a merged cell keeps its text once and leaves blanks for the rest. */
    fun tableRows(html: String): List<List<String>> {
        val covered = HashMap<Int, MutableSet<Int>>()
        return rowRe.findAll(html).mapIndexed { r, row ->
            val cells = mutableListOf<String>()
            fun skip() { while (cells.size in covered[r].orEmpty()) cells += "" }
            for (c in cellRe.findAll(row.groupValues[1])) {
                skip()
                val wide = span(c.groupValues[1], "colspan"); val tall = span(c.groupValues[1], "rowspan")
                for (dr in 1 until tall) for (dc in 0 until wide) covered.getOrPut(r + dr) { mutableSetOf() } += cells.size + dc
                cells += strip(c.groupValues[2])
                repeat(wide - 1) { cells += "" }
            }
            skip()
            cells.toList()
        }.toList().filter { it.isNotEmpty() }
    }

    private fun span(attributes: String, name: String) =
        Regex("$name\\s*=\\s*[\"']?(\\d+)", RegexOption.IGNORE_CASE).find(attributes)?.groupValues?.get(1)?.toIntOrNull()?.coerceIn(1, 50) ?: 1

    /**
     * Joins lines broken only by the width of the printed column, mending words split by a hyphen.
     * Verse, where most lines end in punctuation, keeps its lines.
     */
    fun flow(s: String): String {
        val lines = s.lines().map { it.trim() }.filter { it.isNotEmpty() }
        if (lines.size < 2) return lines.joinToString("")
        val body = lines.dropLast(1)
        if (body.count { it.last() in "।॥,;.!?:\"”،؛۔؟" } * 2 > body.size) return lines.joinToString("\n")
        val full = lines.maxOf { it.length }
        val out = StringBuilder(lines[0])
        for ((i, next) in lines.drop(1).withIndex()) {
            val split = out.length > 1 && out.last() == '-' && (out[out.length - 2].isLetter() || isMark(out[out.length - 2])) && next[0].isLetter()
            // A line that stops well short of the column ended on purpose, as in an address or a letterhead.
            if (!split && lines[i].length < full * 0.6) { out.append('\n').append(next); continue }
            // English hyphens are usually meant (well-known); Indian scripts use them only to break a word.
            if (split) { if (needsEnglish(next.take(1))) out.setLength(out.length - 1) } else out.append(' ')
            out.append(next)
        }
        return out.toString()
    }

    /** True if there is anything here that is not already in Latin letters. */
    fun needsEnglish(s: String) = s.any { it.isLetter() && Character.UnicodeScript.of(it.code) != Character.UnicodeScript.LATIN }

    /** Indian and Arabic digits as 0-9, for the English side. */
    fun latinDigits(s: String) = s.map { c -> if (c.code > 127 && c.isDigit()) '0' + Character.digit(c, 10) else c }.joinToString("")

    /** Whole numbers in [s], whatever digits they are written in. */
    fun numbers(s: String): Set<String> = Regex("\\d+").findAll(latinDigits(s)).map { it.value.trimStart('0') }.toSet()

    private val preambleRe = Regex("(?i)^\\W*here('s| is) (the|a|an)?\\s*(english )?translation\\b.*:\\s*$")
    private val chatterRe = Regex("(?i)\\btranslation of the (input|given|provided) (text|word|phrase|sentence)\\b" +
        "|\\bthe input text\\b|\\b(correct|english|literal) translation (is|would be)\\s*:|^\\W*here('s| is) the (english )?translation\\s*:")

    /** Drops a model's "Here is the translation:" line. Null if the reply is still talk about the text. */
    fun withoutChatter(s: String): String? {
        val rest = if (preambleRe.containsMatchIn(s.lineSequence().first())) s.lines().drop(1).joinToString("\n").trim() else s
        return rest.takeIf { it.isNotEmpty() && !chatterRe.containsMatchIn(it) }
    }

    private val yearRe = Regex("(?<!\\d)(\\d{4})(?!\\d)")

    /**
     * A year no paper record is likely to carry; usually a misread digit. Allows the Common, Saka and
     * Samvat eras (1700-2100), Bengali, Fasli and Hijri (1200-1460) and Kollam (1000-1210).
     */
    fun oddYear(s: String): Boolean = yearRe.findAll(latinDigits(s)).any { m ->
        m.value.toInt().let { it !in 1700..2100 && it !in 1000..1460 }
    }

    /** The longest run of letters in [s], not counting vowel signs: 1 for an abbreviation such as தி or वि. */
    fun longestWord(s: String): Int {
        var best = 0; var run = 0
        for (c in s) when { c.isLetter() -> { run++; best = maxOf(best, run) }; isMark(c) -> {}; else -> run = 0 }
        return best
    }

    /** Escapes characters that Markdown would act on, so OCR text cannot pose as structure. */
    fun markdown(s: String): String = s.lines().joinToString("\n") { line ->
        val safe = line.replace(Regex("([\\\\`*_\\[\\]<|])"), "\\\\$1")
        if (Regex("^\\s*([#>+=~-]|\\d+[.)])").containsMatchIn(safe)) safe.replaceFirst(Regex("^(\\s*\\d*)"), "$1\\\\") else safe
    }

    fun tableHtml(rows: List<List<String>>): String = buildString {
        append("<table>")
        rows.forEach { row -> append("<tr>"); row.forEach { append("<td>").append(escape(it)).append("</td>") }; append("</tr>") }
        append("</table>")
    }

    fun strip(html: String): String = html.replace(breakRe, " ").replace(tagRe, "")
        .replace("&nbsp;", " ").replace("&lt;", "<").replace("&gt;", ">").replace("&quot;", "\"")
        .replace("&#39;", "'").replace("&amp;", "&").trim()

    fun escape(s: String): String = s.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;").replace("\"", "&quot;")

    /** Reading text: printed line breaks mended, tables as one line per row. */
    fun plain(text: String): String = segments(text).joinToString("\n") { seg ->
        when (seg) {
            is Prose -> flow(seg.text)
            is Table -> seg.rows.joinToString("\n") { r -> r.filter { it.isNotBlank() }.joinToString(", ") }
        }
    }

    /** Text line by line as printed, for the layer behind the scan. */
    fun printed(text: String): String = segments(text).joinToString("\n") { seg ->
        when (seg) { is Prose -> seg.text; is Table -> seg.rows.joinToString("\n") { it.joinToString(" ") } }
    }

    fun hasWords(s: String) = s.any { it.isLetter() }

    /**
     * Splits [s] into pieces no longer than [limit], preferring line, then sentence, then word
     * boundaries. Joining the pieces gives back exactly [s].
     */
    fun chunks(s: String, limit: Int): List<String> {
        require(limit > 1)
        val out = mutableListOf<String>()
        var rest = s
        while (rest.length > limit) {
            val window = rest.substring(0, limit)
            var cut = window.lastIndexOf('\n') + 1
            if (cut < limit / 3) cut = window.lastIndexOfAny(charArrayOf('।', '॥', '.', '?', '!', '۔', '؟', '᱾', '꯫')) + 1
            if (cut < limit / 3) cut = window.lastIndexOf(' ') + 1
            if (cut < limit / 3) {
                cut = limit
                // Never split a surrogate pair or separate a vowel sign from its letter.
                while (cut > limit / 2 && (rest[cut].isLowSurrogate() || isMark(rest[cut]))) cut--
            }
            out += rest.substring(0, cut)
            rest = rest.substring(cut)
        }
        if (rest.isNotEmpty()) out += rest
        return out
    }

    private fun isMark(c: Char) = when (Character.getType(c).toByte()) {
        Character.NON_SPACING_MARK, Character.COMBINING_SPACING_MARK, Character.ENCLOSING_MARK -> true
        else -> c == '‍' || c == '‌'
    }

    /** A file name that is safe on every common file system and keeps Indian scripts. */
    fun fileName(title: String): String {
        val clean = title.map { if (it.isLetterOrDigit() || isMark(it) || it in " -_.,()") it else ' ' }.joinToString("")
            .replace(Regex("\\s+"), " ").trim(' ', '.')
        var end = minOf(clean.length, 60)
        while (end in 1 until clean.length && (isMark(clean[end]) || clean[end].isLowSurrogate())) end--
        return clean.substring(0, end).trim(' ', '.').ifEmpty { "Untitled" }
    }
}
