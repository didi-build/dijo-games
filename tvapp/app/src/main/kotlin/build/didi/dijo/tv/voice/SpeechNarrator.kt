package build.didi.dijo.tv.voice

import android.content.Context
import android.media.AudioAttributes
import android.media.MediaPlayer
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import build.didi.dijo.tv.core.tutorial.CueTimes
import build.didi.dijo.tv.core.tutorial.VoiceManifest
import build.didi.dijo.tv.ui.preview.Narrator
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CancellableContinuation
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withTimeoutOrNull
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicInteger
import kotlin.coroutines.resume

/**
 * The tutorial voice (D33). A recorded clip in the APK (`assets/voice/<game>-<beat>.mp3`, beats
 * counted from 1) is played when there is one; otherwise the TV's own text-to-speech reads the
 * caption. If neither works the tutorial simply runs silent.
 */
class SpeechNarrator(context: Context) : Narrator {
    private val app = context.applicationContext
    private val manifest: VoiceManifest? = runCatching {
        app.assets.open("voice/manifest.json").bufferedReader().use { VoiceManifest.parse(it.readText()) }
    }.getOrNull()
    private val ready = CompletableDeferred<Boolean>()
    private val waiting = ConcurrentHashMap<String, CancellableContinuation<Unit>>()
    private val ids = AtomicInteger()
    private var player: MediaPlayer? = null

    private val tts: TextToSpeech = TextToSpeech(app) { status -> ready.complete(status == TextToSpeech.SUCCESS) }.apply {
        setOnUtteranceProgressListener(object : UtteranceProgressListener() {
            override fun onStart(utteranceId: String) {}
            override fun onDone(utteranceId: String) = finish(utteranceId)
            @Deprecated("Deprecated in Java")
            override fun onError(utteranceId: String) = finish(utteranceId)
            override fun onError(utteranceId: String, errorCode: Int) = finish(utteranceId)
            override fun onStop(utteranceId: String, interrupted: Boolean) = finish(utteranceId)
        })
    }

    private fun finish(id: String) { waiting.remove(id)?.let { if (it.isActive) it.resume(Unit) } }

    override suspend fun speak(gameId: String, beat: Int, text: String) {
        // Only a clip that says exactly this line (the manifest records what each says).
        if (manifest?.clipFor(gameId, beat, text) != null && playClip("voice/${VoiceManifest.clipName(gameId, beat)}")) return
        if (withTimeoutOrNull(3_000) { ready.await() } != true) return
        suspendCancellableCoroutine { cont ->
            val id = "dijo-${ids.incrementAndGet()}"
            waiting[id] = cont
            cont.invokeOnCancellation { waiting.remove(id); tts.stop() }
            tts.setSpeechRate(0.95f)
            if (tts.speak(text, TextToSpeech.QUEUE_FLUSH, null, id) != TextToSpeech.SUCCESS) finish(id)
        }
    }

    override fun cues(gameId: String, beat: Int, text: String): CueTimes? =
        manifest?.clipFor(gameId, beat, text)?.let { CueTimes(text, it.wordStarts) }

    /** Plays an asset clip to the end; false if it couldn't be played. */
    private suspend fun playClip(path: String): Boolean {
        val mp = runCatching {
            MediaPlayer().apply {
                app.assets.openFd(path).use { setDataSource(it.fileDescriptor, it.startOffset, it.length) }
                setAudioAttributes(AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_MEDIA).setContentType(AudioAttributes.CONTENT_TYPE_SPEECH).build())
                prepare()
            }
        }.getOrNull() ?: return false
        player = mp
        suspendCancellableCoroutine { cont ->
            mp.setOnCompletionListener { if (cont.isActive) cont.resume(Unit) }
            mp.setOnErrorListener { _, _, _ -> if (cont.isActive) cont.resume(Unit); true }
            cont.invokeOnCancellation { runCatching { mp.stop() } }
            mp.start()
        }
        mp.release()
        if (player === mp) player = null
        return true
    }

    override fun stop() {
        runCatching { tts.stop() }
        player?.let { runCatching { it.stop() } }
    }

    fun release() {
        stop()
        player?.release()
        player = null
        tts.shutdown()
    }
}
