package dev.valabhi.core

import java.io.File
import java.io.IOException
import java.util.Base64
import java.util.concurrent.TimeUnit
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException
import kotlinx.coroutines.delay
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.*
import okhttp3.*
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.RequestBody.Companion.asRequestBody
import okhttp3.RequestBody.Companion.toRequestBody

class SarvamException(val kind: Kind, val detail: String) : IOException(detail) {
    enum class Kind { BAD_KEY, NO_CREDITS, DAILY_LIMIT, BUSY, REJECTED, GONE, CONFLICT, SERVER }
}

@Serializable
data class ParseUsage(val pages_total: Int = 0, val pages_processed: Int = 0)
@Serializable
data class JobStatus(val status: String, val usage: ParseUsage? = null) {
    val terminal get() = status in setOf("completed", "partially_completed", "failed", "rejected", "cancelled")
    val hasResults get() = status == "completed" || status == "partially_completed"
}
@Serializable
data class ParseResults(val documents: List<ParsedDocument> = emptyList())
@Serializable
data class ParsedDocument(val pages: List<ParsedPage>? = null)
@Serializable
data class ParsedPage(val page_num: Int, val status: String? = null, val blocks: List<ParsedBlock>? = null)
@Serializable
data class ParsedBlock(
    val block_id: String = "", val text: String? = null, val layout_tag: String? = null,
    val reading_order: Int? = null, val bbox_norm: List<Float>? = null,
)

interface SarvamApi {
    suspend fun submitParse(zip: File, language: Language, contentType: ContentType, idempotencyKey: String): String
    suspend fun parseStatus(jobId: String): JobStatus
    suspend fun parseResults(jobId: String): ParseResults
    /** [text] must be no longer than [translateLimit]. */
    suspend fun translate(text: String, from: Language, style: TranslationStyle): String
    suspend fun ask(system: String, user: String, schema: JsonObject, temperature: Double = 0.1): String
    suspend fun speak(text: String, language: Language, pace: Float = 1f): ByteArray
}

fun everyday(from: Language, style: TranslationStyle) = style == TranslationStyle.EVERYDAY && from.mayura
fun translateLimit(from: Language, style: TranslationStyle) = if (everyday(from, style)) 1000 else 2000

/**
 * Client for the Sarvam endpoints Valabhi uses. The app points [baseUrl] at the Valabhi server and
 * sends an install ID instead of a key ([viaServer]); the Sarvam key stays on the server (adr-0001).
 * The credential is read for every call and never logged.
 */
