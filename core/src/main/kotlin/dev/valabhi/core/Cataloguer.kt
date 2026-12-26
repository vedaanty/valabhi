package dev.valabhi.core

import kotlinx.serialization.Serializable
import kotlinx.serialization.json.*

/** Drafts a catalogue entry with Sarvam 105B. Every title, creator and date must quote the page, and code checks the quote. */
class Cataloguer(private val api: SarvamApi) {
    @Serializable private data class Field(val value: String? = null, val quote: String? = null)
    @Serializable private data class Reply(
        val title: Field? = null, val creator: Field? = null, val date: Field? = null,
        val kind: String? = null, val subjects: List<String> = emptyList(), val summary: String? = null,
    )

    suspend fun draft(item: Item, pages: List<PageText>): CatalogueDraft? {
        val words = pages.associate { p -> p.number to p.blocks.filter { it.kind != BlockKind.PICTURE }.joinToString("\n") { Text.plain(it.text) } }
        if (words.values.none(Text::hasWords)) return null
        val sample = StringBuilder()
        for ((n, text) in words) {
            if (sample.length > 9000) break
            sample.append("\n[Page $n]\n").append(text.take(3500).replace('<', '‹')).append('\n')
        }
        val request = "<record>$sample</record>\nDraft the catalogue entry for this ${item.lang.english} record."
        suspend fun attempt(temperature: Double): Reply? {
            val answer = api.ask(SYSTEM, request, SCHEMA, temperature)
            return runCatching { LENIENT.decodeFromString<Reply>(answer.substringAfter("```json").substringBeforeLast("```").trim()) }.getOrNull()
        }
        // The model now and then returns every field blank; one more try usually fills them.
        var reply = attempt(0.1)
        if (reply?.title?.value.isNullOrBlank()) reply = attempt(0.4) ?: reply
        if (reply == null) return null
        val flat = words.mapValues { squash(it.value) }
        fun check(f: Field?): Suggestion {
            val value = f?.value.orEmpty().trim().take(200)
            val quote = squash(f?.quote.orEmpty())
            if (value.isEmpty()) return Suggestion()
            val page = if (quote.length < 3) null else flat.entries.firstOrNull { quote in it.value }?.key
            return Suggestion(value, f?.quote.orEmpty().trim().take(300), page ?: 0, page != null)
        }
        return CatalogueDraft(check(reply.title), check(reply.creator), check(reply.date), reply.kind.orEmpty().trim().take(60),
            reply.subjects.map { it.trim() }.filter { it.isNotEmpty() }.distinct().take(6), reply.summary.orEmpty().trim().take(600))
    }

    private fun squash(s: String) = s.filter { it.isLetterOrDigit() || Character.getType(it).let { t -> t == 6 || t == 8 } }.lowercase()

    companion object {
        private val LENIENT = Json { ignoreUnknownKeys = true; coerceInputValues = true }
        /** Shared with the server, which accepts no other use of the chat model. */
        private val SHARED = Json.parseToJsonElement(Cataloguer::class.java.getResourceAsStream("/catalogue.json")!!.use { it.readBytes().decodeToString() }).jsonObject
        private val SYSTEM = SHARED["system"]!!.jsonPrimitive.content
        val SCHEMA = SHARED["schema"]!!.jsonObject
    }
}
