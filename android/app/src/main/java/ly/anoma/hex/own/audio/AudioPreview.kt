package ly.anoma.hex.own

import android.content.Context
import android.media.AudioAttributes
import android.media.AudioFocusRequest
import android.media.AudioManager
import android.media.MediaPlayer
import android.os.Handler
import android.os.Looper
import java.io.File
import ly.anoma.hex.R

/** Explicit completed-file playback shares h4x's supported mediaPlayback foreground route, including on Android
 * versions that suppress audio from an IME in the background. Never starts recording or grants editor content. */
internal class AudioPreview(private val context: Context, private val changed: () -> Unit, private val refused: () -> Unit) {
    enum class State { Idle, Starting, Playing, Paused }
    var state = State.Idle; private set
    var file: File? = null; private set
    private var player: MediaPlayer? = null
    private var ticket = 0L
    private val audio = context.getSystemService(AudioManager::class.java)
    private val sound = AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_MEDIA).setContentType(AudioAttributes.CONTENT_TYPE_SPEECH).build()
    private val focus = AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN_TRANSIENT).setAudioAttributes(sound)
        .setOnAudioFocusChangeListener({ change -> if (change < 0 && state == State.Playing) pause() }, Handler(Looper.getMainLooper())).build()
    fun toggle(next: File) {
        if (file == next && state == State.Playing) { pause(); return }
        if (file == next && state == State.Starting) { stop(); return }
        if (file != next || state != State.Paused) { stop(); file = next }
        state = State.Starting; changed()
        ticket = Playback.start(context, ready = {
            if (state == State.Starting && file == next) open(next)
        }, ended = { failed -> stop(); if (failed) refused() }, title = R.string.audio_preview, detail = R.string.audio_review_note)
    }
    private fun open(next: File) {
        if (audio.requestAudioFocus(focus) != AudioManager.AUDIOFOCUS_REQUEST_GRANTED) { stop(); refused(); return }
        val opened = runCatching {
            val source = player ?: MediaPlayer().also { active ->
                player = active; active.setAudioAttributes(sound); active.setDataSource(next.absolutePath)
                active.setOnCompletionListener { if (player === it) stop() }
                active.setOnErrorListener { failed, _, _ -> if (player === failed) { stop(); refused() }; true }
                active.prepare()
            }
            source.start()
        }.isSuccess
        if (!opened) { stop(); refused(); return }
        state = State.Playing; changed()
    }
    private fun pause() {
        if (state != State.Playing) return
        if (runCatching { player?.pause() }.isFailure) { stop(); refused(); return }
        state = State.Paused; releaseRoute(); changed()
    }
    private fun releaseRoute() {
        val owner = ticket; ticket = 0L
        if (owner != 0L) Playback.close(owner)
        runCatching { audio.abandonAudioFocusRequest(focus) }
    }
    fun stop() {
        state = State.Idle; file = null; val active = player; player = null; runCatching { active?.release() }
        releaseRoute(); changed()
    }
}
