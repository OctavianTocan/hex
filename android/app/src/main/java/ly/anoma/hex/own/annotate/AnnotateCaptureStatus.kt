package ly.anoma.hex.own

import android.app.ApplicationExitInfo
import android.app.ActivityManager
import android.content.Context
import android.os.Build
import android.os.Process
import android.util.AtomicFile
import java.io.File
import java.util.UUID
import ly.anoma.hex.R
import org.json.JSONObject

/** A local, text-free receipt separate from transcription and captured media.
 * Survives an interrupted process and exists even after the export is packed.
 * It cannot resume or grant screen/microphone permission. */
internal enum class AnnotateEnd(val wire:String,val label:Int) {
    User("user",R.string.annotate_stop_user),
    Discard("discard",R.string.annotate_stop_discard),
    Projection("projection",R.string.annotate_stop_projection),
    Notification("notification",R.string.annotate_stop_notification),
    Overlay("overlay",R.string.annotate_stop_overlay),
    Indicator("indicator",R.string.annotate_stop_indicator),
    Storage("storage",R.string.annotate_stop_storage),
    Scope("scope",R.string.annotate_stop_scope),
    Screen("screen",R.string.annotate_stop_screen),
    Service("service",R.string.annotate_stop_service),
    Timeout("finalization-timeout",R.string.annotate_stop_timeout),
    PlatformTimeout("platform-capture-timeout",R.string.annotate_stop_platform_timeout),
    Packaging("packaging-failed",R.string.annotate_finish_failed),
    Crash("process-crash",R.string.annotate_stop_crash),
    Memory("process-memory",R.string.annotate_stop_memory),
    Anr("process-anr",R.string.annotate_stop_anr),
    Process("process-ended",R.string.annotate_stop_process);
    val unexpected get()=this!=User&&this!=Discard
    companion object { fun from(wire:String)=entries.firstOrNull{it.wire==wire} }
}

internal data class AnnotateCaptureReport(
    val owner:String, val pid:Int, val phase:String, val reason:AnnotateEnd?, val heartbeatAt:Long,
    val elapsedMs:Long, val samples:Long, val stills:Int, val micUnavailable:Boolean, val finalizationIssue:AnnotateEnd?
) {
    val interrupted get()=reason?.unexpected==true
    val unfinished get()=phase in setOf("recording","paused","finalizing")
}

internal object AnnotateCaptureStatus {
    private const val FILE="capture-status.json"
    // A previous process may have been killed with no usable onDestroy().
    private val process=UUID.randomUUID().toString()
    fun read(folder:File):AnnotateCaptureReport?=runCatching {
        val row=JSONObject(AtomicFile(File(folder,FILE)).readFully().decodeToString())
        AnnotateCaptureReport(row.getString("owner"),row.optInt("pid"),row.getString("phase"),AnnotateEnd.from(row.optString("reason")),
            row.getLong("heartbeatAt"),row.getLong("elapsedMs"),row.getLong("samples"),row.getInt("stills"),row.optBoolean("micUnavailable"),AnnotateEnd.from(row.optString("finalizationIssue")))
    }.getOrNull()
    @Synchronized fun save(folder:File,phase:String,elapsedMs:Long,samples:Long,stills:Int,reason:AnnotateEnd?=null,
             micUnavailable:Boolean=false,finalizationIssue:AnnotateEnd?=null):AnnotateCaptureReport {
        val earlier=read(folder)
        val report=AnnotateCaptureReport(process,Process.myPid(),phase,reason?:earlier?.reason,System.currentTimeMillis(),
            maxOf(elapsedMs,earlier?.elapsedMs?:0L),maxOf(samples,earlier?.samples?:0L),maxOf(stills,earlier?.stills?:0),
            micUnavailable||earlier?.micUnavailable==true,finalizationIssue?:earlier?.finalizationIssue)
        write(folder,report)
        return report
    }
    private fun write(folder:File,r:AnnotateCaptureReport){
        AtomicFile(File(folder,FILE)).put(JSONObject().put("v",1).put("owner",r.owner).put("pid",r.pid).put("phase",r.phase)
            .put("reason",r.reason?.wire?:JSONObject.NULL).put("heartbeatAt",r.heartbeatAt).put("elapsedMs",r.elapsedMs)
            .put("samples",r.samples).put("stills",r.stills).put("micUnavailable",r.micUnavailable).put("finalizationIssue",r.finalizationIssue?.wire?:JSONObject.NULL).toString())
    }
    /** Only an actually stale process-owned receipt is recovered, never the
     * session currently starting in this process. No audio/projection opens. */
    @Synchronized fun recover(context:Context,folder:File):AnnotateCaptureReport? {
        val r=read(folder)?:return null
        if(!r.unfinished||r.owner==process)return null
        val exit=if(Build.VERSION.SDK_INT>=30&&r.pid>0)runCatching{
            context.getSystemService(ActivityManager::class.java).getHistoricalProcessExitReasons(context.packageName,r.pid,8)
                .firstOrNull{it.pid==r.pid&&it.processName==context.packageName&&it.timestamp-r.heartbeatAt in 0L..120_000L}
        }.getOrNull()else null
        val cause=if(Build.VERSION.SDK_INT>=30)when(exit?.reason){
            ApplicationExitInfo.REASON_CRASH,ApplicationExitInfo.REASON_CRASH_NATIVE->AnnotateEnd.Crash
            ApplicationExitInfo.REASON_LOW_MEMORY->AnnotateEnd.Memory
            ApplicationExitInfo.REASON_ANR->AnnotateEnd.Anr
            else->AnnotateEnd.Process
        }else AnnotateEnd.Process
        val report=r.copy(owner=process,pid=Process.myPid(),phase="interrupted",reason=r.reason?.takeIf{it.unexpected}?:cause)
        write(folder,report)
        return report
    }
}
