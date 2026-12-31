package ly.anoma.hex.keyboard

import android.Manifest
import android.content.ClipData
import android.content.ClipDescription
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.drawable.GradientDrawable
import android.media.AudioAttributes
import android.media.MediaPlayer
import android.media.MediaRecorder
import android.os.SystemClock
import android.view.Gravity
import android.view.View
import android.view.inputmethod.InputConnection
import android.view.inputmethod.InputContentInfo
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast
import androidx.core.content.FileProvider
import ly.anoma.hex.R
import ly.anoma.hex.own.AnnotateLink
import ly.anoma.hex.own.MeetingLink
import ly.anoma.hex.own.VoiceShape
import ly.anoma.hex.useInter
import java.io.File
import java.util.Locale
import java.util.UUID
import kotlin.math.roundToInt

/** A short, local voice attachment in the keyboard strip: record, stop, listen, then explicitly attach or share.
 * No transcription, upload, auto-send or recording in another field. The editor owns the attachment only after
 * accepting commitContent; apps without a rich-audio input may instead be chosen in the Android share sheet. */
internal class AudioAttachmentBar(private val ime: HexKeyboard, private val leave: () -> Unit) : LinearLayout(ime) {
    private val session = ime.editorSession
    private val connection = ime.currentInputConnection
    private val field = ime.currentInputEditorInfo
    private val root = File(ime.cacheDir, "voice-attachments")
    private val drafts = File(ime.cacheDir, "voice-attachment-drafts")
    private var file: File? = null
    private var recorder: MediaRecorder? = null
    private var player: MediaPlayer? = null
    private var began = 0L
    private var duration = 0L
    private var closed = false
    private var retained = false
    private val delivery = AudioDelivery()
    private fun dp(value: Int) = (value * resources.displayMetrics.density).roundToInt()
    private val samples = FloatArray(24)
    private val waveform = object : View(context) {
        private val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply { strokeWidth = dp(2).toFloat(); strokeCap = Paint.Cap.ROUND }
        override fun onDraw(canvas: Canvas) {
            paint.color = context.getColor(if (recorder != null) R.color.recording else R.color.accent)
            val step = width.toFloat() / samples.size
            val mid = height / 2f
            samples.forEachIndexed { index, level ->
                val half = dp(1) + level * (height * .32f)
                canvas.drawLine((index + .5f) * step, mid - half, (index + .5f) * step, mid + half, paint)
            }
        }
    }
    private val time = TextView(context).apply {
        useInter(500); textSize = 14f; includeFontPadding = false; fontFeatureSettings = "tnum"
        setTextColor(context.getColor(R.color.ink)); gravity = Gravity.CENTER_VERTICAL
    }
    private val stopIcon = ImageView(context).apply { setImageResource(R.drawable.ic_own_stop) }
    private val playIcon = ImageView(context).apply { setImageResource(R.drawable.ic_own_play) }
    private val attachIcon = ImageView(context)
    private val stopKey = barKey(context, stopIcon, VoiceShape.Square, ::stop)
    private val playKey = barKey(context, playIcon, VoiceShape.Square, ::preview)
    private val againKey = barKey(context, ImageView(context).apply { setImageResource(R.drawable.ic_own_audio_attachment) }, VoiceShape.Square, ::start)
    private val attachKey = barKey(context, attachIcon, VoiceShape.Square, ::deliver)
    private val tick = object : Runnable {
        override fun run() {
            if (closed) return
            if (!valid() || ime.checkSelfPermission(Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) return leave()
            val active = recorder
            if (active != null) {
                val elapsed = SystemClock.elapsedRealtime() - began
                if (elapsed >= MAX_MS) return stop()
                samples.copyInto(samples, 0, 1, samples.size)
                samples[samples.lastIndex] = (runCatching { active.maxAmplitude }.getOrDefault(0) / 32767f).coerceIn(0f, 1f)
                clock(elapsed); waveform.invalidate()
            }
            postDelayed(this, 100)
        }
    }

    init {
        gravity = Gravity.CENTER_VERTICAL
        fun addKey(key: View, name: Int) {
            key.contentDescription = context.getString(name)
            addView(key, LayoutParams(dp(46), -1))
        }
        addKey(barKey(context, ImageView(context).apply { setImageResource(R.drawable.ic_cancel) }, VoiceShape.Scallop, leave), R.string.audio_discard)
        addView(LinearLayout(context).apply {
            gravity = Gravity.CENTER_VERTICAL
            background = GradientDrawable().apply { setColor(context.getColor(R.color.key)); cornerRadius = dp(100).toFloat() }
            setPadding(dp(9), 0, dp(9), 0)
            addView(time, LayoutParams(-2, -1))
            addView(waveform, LayoutParams(0, -1, 1f).apply { marginStart = dp(8) })
        }, LayoutParams(0, -1, 1f).apply { topMargin = dp(5); bottomMargin = dp(5) })
        addKey(stopKey, R.string.audio_stop)
        addKey(playKey, R.string.audio_preview)
        addKey(againKey, R.string.audio_record_again)
        addKey(attachKey, R.string.audio_attach)
        clock(0); buttons()
    }

    /** @cc: permission, original non-sensitive editor and visible keyboard are required throughout. */
    private fun valid() = !closed && connection != null && connection === ime.currentInputConnection &&
        field?.packageName == ime.currentInputEditorInfo?.packageName && field?.fieldId == ime.currentInputEditorInfo?.fieldId &&
        ime.acceptsPaste(session) && ime.isInputViewShown && allowed(ime)

    private fun acceptsAudio() = ime.currentInputEditorInfo?.contentMimeTypes.orEmpty().any { ClipDescription.compareMimeTypes(MIME, it) }
    private fun canDeliver() = valid() && ime.checkSelfPermission(Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED
    private fun clock(ms: Long) { val sec = ms / 1000; time.text = String.format(Locale.ROOT, "%02d:%02d", sec / 60, sec % 60) }
    private fun tell(name: Int) = Toast.makeText(context, name, Toast.LENGTH_LONG).show()
    private fun buttons() {
        val listening = recorder != null
        val ready = !listening && file != null
        stopKey.visibility = if (listening) VISIBLE else GONE
        playKey.visibility = if (ready) VISIBLE else GONE
        againKey.visibility = if (ready) VISIBLE else GONE
        attachKey.visibility = if (ready) VISIBLE else GONE
        val shareOnly = !acceptsAudio()
        attachIcon.setImageResource(if (shareOnly) R.drawable.ic_own_audio_share else R.drawable.ic_check)
        attachKey.contentDescription = context.getString(if (shareOnly) R.string.audio_share else R.string.audio_attach)
        val playing = runCatching { player?.isPlaying == true }.getOrDefault(false)
        playIcon.setImageResource(if (playing) R.drawable.ic_own_pause else R.drawable.ic_own_play)
        playKey.contentDescription = context.getString(if (playing) R.string.audio_pause_preview else R.string.audio_preview)
    }

    fun start() {
        if (!valid()) return leave()
        if (ime.checkSelfPermission(Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) {
            tell(R.string.audio_permission); return leave()
        }
        if (recorder != null) return
        stopPlayer(); discard()
        drafts.mkdirs()
        // Bounded cache lifetime; discard never touches a different session's current recording.
        for (folder in listOf(root, drafts)) folder.listFiles()?.filter { it.isFile && System.currentTimeMillis() - it.lastModified() > KEEP_MS }?.forEach(File::delete)
        val take = File(drafts, "voice-${UUID.randomUUID()}.m4a")
        file = take
        samples.fill(0f)
        val opened = runCatching {
            MediaRecorder(context).also { active ->
                recorder = active
                active.setAudioSource(MediaRecorder.AudioSource.MIC)
                active.setOutputFormat(MediaRecorder.OutputFormat.MPEG_4)
                active.setAudioEncoder(MediaRecorder.AudioEncoder.AAC)
                active.setAudioChannels(1)
                active.setAudioSamplingRate(44100)
                active.setAudioEncodingBitRate(96000)
                active.setOutputFile(take.absolutePath)
                active.setOnErrorListener { failed, _, _ -> if (recorder === failed) { tell(R.string.audio_record_failed); leave() } }
                active.prepare(); active.start()
            }
        }.isSuccess
        if (!opened) { tell(R.string.audio_record_failed); return leave() }
        began = SystemClock.elapsedRealtime(); duration = 0L; clock(0); buttons()
        time.contentDescription = context.getString(R.string.audio_recording)
        removeCallbacks(tick); post(tick)
    }

    private fun stop() {
        if (!valid()) return leave()
        val active = recorder ?: return
        recorder = null
        duration = SystemClock.elapsedRealtime() - began
        val saved = runCatching { active.stop() }.isSuccess
        runCatching { active.release() }
        if (!saved || file?.length().let { it == null || it <= 0L }) { tell(R.string.audio_record_failed); return leave() }
        time.contentDescription = null; clock(duration); buttons()
    }

    private fun preview() {
        if (!valid()) return leave()
        if (recorder != null) return
        val take = file ?: return
        val existing = player
        if (existing != null) {
            if (runCatching { if (existing.isPlaying) existing.pause() else existing.start() }.isFailure) {
                stopPlayer(); tell(R.string.audio_preview_failed)
            }
            buttons(); return
        }
        val opened = runCatching {
            MediaPlayer().also { active ->
                player = active
                active.setAudioAttributes(AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_MEDIA).setContentType(AudioAttributes.CONTENT_TYPE_SPEECH).build())
                active.setDataSource(take.absolutePath)
                active.setOnCompletionListener { if (player === it) { stopPlayer(); buttons() } }
                active.setOnErrorListener { failed, _, _ -> if (player === failed) { stopPlayer(); tell(R.string.audio_preview_failed); buttons() }; true }
                active.prepare(); active.start()
            }
        }.isSuccess
        if (!opened) { stopPlayer(); tell(R.string.audio_preview_failed) }
        buttons()
    }

    /** @cc: one explicit tap delivers a stopped recording. Prefer the advertised rich-content route; only a rejection
     * or unsupported editor opens the system chooser, never a send action or a background transfer. */
    private fun deliver() {
        if (!delivery.available) return
        if (!canDeliver()) return leave()
        if (recorder != null) return
        val draft = file ?: return
        stopPlayer()
        // Until this tap the file is outside every FileProvider root. Move the completed file, not microphone data.
        val take = if (draft.parentFile == root) draft else {
            root.mkdirs()
            File(root, draft.name).also { shared ->
                if (!draft.renameTo(shared)) return tell(R.string.audio_share_failed)
                file = shared
            }
        }
        val uri = runCatching { FileProvider.getUriForFile(ime, "${ime.packageName}.words", take) }.getOrNull()
            ?: return tell(R.string.audio_share_failed)
        val result = delivery.route(acceptsAudio(), ::canDeliver, commit = {
            // unmark may synchronously restart an editor: validate again immediately before granting.
            val unmarked = runCatching { ime.engine.unmark() }.isSuccess
            if (!unmarked || !canDeliver()) false else {
                retained = true
                val accepted = runCatching {
                    connection?.commitContent(InputContentInfo(uri, ClipDescription(context.getString(R.string.audio_attachment), arrayOf(MIME))),
                        InputConnection.INPUT_CONTENT_GRANT_READ_URI_PERMISSION, null) == true
                }.getOrDefault(false)
                if (!accepted) retained = false
                accepted
            }
        }, share = {
            // Construct and launch the chooser only on the explicit fallback route, never after editor acceptance.
            val shown = runCatching {
                val share = Intent(Intent.ACTION_SEND).setType(MIME).putExtra(Intent.EXTRA_STREAM, uri).apply {
                    clipData = ClipData.newUri(ime.contentResolver, context.getString(R.string.audio_attachment), uri)
                    addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                }
                if (!canDeliver()) return@runCatching false
                // Launching can end input. Keep the granted file until its cache expiry, never a global grant.
                retained = true
                ime.startActivity(Intent.createChooser(share, context.getString(R.string.audio_share)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                true
            }.getOrDefault(false)
            if (!shown) retained = false
            shown
        })
        when (result) {
            AudioDelivery.Result.Inserted, AudioDelivery.Result.Shared -> leave()
            AudioDelivery.Result.Stale -> if (closed) take.delete() else leave()
            AudioDelivery.Result.Failed -> if (closed) take.delete() else if (!canDeliver()) leave()
                else { buttons(); tell(R.string.audio_share_failed) }
            AudioDelivery.Result.Ignored -> Unit
        }
    }

    private fun stopPlayer() { val active = player; player = null; runCatching { active?.release() } }
    private fun discard() { if (!retained) file?.delete(); file = null }
    fun close() {
        if (closed) return
        closed = true; removeCallbacks(tick)
        val active = recorder; recorder = null
        if (active != null) { runCatching { active.stop() }; runCatching { active.release() } }
        stopPlayer(); discard()
    }
    override fun onDetachedFromWindow() { close(); super.onDetachedFromWindow() }

    companion object {
        private const val MIME = "audio/mp4"
        private const val MAX_MS = 5 * 60 * 1000L
        private const val KEEP_MS = 24 * 60 * 60 * 1000L
        fun allowed(ime: HexKeyboard) = ime.engine.mayReadAloud && !ime.engine.exerciseField && MeetingLink.live == null && AnnotateLink.live == null
    }
}
