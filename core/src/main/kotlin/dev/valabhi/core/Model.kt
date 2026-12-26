package dev.valabhi.core

import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

val ArchiveJson = Json { prettyPrint = true; ignoreUnknownKeys = true; encodeDefaults = true }

/** A language Document AI reads. [mayura] and [speech] say which other Sarvam models cover it. */
enum class Language(val code: String, val english: String, val native: String, val mayura: Boolean = false, val voice: String? = null) {
    HINDI("hi-IN", "Hindi", "हिन्दी", true, "simran_hi_narration"),
    BENGALI("bn-IN", "Bengali", "বাংলা", true, "roopa_bn_conversational"),
    MARATHI("mr-IN", "Marathi", "मराठी", true, "ritu_mr_narration"),
    TELUGU("te-IN", "Telugu", "తెలుగు", true, "lavanya_te_narration"),
    TAMIL("ta-IN", "Tamil", "தமிழ்", true, "meenakshi_ta_narration"),
    GUJARATI("gu-IN", "Gujarati", "ગુજરાતી", true, "pooja_gu_conversational"),
    URDU("ur-IN", "Urdu", "اردو"),
    KANNADA("kn-IN", "Kannada", "ಕನ್ನಡ", true, "chaitra_kn_narration"),
    ODIA("od-IN", "Odia", "ଓଡ଼ିଆ", true, "debasish_or_narration"),
    MALAYALAM("ml-IN", "Malayalam", "മലയാളം", true, "nimisha_ml_companion"),
    PUNJABI("pa-IN", "Punjabi", "ਪੰਜਾਬੀ", true, "harpreet_pa_narration"),
    ASSAMESE("as-IN", "Assamese", "অসমীয়া"),
    MAITHILI("mai-IN", "Maithili", "मैथिली"),
    SANSKRIT("sa-IN", "Sanskrit", "संस्कृतम्"),
    NEPALI("ne-IN", "Nepali", "नेपाली"),
    KONKANI("kok-IN", "Konkani", "कोंकणी"),
    SINDHI("sd-IN", "Sindhi", "سنڌي"),
    DOGRI("doi-IN", "Dogri", "डोगरी"),
    KASHMIRI("ks-IN", "Kashmiri", "کٲشُر"),
    MANIPURI("mni-IN", "Manipuri", "ꯃꯩꯇꯩꯂꯣꯟ"),
    BODO("brx-IN", "Bodo", "बर'"),
    SANTALI("sat-IN", "Santali", "ᱥᱟᱱᱛᱟᱲᱤ"),
    ENGLISH("en-IN", "English", "English", false, "simran_en_narration");

    val rightToLeft get() = this == URDU || this == SINDHI || this == KASHMIRI
    /** HTML language tag. Odia's standard code is "or", not Sarvam's "od". */
    val htmlTag get() = if (this == ODIA) "or-IN" else code

    companion object {
        fun of(code: String) = entries.firstOrNull { it.code == code } ?: HINDI
    }
}

enum class ContentType(val api: String) { PRINTED("printed"), HANDWRITTEN("handwritten"), MIXED("mixed") }
enum class TranslationStyle { FAITHFUL, EVERYDAY }
enum class Status { QUEUED, READING, TRANSLATING, READY, FAILED }
enum class Track(val folder: String) { ORIGINAL("original"), ENGLISH("english") }

@Serializable
data class PageRef(val number: Int, val image: String, val sha256: String, val width: Int, val height: Int, val bytes: Long = 0)

/** One Document AI job: at most [BATCH_PAGES] consecutive pages. [attempt] rises when a job fails, so a retry is a new job. */
@Serializable
data class Batch(val first: Int, val count: Int, val jobId: String? = null, val done: Boolean = false, val attempt: Int = 1)

@Serializable
data class HistoryEvent(val at: String, val what: String)

@Serializable
data class Item(
    val id: String,
    val title: String,
    val language: String,
    val contentType: ContentType = ContentType.PRINTED,
    val style: TranslationStyle = TranslationStyle.FAITHFUL,
    val createdAt: String,
    val creator: String = "",
    val date: String = "",
    val rights: String = "",
    val notes: String = "",
    val pages: List<PageRef> = emptyList(),
    val status: Status = Status.QUEUED,
    val error: String? = null,
    /** Bumped on every "process again", so a new run gets new idempotency keys. */
    val run: Int = 1,
    val batches: List<Batch> = emptyList(),
    val translatedPages: Int = 0,
    val history: List<HistoryEvent> = emptyList(),
    /** Machine-written, until [catalogued]. */
    val draft: CatalogueDraft? = null,
    /** A person has checked the catalogue entry. */
    val catalogued: Boolean = false,
    val kind: String = "",
    val subjects: List<String> = emptyList(),
    /** Where a ready-made sample came from. */
    val source: String = "",
) {
    val lang get() = Language.of(language)
    val needsEnglish get() = lang != Language.ENGLISH
    val pagesRead get() = batches.filter { it.done }.sumOf { it.count }
}

/** A suggested value and the words on the page it rests on. [found] is checked by code, not by the model. */
@Serializable
data class Suggestion(val value: String = "", val quote: String = "", val page: Int = 0, val found: Boolean = false) {
    /** The value has a number its quote does not: the model has corrected or changed what the page says. */
    val differs get() = found && Regex("\\d+").findAll(value).any { it.value.trimStart('0') !in Text.latinDigits(quote) }
}

@Serializable
data class CatalogueDraft(
    val title: Suggestion = Suggestion(), val creator: Suggestion = Suggestion(), val date: Suggestion = Suggestion(),
    val kind: String = "", val subjects: List<String> = emptyList(), val summary: String = "",
)

@Serializable
data class Block(
    val id: String,
    val tag: String,
    /** As returned by Document AI. Tables are HTML. */
    val text: String,
    /** left, top, right, bottom, each 0..1; empty if unknown. */
    val box: List<Float> = emptyList(),
    val english: String? = null,
    val translationFailed: Boolean = false,
) {
    val kind get() = BlockKind.of(tag, text)
    fun on(track: Track) = if (track == Track.ENGLISH) english else text
}

enum class BlockKind {
    TITLE, HEADING, BODY, TABLE, PICTURE, FURNITURE;

    companion object {
        fun of(tag: String, text: String): BlockKind {
            val t = tag.lowercase().replace('_', '-').replace(' ', '-')
            return when {
                text.contains("<table", ignoreCase = true) -> TABLE
                t.endsWith("caption") -> BODY
                t in setOf("image", "photograph", "chart", "diagram", "figure", "picture", "signature", "logo", "stamp") ->
                    // Ornamental lettering is tagged as an image but holds words, not a description.
                    if (text.length <= 60 && Text.needsEnglish(text)) HEADING else PICTURE
                t in setOf("header", "footer", "page-number", "folio") -> FURNITURE
                t in setOf("headline", "chapter-title", "title") -> TITLE
                t in setOf("section-title", "sub-headline", "heading") -> HEADING
                else -> BODY
            }
        }
    }
}

@Serializable
data class PageText(val number: Int, val blocks: List<Block> = emptyList(), val failed: Boolean = false)

/** Small batches keep each upload short and show progress sooner. Document AI allows 20. */
const val BATCH_PAGES = 5
/** Upload ceiling per batch; the server accepts 25 MB. */
const val BATCH_BYTES = 18_000_000L
