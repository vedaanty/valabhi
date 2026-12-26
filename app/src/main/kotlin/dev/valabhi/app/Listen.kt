package dev.valabhi.app

import android.media.AudioAttributes
import android.media.AudioFocusRequest
import android.media.AudioManager
import android.media.MediaPlayer
import android.content.Context
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import dev.valabhi.core.*
import java.io.File
import java.io.IOException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.launch
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import kotlin.coroutines.resume

/** Reads a page aloud passage by passage. Audio is made on first listen and kept. */
class Listener(private val archive: Archive, private val scope: CoroutineScope, context: Context) {
    data class Now(val page: Int, val block: Int, val track: Track, val preparing: Boolean)

    var now by mutableStateOf<Now?>(null); private set
    var error by mutableStateOf<String?>(null)
    private var job: Job? = null
    private var player: MediaPlayer? = null
    private val audio = context.getSystemService(AudioManager::class.java)
    private val attributes = AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_MEDIA).setContentType(AudioAttributes.CONTENT_TYPE_SPEECH).build()
    private val focus = AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN).setAudioAttributes(attributes)
        .setOnAudioFocusChangeListener { if (it < 0) stop() }.build()

    fun stop() {
        job?.cancel(); job = null
        player?.release(); player = null
        now = null
        audio.abandonAudioFocusRequest(focus)
    }

    fun play(item: Item, page: Int, from: Int, track: Track) {
        stop(); error = null
        job = scope.launch {
            try {
                val blocks = withContext(Dispatchers.IO) { archive.store.text(item.id, page)?.blocks.orEmpty() }
                val queue = blocks.indices.filter { it >= from && archive.pipeline.spoken(blocks[it], track) != null }
                if (queue.isEmpty()) { error = "There is nothing to read aloud here."; return@launch }
                if (audio.requestAudioFocus(focus) != AudioManager.AUDIOFOCUS_REQUEST_GRANTED) return@launch
                coroutineScope {
                    var ahead = async(Dispatchers.IO) { archive.pipeline.speak(item, page, queue[0], track) }
                    queue.forEachIndexed { n, index ->
                        now = Now(page, index, track, preparing = true)
                        val file = ahead.await()
                        // Only one passage is made ahead, so stopping early costs little.
                        queue.getOrNull(n + 1)?.let { ahead = async(Dispatchers.IO) { archive.pipeline.speak(item, page, it, track) } }
                        now = Now(page, index, track, preparing = false)
                        if (file != null) playFile(file)
                    }
                }
            } catch (e: CancellationException) { throw e
            } catch (e: SarvamException) { error = e.detail
            } catch (_: IOException) { error = "The audio could not be made. Check the connection and try again." }
            now = null
            audio.abandonAudioFocusRequest(focus)
        }
    }

    private suspend fun playFile(file: File) = suspendCancellableCoroutine { cont ->
        val p = MediaPlayer()
        player = p
        p.setAudioAttributes(attributes)
        p.setOnCompletionListener { it.release(); if (player === it) player = null; if (cont.isActive) cont.resume(Unit) }
        p.setOnErrorListener { it, _, _ -> it.release(); if (player === it) player = null; if (cont.isActive) cont.resume(Unit); true }
        // If the next passage cannot be made, this one must not play on after the Stop button has gone.
        cont.invokeOnCancellation { if (player === p) { player = null; p.release() } }
        p.setDataSource(file.path); p.prepare(); p.start()
    }
}
