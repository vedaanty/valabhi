package dev.archiver.core

object Text {
    private val rowRe = Regex("<tr[^>]*>(.*?)</tr>", setOf(RegexOption.IGNORE_CASE, RegexOption.DOT_MATCHES_ALL))
    private val cellRe = Regex("<t[dh](?:\\s[^>]*)?>(.*?)</t[dh]>", setOf(RegexOption.IGNORE_CASE, RegexOption.DOT_MATCHES_ALL))
    private val breakRe = Regex("<br\\s*/?>", RegexOption.IGNORE_CASE)
    private val tagRe = Regex("</?[a-zA-Z][^>]*>")

    fun tableRows(html: String): List<List<String>> =
        rowRe.findAll(html).map { r -> cellRe.findAll(r.groupValues[1]).map { strip(it.groupValues[1]) }.toList() }
            .filter { it.isNotEmpty() }.toList()

    fun tableHtml(rows: List<List<String>>): String = buildString {
        append("<table>")
        rows.forEach { row -> append("<tr>"); row.forEach { append("<td>").append(escape(it)).append("</td>") }; append("</tr>") }
        append("</table>")
    }

    fun strip(html: String): String = html.replace(breakRe, " ").replace(tagRe, "")
        .replace("&nbsp;", " ").replace("&lt;", "<").replace("&gt;", ">").replace("&quot;", "\"")
        .replace("&#39;", "'").replace("&amp;", "&").trim()

    fun escape(s: String): String = s.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;").replace("\"", "&quot;")

    /** Plain reading text: tables become one line per row. */
    fun plain(text: String): String =
        if (text.contains("<table", ignoreCase = true)) {
            val rows = tableRows(text)
            if (rows.isEmpty()) strip(text) else rows.joinToString("\n") { r -> r.filter { it.isNotBlank() }.joinToString(", ") }
        } else text.replace(breakRe, "\n").trim()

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
