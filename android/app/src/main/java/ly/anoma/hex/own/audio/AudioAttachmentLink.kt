package ly.anoma.hex.own

import android.Manifest
import android.app.NotificationManager
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.SystemClock
import java.io.File
import java.util.UUID
import ly.anoma.hex.R

/** Same-process ownership for one explicit, local audio take. A view is an observer, never the microphone owner. */
internal object AudioAttachmentLink {
    enum class Phase { Starting, Recording, Paused, Finishing, Ready, Failed }
    data class Take(val id: String, val phase: Phase, val elapsed: Long = 0, val changedAt: Long = SystemClock.elapsedRealtime(),
                    val files: List<File> = emptyList(), val problem: Int = 0) {
        fun elapsedNow() = elapsed + if (phase == Phase.Recording) (SystemClock.elapsedRealtime() - changedAt).coerceAtLeast(0) else 0
        val active get() = phase in setOf(Phase.Starting, Phase.Recording, Phase.Paused, Phase.Finishing)
    }
    var current: Take? = null; private set
    val heard = linkedSetOf<() -> Unit>()
    val busy get() = current?.active == true
    private var pending: String? = null
    private var delivering: String? = null
    private val controls = java.util.WeakHashMap<Any, String>()
    fun controlsVisible(surface: Any, id: String?) { if (id == null) controls.remove(surface) else controls[surface] = id }
    fun controlsShown(id: String) = controls.values.any { it == id }

    private fun tell(next: Take?) { current = next; heard.toList().forEach { it() } }
    fun begin(context: Context): String? {
        if (AnywhereLink.detachedRecording || AnywhereLink.keyboardRecording || busy || current?.phase == Phase.Ready) return null
        if (context.checkSelfPermission(Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED ||
            !AudioAttachmentService.visible(context)) return null
        val id = UUID.randomUUID().toString()
        pending = id; tell(Take(id, Phase.Starting))
        runCatching { context.startForegroundService(Intent(context, AudioAttachmentService::class.java).setAction(AudioAttachmentService.START).putExtra(AudioAttachmentService.ID, id)) }
            .onFailure { pending = null; fail(id, R.string.audio_foreground_failed) }
        return id
    }
    fun claim(id: String): Boolean = (pending == id && current?.id == id && current?.phase == Phase.Starting).also { if (it) pending = null }
    fun update(next: Take) { if (current?.id == next.id) tell(next) }
    fun fail(id: String, problem: Int) = update(Take(id, Phase.Failed, problem = problem))
    fun command(context: Context, id: String, action: String) {
        if (current?.id != id || !busy) return
        runCatching { context.startService(Intent(context, AudioAttachmentService::class.java).setAction(action).putExtra(AudioAttachmentService.ID, id)) }
    }
    /** A local explicit review is independent of the current text field. Opening it never starts a capture. */
    fun review(context: Context) {
        runCatching { context.startActivity(Intent(context, AudioAttachmentActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
    }
    fun recover(context: Context) {
        if (busy || current?.phase == Phase.Ready || delivering != null) return
        val files = AudioAttachmentFiles.recover(context)
        if (files.isNotEmpty()) {
            val id = files.first().name.substring(6, 42)
            tell(Take(id, Phase.Ready, files = files))
        }
    }
    fun discard(context: Context, id: String) {
        if (delivering == id) return
        if (current?.id != id) return
        if (busy) { command(context, id, AudioAttachmentService.DISCARD); return }
        current?.files?.forEach { it.delete() }
        tell(null); context.getSystemService(NotificationManager::class.java).cancel(AudioAttachmentService.READY_NOTE)
    }
    fun cleared(id: String) { if (current?.id == id) tell(null) }
    /** The keyboard and review Activity have exactly one explicit delivery claim for this ready draft. */
    fun claimDelivery(id: String): Take? {
        val take = current?.takeIf { it.id == id && it.phase == Phase.Ready && delivering == null } ?: return null
        delivering = id; return take
    }
    fun endDelivery(context: Context, id: String, sent: Boolean) {
        if (delivering != id) return
        delivering = null
        if (sent && current?.id == id) discard(context, id)
    }
}