class SarvamClient(
    private val baseUrl: String = "https://api.sarvam.ai",
    private val translatePerMinute: Int = 55,
    private val backoffMs: Long = 1500,
    private val viaServer: Boolean = false,
    private val apiKey: () -> String,
) : SarvamApi {
    private val json = Json { ignoreUnknownKeys = true; coerceInputValues = true }
    private val jsonType = "application/json".toMediaType()
    // Redirects are off so the key header can never be replayed to another host.
    private val http = OkHttpClient.Builder()
        .connectTimeout(20, TimeUnit.SECONDS).readTimeout(90, TimeUnit.SECONDS).writeTimeout(120, TimeUnit.SECONDS)
        .followRedirects(false).build()
    private val limiter = RateLimiter(translatePerMinute, 60_000)

    override suspend fun submitParse(zip: File, language: Language, contentType: ContentType, idempotencyKey: String): String {
        if (viaServer) {
            val address = "$baseUrl/doc-ai/v1/job/parse?language=${language.code}&content_type=${contentType.api}"
            return field(call { url(address).header("Idempotency-Key", idempotencyKey).post(zip.asRequestBody("application/zip".toMediaType())) }, "job_id")
        }
        val form = MultipartBody.Builder("valabhi-$idempotencyKey").setType(MultipartBody.FORM)
            .addFormDataPart("file", zip.name, zip.asRequestBody("application/zip".toMediaType()))
            .addFormDataPart("language", language.code)
            .addFormDataPart("content_type", contentType.api)
            .addFormDataPart("output_format", "json")
            .build()
        val body = call { url("$baseUrl/doc-ai/v1/job/parse").header("Idempotency-Key", idempotencyKey).post(form) }
        return field(body, "job_id")
    }

    override suspend fun parseStatus(jobId: String): JobStatus =
        decode(call { url("$baseUrl/doc-ai/v1/job/$jobId/status") })

    override suspend fun parseResults(jobId: String): ParseResults =
        decode(call { url("$baseUrl/doc-ai/v1/job/$jobId/results") })

    override suspend fun translate(text: String, from: Language, style: TranslationStyle): String {
        val mayura = everyday(from, style)
        limiter.take()
        val request = buildJsonObject {
            put("input", text)
            put("source_language_code", from.code)
            put("target_language_code", Language.ENGLISH.code)
            put("model", if (mayura) "mayura:v1" else "sarvam-translate:v1")
            put("mode", if (mayura) "modern-colloquial" else "formal")
        }
        return field(call { url("$baseUrl/translate").post(request.toString().toRequestBody(jsonType)) }, "translated_text").trim()
    }

    override suspend fun ask(system: String, user: String, schema: JsonObject, temperature: Double): String {
        val request = buildJsonObject {
            put("model", "sarvam-105b")
            put("temperature", temperature)
            put("max_tokens", 4000)
            put("reasoning_effort", "low")
            putJsonArray("messages") {
                addJsonObject { put("role", "system"); put("content", system) }
                addJsonObject { put("role", "user"); put("content", user) }
            }
            putJsonObject("response_format") {
                put("type", "json_schema")
                putJsonObject("json_schema") { put("name", "catalogue"); put("strict", true); put("schema", schema) }
            }
        }
        val body = call { url("$baseUrl/v2/chat/completions").post(request.toString().toRequestBody(jsonType)) }
        return runCatching {
            json.parseToJsonElement(body).jsonObject["choices"]!!.jsonArray[0].jsonObject["message"]!!.jsonObject["content"]!!.jsonPrimitive.content
        }.getOrElse { throw unexpected() }
    }

    override suspend fun speak(text: String, language: Language, pace: Float): ByteArray {
        val voice = requireNotNull(language.voice) { "Bulbul does not speak ${language.english}" }
        val parts = Text.chunks(text, 2500).filter { Text.hasWords(it) }.map { piece ->
            val request = buildJsonObject {
                put("text", piece)
                put("language_code", language.code)
                put("model", "bulbul:v4-flash")
                put("speaker", voice)
                put("pace", pace)
                put("output_audio_codec", "mp3")
            }
            val body = call { url("$baseUrl/text-to-speech").post(request.toString().toRequestBody(jsonType)) }
            val audios = runCatching { json.parseToJsonElement(body).jsonObject["audios"]!!.jsonArray.map { it.jsonPrimitive.content } }
                .getOrElse { throw unexpected() }
            if (audios.isEmpty()) throw unexpected()
            try { Mp3.join(audios.map { Base64.getDecoder().decode(it) }) } catch (_: IllegalArgumentException) { throw unexpected() }
        }
        return Mp3.join(parts)
    }

    private fun field(body: String, name: String): String =
        runCatching { json.parseToJsonElement(body).jsonObject[name]!!.jsonPrimitive.contentOrNull!! }.getOrElse { throw unexpected() }

    private inline fun <reified T> decode(body: String): T =
        try { json.decodeFromString<T>(body) } catch (_: IllegalArgumentException) { throw unexpected() }

    private fun unexpected() = SarvamException(SarvamException.Kind.SERVER, "Sarvam sent a reply Valabhi does not understand.")

    private suspend fun call(build: Request.Builder.() -> Unit): String {
        val key = apiKey().trim()
        if (key.isEmpty()) throw SarvamException(SarvamException.Kind.BAD_KEY, "Add your Sarvam API key in Settings.")
        if (key.any { it.code !in 33..126 }) throw SarvamException(SarvamException.Kind.BAD_KEY, "The Sarvam API key contains characters a key cannot have.")
        var attempt = 0
        while (true) {
            val request = Request.Builder().apply(build).header(if (viaServer) "x-valabhi-device" else "api-subscription-key", key).build()
            val (code, retryAfter, daily, body) = http.newCall(request).await()
            if (code in 200..299) return body
            val message = errorMessage(body)?.replace(key, "[key]")
            if (daily) throw SarvamException(SarvamException.Kind.DAILY_LIMIT, message ?: "Today's free limit has been reached.")
            val retryable = code == 429 || code >= 500
            if (retryable && attempt < 4) {
                val wait = retryAfter?.let { it * 1000 } ?: (backoffMs shl attempt)
                attempt++
                delay(wait.coerceAtMost(60_000))
                continue
            }
            throw when {
                code == 401 || code == 403 -> SarvamException(SarvamException.Kind.BAD_KEY, "Sarvam did not accept the API key.")
                code == 402 -> SarvamException(SarvamException.Kind.NO_CREDITS, "Your Sarvam account is out of credits.")
                code == 429 -> SarvamException(SarvamException.Kind.BUSY, "Sarvam is limiting requests. Valabhi will try again.")
                code >= 500 -> SarvamException(SarvamException.Kind.SERVER, "Sarvam had a problem ($code).")
                code == 404 || code == 410 -> SarvamException(SarvamException.Kind.GONE, "Sarvam no longer has this job.")
                code == 409 -> SarvamException(SarvamException.Kind.CONFLICT, message ?: "Sarvam reported a conflict.")
                code == 400 || code == 422 -> SarvamException(SarvamException.Kind.REJECTED, message ?: "Sarvam refused the request ($code).")
                else -> SarvamException(SarvamException.Kind.SERVER, message ?: "Sarvam refused the request ($code).")
            }
        }
    }

    private fun errorMessage(body: String): String? = runCatching {
        val root = json.parseToJsonElement(body).jsonObject
        val error = root["error"] ?: root["detail"] ?: root["message"]
        when (error) {
            is JsonObject -> error["message"]?.jsonPrimitive?.contentOrNull
            is JsonPrimitive -> error.contentOrNull
            else -> null
        }
    }.getOrNull()?.take(300)

    private data class Reply(val code: Int, val retryAfter: Long?, val dailyLimit: Boolean, val body: String)

    private suspend fun Call.await(): Reply = suspendCancellableCoroutine { cont ->
        cont.invokeOnCancellation { cancel() }
        enqueue(object : Callback {
            override fun onFailure(call: Call, e: IOException) { if (cont.isActive) cont.resumeWithException(e) }
            override fun onResponse(call: Call, response: Response) {
                val result = runCatching { response.use { Reply(it.code, it.header("Retry-After")?.toLongOrNull(), it.header("X-Valabhi-Limit") == "daily", it.body.string()) } }
                if (cont.isActive) result.fold({ cont.resume(it) }, { cont.resumeWithException(it) })
            }
        })
    }
}

