package ly.anoma.hex.keyboard

import ly.anoma.hex.own.hexColor

import android.Manifest
import android.content.ClipDescription
import android.content.Intent
import android.content.pm.PackageManager
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.view.inputmethod.InputConnection
import android.view.inputmethod.InputContentInfo
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast
import ly.anoma.hex.R
import ly.anoma.hex.own.AnnotateLink
import ly.anoma.hex.own.AudioAttachmentFiles
import ly.anoma.hex.own.AudioAttachmentLink
import ly.anoma.hex.own.AudioAttachmentService
import ly.anoma.hex.own.AudioPreview
import ly.anoma.hex.own.MeetingLink
import ly.anoma.hex.own.RecorderDock
import ly.anoma.hex.own.VoiceShape
import ly.anoma.hex.useInter
import kotlin.math.roundToInt

/** An observer of one explicitly started audio attachment. Closing this editor does not discard or stop a visible
 * foreground recording. Only this original, still-valid editor may accept its audio directly. */
internal class AudioAttachmentBar(private val ime: HexKeyboard, private val leave: () -> Unit) : LinearLayout(ime) {
    private val session = ime.editorSession
    private val connection = ime.currentInputConnection
    private val field = ime.currentInputEditorInfo
    private var owner: String? = null
    private var playKey: View? = null
    private val playback = AudioPreview(context, ::previewLook) { tell(R.string.audio_preview_failed) }
    private var closed = false
    private var delivery = AudioDelivery()
    private var shown: AudioAttachmentLink.Phase? = null
    private fun dp(value: Int) = (value * resources.displayMetrics.density).roundToInt()
    private fun active() = AudioAttachmentLink.current?.takeIf { it.id == owner }
    private val heard: () -> Unit = { refresh() }
    init { gravity = Gravity.CENTER_VERTICAL; AudioAttachmentLink.heard += heard }