/** Allows [max] calls in any sliding window of [windowMs]. */
class RateLimiter(private val max: Int, private val windowMs: Long, private val now: () -> Long = { System.nanoTime() / 1_000_000 }) {
    private val taken = ArrayDeque<Long>()
    private val lock = Mutex()
    suspend fun take() = lock.withLock {
        while (true) {
            val t = now()
            while (taken.isNotEmpty() && t - taken.first() >= windowMs) taken.removeFirst()
            if (taken.size < max) { taken.addLast(t); return@withLock }
            delay(windowMs - (t - taken.first()))
        }
    }
}

object Mp3 {
    /** Joins MP3 clips, dropping tags and length headers that describe only one clip. */
    fun join(clips: List<ByteArray>): ByteArray =
        if (clips.size == 1) clips[0] else clips.map(::frames).fold(ByteArray(0)) { a, b -> a + b }

    fun frames(b: ByteArray): ByteArray {
        var start = 0
        if (b.size > 10 && b[0] == 'I'.code.toByte() && b[1] == 'D'.code.toByte() && b[2] == '3'.code.toByte())
            start = 10 + ((b[6].toInt() and 127) shl 21 or ((b[7].toInt() and 127) shl 14) or ((b[8].toInt() and 127) shl 7) or (b[9].toInt() and 127))
        if (start >= b.size) return ByteArray(0)
        val len = frameLength(b, start)
        if (len != null && start + len <= b.size) {
            val head = String(b, start, minOf(len, 64), Charsets.ISO_8859_1)
            if ("Xing" in head || "Info" in head) start += len
        }
        var end = b.size
        if (end - start >= 128 && String(b, end - 128, 3, Charsets.ISO_8859_1) == "TAG") end -= 128
        return b.copyOfRange(start, end)
    }

    private fun frameLength(b: ByteArray, i: Int): Int? {
        if (i + 4 > b.size) return null
        val h1 = b[i + 1].toInt() and 255; val h2 = b[i + 2].toInt() and 255
        if ((b[i].toInt() and 255) != 255 || (h1 and 0xE0) != 0xE0 || (h1 shr 1 and 3) != 1) return null // Layer III only
        val mpeg1 = (h1 shr 3 and 3) == 3
        val v1 = intArrayOf(0, 32, 40, 48, 56, 64, 80, 96, 112, 128, 160, 192, 224, 256, 320, 0)
        val v2 = intArrayOf(0, 8, 16, 24, 32, 40, 48, 56, 64, 80, 96, 112, 128, 144, 160, 0)
        val rate = (if (mpeg1) v1 else v2)[h2 shr 4] * 1000
        val base = intArrayOf(44100, 48000, 32000, 0)[h2 shr 2 and 3]
        val hz = when (h1 shr 3 and 3) { 3 -> base; 2 -> base / 2; 0 -> base / 4; else -> 0 }
        if (rate == 0 || hz == 0) return null
        return (if (mpeg1) 144 else 72) * rate / hz + (h2 shr 1 and 1)
    }
}