    /** The editor is authority only for its own explicit handoff, never for the foreground service lifetime. */
    private fun valid() = !closed && connection != null && connection === ime.currentInputConnection &&
        field?.packageName == ime.currentInputEditorInfo?.packageName && field?.fieldId == ime.currentInputEditorInfo?.fieldId &&
        ime.acceptsPaste(session) && ime.isInputViewShown && ime.engine.mayReadAloud && !ime.engine.exerciseField
    private fun acceptsAudio() = ime.currentInputEditorInfo?.contentMimeTypes.orEmpty().any { ClipDescription.compareMimeTypes(AudioAttachmentFiles.MIME, it) }
    private fun canDeliver() = valid() && active()?.phase == AudioAttachmentLink.Phase.Ready
    private fun tell(name: Int) = Toast.makeText(context, name, Toast.LENGTH_LONG).show()
    private fun key(icon: Int, name: Int, action: () -> Unit) = barKey(context, ImageView(context).apply { setImageResource(icon) }, VoiceShape.Square, action).apply {
        contentDescription = context.getString(name)
    }
    fun start() {
        if (!valid()) return leave()
        AudioAttachmentLink.recover(context)
        if (AudioAttachmentLink.busy || AudioAttachmentLink.current?.phase == AudioAttachmentLink.Phase.Ready) {
            AudioAttachmentLink.review(context); return leave()
        }
        if (!allowed(ime) || ime.checkSelfPermission(Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED || !AudioAttachmentService.visible(context)) {
            AudioAttachmentLink.review(context); return leave()
        }
        delivery = AudioDelivery(); shown = null
        owner = AudioAttachmentLink.begin(context)
        showControls()
        if (owner == null) { AudioAttachmentLink.review(context); leave(); return }
        refresh()
    }
    private fun refresh() {
        if (closed) return
        val take = active() ?: return
        if (!valid()) return leave()
        if (shown == take.phase) return
        // The same attached dock draws its own clock and buttons, without creating another microphone.
        if (shown in setOf(AudioAttachmentLink.Phase.Recording, AudioAttachmentLink.Phase.Paused) &&
            take.phase in setOf(AudioAttachmentLink.Phase.Recording, AudioAttachmentLink.Phase.Paused)) {
            shown = take.phase; return
        }
        shown = take.phase; playKey = null; removeAllViews()
        when (take.phase) {
            AudioAttachmentLink.Phase.Starting, AudioAttachmentLink.Phase.Finishing -> label(if (take.phase == AudioAttachmentLink.Phase.Starting) R.string.audio_starting else R.string.audio_finishing)
            AudioAttachmentLink.Phase.Failed -> {
                label(take.problem.takeIf { it != 0 } ?: R.string.audio_record_failed)
                addView(key(R.drawable.ic_own_audio_attachment, R.string.audio_review) { AudioAttachmentLink.review(context); leave() }, LayoutParams(dp(48), -1))
            }
            AudioAttachmentLink.Phase.Recording, AudioAttachmentLink.Phase.Paused -> addView(RecorderDock(context, R.string.audio_attachment,
                { active()?.elapsedNow() ?: 0L }, { active()?.phase == AudioAttachmentLink.Phase.Paused },
                { command(if (active()?.phase == AudioAttachmentLink.Phase.Paused) AudioAttachmentService.RESUME else AudioAttachmentService.PAUSE) },
                { command(AudioAttachmentService.STOP) }, { command(AudioAttachmentService.DISCARD); leave() }), LayoutParams(-1, -1))
            AudioAttachmentLink.Phase.Ready -> {
                addView(key(R.drawable.ic_cancel, R.string.audio_discard) { confirmDiscard() }, LayoutParams(dp(48), -1))
                label(R.string.audio_ready)
                if (take.files.size == 1) { val play = key(R.drawable.ic_own_play, R.string.audio_preview, ::preview); playKey = play; addView(play, LayoutParams(dp(48), -1)) }
                addView(key(R.drawable.ic_own_audio_attachment, R.string.audio_record_again) { confirmDiscard(restart = true) }, LayoutParams(dp(48), -1))
                val direct = take.files.size == 1 && acceptsAudio()
                addView(key(if (direct) R.drawable.ic_check else R.drawable.ic_own_audio_share,
                    if (direct) R.string.audio_attach else R.string.audio_share, ::deliver), LayoutParams(dp(48), -1))
            }
        }
    }
    private fun label(id: Int) { addView(TextView(context).apply { useInter(500); textSize = 14f; setText(id); maxLines = 1; gravity = Gravity.CENTER_VERTICAL; setTextColor(context.hexColor(R.color.ink)) }, LayoutParams(0, -1, 1f)) }
    private fun command(action: String) { owner?.let { AudioAttachmentLink.command(context, it, action) } }
    private var discardArmed = 0L
    private var discardForRestart = false
    private fun confirmDiscard(restart: Boolean = false) {
        if (discardForRestart != restart || discardArmed <= android.os.SystemClock.elapsedRealtime()) {
            discardForRestart = restart; discardArmed = android.os.SystemClock.elapsedRealtime() + 4000; tell(R.string.recording_discard_confirm); return
        }
        discardArmed = 0; stopPlayer(); owner?.let { AudioAttachmentLink.discard(context, it) }
        if (restart && valid()) start() else leave()
    }
    private fun preview() { if (canDeliver()) active()?.files?.singleOrNull()?.let(playback::toggle) }
    private fun previewLook() {
        val key = playKey as? ViewGroup ?: return
        val playing = playback.state in setOf(AudioPreview.State.Starting, AudioPreview.State.Playing)
        (key.getChildAt(1) as ImageView).setImageResource(if (playing) R.drawable.ic_own_pause else R.drawable.ic_own_play)
        key.contentDescription = context.getString(if (playing) R.string.audio_pause_preview else R.string.audio_preview)
    }

    /** The direct advertised MIME route is first. A rejection/unsupported editor offers native sharing on this same
     * explicit tap. A lost editor never sends into a newly focused field: the private draft remains in Review. */
    private fun deliver() {
        if (!delivery.available || !canDeliver()) return
        val id = owner ?: return
        val take = AudioAttachmentLink.claimDelivery(id) ?: return
        stopPlayer()
        val exported = AudioAttachmentFiles.export(context, take)
        if (exported == null) { AudioAttachmentLink.endDelivery(context, id, false); tell(R.string.audio_share_failed); return }
        val result = delivery.route(take.files.size == 1 && acceptsAudio(), ::canDeliver, commit = {
            val unmarked = runCatching { ime.engine.unmark() }.isSuccess
            if (!unmarked || !canDeliver()) false else runCatching {
                connection?.commitContent(InputContentInfo(exported.uris.single(), ClipDescription(context.getString(R.string.audio_attachment), arrayOf(AudioAttachmentFiles.MIME))),
                    InputConnection.INPUT_CONTENT_GRANT_READ_URI_PERMISSION, null) == true
            }.getOrDefault(false)
        }, share = {
            runCatching {
                if (!canDeliver()) return@runCatching false
                ime.startActivity(Intent.createChooser(exported.shareIntent(context), context.getString(R.string.audio_share)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)); true
            }.getOrDefault(false)
        })
        val sent = result == AudioDelivery.Result.Inserted || result == AudioDelivery.Result.Shared
        if (!sent) exported.drop()
        // An opened chooser isn't proof of delivery. Keep its private original until explicitly discarded.
        AudioAttachmentLink.endDelivery(context, id, result == AudioDelivery.Result.Inserted)
        if (sent || result == AudioDelivery.Result.Stale) leave() else if (result == AudioDelivery.Result.Failed) tell(R.string.audio_share_failed)
    }
    private fun stopPlayer() = playback.stop()
    private fun showControls() { AudioAttachmentLink.controlsVisible(this, owner?.takeIf { !closed && isAttachedToWindow && isShown }) }
    override fun onAttachedToWindow() { super.onAttachedToWindow(); showControls() }
    override fun onVisibilityAggregated(isVisible: Boolean) { super.onVisibilityAggregated(isVisible); showControls() }
    fun close() { if (closed) return; closed = true; AudioAttachmentLink.controlsVisible(this, null); AudioAttachmentLink.heard -= heard; stopPlayer() }
    override fun onDetachedFromWindow() { close(); super.onDetachedFromWindow() }
    companion object {
        fun allowed(ime: HexKeyboard) = ime.engine.mayReadAloud && !ime.engine.exerciseField && MeetingLink.live == null && AnnotateLink.live == null
    }
}
