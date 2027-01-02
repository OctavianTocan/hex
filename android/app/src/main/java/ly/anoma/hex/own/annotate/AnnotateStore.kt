package ly.anoma.hex.own

import android.content.Context
import android.os.Build
import android.util.AtomicFile
import java.io.File
import java.io.IOException
import java.text.DateFormat
import java.util.Date
import org.json.JSONArray
import org.json.JSONObject

/** An annotation while it is made: what its package needs besides the stills and the sound. It is written out after each change, so
 * one that was cut off can still be finished. The names in it are the ones android/annotate reads. */
internal class Annotating(val folder: File, private val all: JSONObject) {
    val id = folder.name.removeSuffix(AnnotateStore.KIND)
    val sound = File(folder, "audio.wav")
    /** How much of the sound has been written down, in samples. */
    val heard: Long get() = synchronized(this) { all.optLong("heard") }
    val stillCount:Int get()=synchronized(this){all.optJSONArray("stills")?.length()?:0}
    private fun list(name: String) = all.optJSONArray(name) ?: JSONArray().also { all.put(name, it) }
    private inline fun change(by: () -> Unit) = synchronized(this) { by(); save() }

    fun pen(t: Long) = change { list("pens").put(t) }
    fun stroke(one: JSONObject) = change { list("strokes").put(one) }
    fun still(t: Long,reason:String?=null,eventAt:Long?=null) = change {
        list("stills").put(JSONObject().put("t",t).put("file",still(folder,t).relativeTo(folder).path).apply{
            if(reason!=null)put("reason",reason);if(eventAt!=null)put("eventAt",eventAt)
        })
    }
    /** Keep actual screenshot time, and associate a deliberate event with the
     * same already retained visual state; never pretend a fresh capture. */
    fun promoteStill(t:Long,reason:String,eventAt:Long):Boolean = synchronized(this){
        val stills=list("stills")
        for(i in stills.length()-1 downTo 0){
            val item=stills.getJSONObject(i)
            if(item.optLong("t")==t){
                val events=item.optJSONArray("events")?:JSONArray().also{item.put("events",it)}
                events.put(JSONObject().put("reason",reason).put("at",eventAt));save();return@synchronized true
            }
        }
        false
    }
    /** A wanted image cannot always be retained (no frame, storage, budget).
     * Keep an honest event receipt instead of tagging an unrelated visual. */
    fun missedStill(reason:String,at:Long)=change {
        val gaps=list("visualGaps")
        if(gaps.length()<256)gaps.put(JSONObject().put("reason",reason).put("at",at))
        all.put("visualGapCount",all.optInt("visualGapCount")+1)
    }
    /** Takes back the last stroke, and the stills that show it. */
    fun undo() = change {
        val strokes = list("strokes")
        if (strokes.length() == 0) return@change
        val since = (strokes.remove(strokes.length() - 1) as JSONObject).getLong("t0")
        val stills = list("stills")
        while (stills.length() > 0 && stills.getJSONObject(stills.length() - 1).getLong("t") >= since)
            still(folder, (stills.remove(stills.length() - 1) as JSONObject).getLong("t")).delete()
    }
    /** Actual mic coverage, in the annotation clock's PCM sample coordinates.
     * Missing legacy metadata means legacy continuous audio. New captures
     * explicitly start with no covered samples, never a fake silent track. */
    data class AudioRange(val from:Long,val to:Long,val closed:Boolean)
    fun audioRanges(committed:Long,ending:Boolean):List<AudioRange> = synchronized(this){
        val spans=all.optJSONArray("audioSpans")
        if(spans==null)return@synchronized if(committed>0)listOf(AudioRange(0,committed,ending))else emptyList()
        buildList {
            for(i in 0 until spans.length()){
                val span=spans.getJSONObject(i);val from=span.optLong("from",Long.MAX_VALUE)
                val end=span.optLong("to",-1);val to=minOf(committed,if(end>=0)end else committed)
                if(from>=0&&to>from)add(AudioRange(from,to,ending||end>=0))
            }
        }
    }
    /** Persist the beginning before writing any PCM in this span. A crash
     * during capture leaves an open span, whose end is the repaired file size. */
    fun openAudioSpan(from:Long,model:String)=change {
        list("audioSpans").put(JSONObject().put("from",from));all.put("model",model)
    }
    fun closeAudioSpan(to:Long)=change {
        val spans=list("audioSpans");if(spans.length()>0){val last=spans.getJSONObject(spans.length()-1);if(!last.has("to"))last.put("to",to)}
    }
    fun micChanged(atMs:Long,muted:Boolean)=change {
        val changes=list("microphoneChanges")
        if(changes.length()==0||changes.getJSONObject(changes.length()-1).optBoolean("muted")!=muted)
            changes.put(JSONObject().put("t",atMs).put("muted",muted))
    }
    fun finishAudio(available:Long)=change {
        // Existing cut-off recordings without this metadata remain compatible.
        if(!all.has("audioSpans"))return@change
        val spans=audioRanges(available,true);val context=all.optJSONObject("context")?:JSONObject().also{all.put("context",it)}
        if(spans.isEmpty()){
            all.put("model",JSONObject.NULL);context.put("Microphone","Screen only; no audio captured")
            // A crash between creating the header and the first actual PCM
            // block must not advertise an empty track in the new package.
            if(available==0L&&sound.isFile&&sound.length()<=MeetingRules.HEADER)sound.delete()
        }else{
            val duration=all.optLong("durationMs")
            val last=spans.last().to*1000/MeetingRules.RATE
            val changes=list("microphoneChanges")
            val intervals=buildList {
                for(i in 0 until changes.length()){
                    val entry=changes.getJSONObject(i)
                    if(entry.optBoolean("muted")){
                        val from=entry.optLong("t").coerceIn(0,duration)
                        val to=if(i+1<changes.length())changes.getJSONObject(i+1).optLong("t").coerceIn(from,duration)else duration
                        if(to>from)add("${from}–${to} ms")
                    }
                }
            }
            if(changes.length()>0&&changes.getJSONObject(changes.length()-1).optBoolean("muted")&&last<duration)all.put("audioStoppedAtMs",last)
            if(intervals.isNotEmpty())context.put("Microphone muted intervals",intervals.joinToString(", "))
        }
    }

    /** The sound up to [samples] is written down, with what was [said] there. */
    fun heard(samples: Long, said: MeetingWords.Said?) = change {
        if (!said?.text.isNullOrBlank()) list("pieces").put(JSONObject().put("t0", said!!.from * 1000 / MeetingRules.RATE).put("t1", said.to * 1000 / MeetingRules.RATE).put("text", said.text.trim()))
        all.put("heard", samples)
    }
    /** [missing] is why there are no words, or fewer than were said. */
    fun missing(why: String?) = change { all.put("missing", why ?: JSONObject.NULL) }
    fun lasted(ms: Long) = change { all.put("durationMs", ms) }
    fun videoRequested()=change{all.put("videoRequested",true)}
    fun videoFailed()=change{all.put("videoIncomplete",true)}
    /** Existing verified movie metadata only; no file scan or transcript read for diagnostics. */
    fun videoOutcomeCounts():Map<String,Long> = synchronized(this){
        mapOf("videoRequested" to if(all.optBoolean("videoRequested"))1L else 0L,
            "videoSaved" to if(all.optString("video")=="recording.mp4")1L else 0L,
            "videoMs" to (all.optLong("videoEndMs")-all.optLong("videoOffsetMs")).coerceAtLeast(0),
            "videoHasAudio" to if(all.optBoolean("videoHasAudio"))1L else 0L)
    }
    /** Retain only real completed video segments. A failed join is not a
     * failed annotation; expose the parts with exact time ranges, and let the
     * separate existing WAV and transcription remain available. */
    fun finishVideo(available:Long):Boolean {
        // A crash after the final movie/kept receipt but before the native
        // package is complete can reuse that previously verified exact movie.
        val existing=synchronized(this){if(all.optString("video")=="recording.mp4"&&all.has("videoHasAudio"))
            all.optBoolean("videoHasAudio") to all.optBoolean("videoIncomplete") else null}
        if(existing!=null&&AnnotateVideoFinish.validMovie(File(folder,"recording.mp4"),existing.first))return existing.second
        val parts=AnnotateVideoFinish.parts(folder)
        val wanted=synchronized(this){all.optBoolean("videoRequested")||parts.isNotEmpty()}
        if(!wanted)return false
        val result=runCatching{AnnotateVideoFinish.finish(this,available)}
        val movie=result.getOrNull()
        val incomplete=synchronized(this){all.optBoolean("videoIncomplete")||movie==null||
            (movie.endUs/1000L+500<all.optLong("durationMs"))}
        change {
            all.put("videoIncomplete",incomplete)
            val note=all.optJSONObject("context")?:JSONObject().also{all.put("context",it)}
            if(movie!=null){
                all.put("video",movie.file.name).put("videoOffsetMs",movie.offsetUs/1000L).put("videoEndMs",movie.endUs/1000L).put("videoHasAudio",movie.audio)
                all.remove("videoParts")
                note.put("Screen video",if(incomplete)"Partial video; earlier captured frames preserved" else "Continuous screen video")
            }else{
                all.remove("video");all.remove("videoOffsetMs");all.remove("videoEndMs");all.remove("videoHasAudio")
                all.put("videoParts",JSONArray(parts.map{part->JSONObject().put("file",part.file.relativeTo(folder).path)
                    .put("fromUs",part.from).put("toUs",part.to)}))
                note.put("Screen video",if(parts.isEmpty())"Video could not be recorded; stills remain" else "Video could not be joined; retained playable parts have separate screen-clock timestamps and WAV")
            }
        }
        return incomplete
    }
    /** The same for one that was cut off: until the last thing there is of it, with [sound] milliseconds of sound. */
    fun cutOff(sound: Long,knownElapsed:Long=0) = change {
        fun last(name: String, end: String) = list(name).let { if (it.length() == 0) 0L else it.getJSONObject(it.length() - 1).getLong(end) }
        all.put("durationMs", maxOf(all.optLong("durationMs"),sound,knownElapsed,last("stills","t"),last("strokes","t1")))
    }

    fun save() = AtomicFile(File(folder, AnnotateStore.KEPT)).put(all.toString())

    /** Makes the package. The stills are in its pictures then, so they go. */
    fun finish() {
        AnnotatePack.make(folder,synchronized(this){
            val missing=all.optInt("visualGapCount")
            if(missing>0){val context=all.optJSONObject("context")?:JSONObject().also{all.put("context",it)}
                context.put("Unretained explicit visual moments","$missing requested visual moments could not retain an actual frame; nearest genuine images remain")}
            all.toString()
        })
        File(folder, AnnotateStore.STILLS).deleteRecursively()
        // Joining is atomic and the completed manifest names only the final
        // movie. Remove redundant generated parts *after* completing the draft
        // transition, so a crash cannot strand a recoverable old receipt.
        AtomicFile(File(folder, AnnotateStore.KEPT)).delete()
        if(synchronized(this){all.has("video")}&&File(folder,"recording.mp4").isFile){
            AnnotateVideoFinish.parts(folder).forEach{it.file.delete()}
            File(folder,"video-parts").delete()
        }
    }

    companion object { fun still(folder: File, t: Long) = File(File(folder, AnnotateStore.STILLS), "$t.webp") }
}

/** One that is in the list. Without a [summary] it was cut off and can be finished. */
internal class Annotation(val id: String, val at: Long, val durationMs: Long, val said: String, val summary: String?, val pictures: List<File>, val sheet: File, val capture:AnnotateCaptureReport?=null,val video:Boolean=false,val videoIncomplete:Boolean=false)

/** Annotations on this phone, each a folder as the desktop writes it (docs/hex-annotation.md), so either can read the other's. */
internal class AnnotateStore(private val context: Context) {
    private val root = File(context.filesDir, "annotations")
    private val prefs = context.getSharedPreferences("annotations", Context.MODE_PRIVATE)
    private fun folder(id: String) = File(root, id + KIND)

    /** The person was told what is kept. */
    var told: Boolean
        get() = prefs.getBoolean("told", false)
        set(value) { prefs.edit().putBoolean("told", value).apply() }
    /** Days one stays; 0 is for good. */
    var days: Int
        get() = prefs.getInt("days", 7)
        set(value) { prefs.edit().putInt("days", value).apply() }

    /** [width] and [height] are the screen's, in pixels; [app] is where it was started. */
    fun create(now: Long, width: Int, height: Int, density: Float, model: String?, app: String?): Annotating {
        val folder = folder("$now-" + java.util.UUID.randomUUID().toString().replace("-", ""))
        check(File(folder, STILLS).mkdirs())
        val wide = (width / density).toDouble(); val high = (height / density).toDouble()
        return Annotating(folder, JSONObject().put("createdAtMs", now).put("durationMs", 0).put("model", model?:JSONObject.NULL)
            .put("device", JSONObject().put("name", Build.MODEL).put("capture", "h4x").put("model", Build.MODEL).put("system", "Android " + Build.VERSION.RELEASE)
                .put("width", width).put("height", height).put("screen", JSONArray(listOf(wide, high, density.toDouble()))))
            .put("frame", JSONObject().put("x", 0).put("y", 0).put("width", wide).put("height", high).put("scale", density.toDouble()))
            .put("context", JSONObject().apply { if (app != null) put("Started in", app) })
            .put("pens", JSONArray()).put("strokes", JSONArray()).put("stills", JSONArray()).put("pieces", JSONArray()).put("audioSpans",JSONArray())).also(Annotating::save)
    }
    fun open(id: String): Annotating? = runCatching {
        Annotating(folder(id), JSONObject(AtomicFile(File(folder(id), KEPT)).readFully().decodeToString()))
    }.getOrNull()

    fun read(id: String): Annotation? = runCatching {
        val folder = folder(id)
        val whole = File(folder, "annotation.json")
        val sheet = File(folder, "contact-sheet.webp")
        // Packing can be interrupted after writing annotation.json but before
        // completing the whole export. A retained atomic draft remains
        // recoverable and takes precedence over such partial output.
        val retained=runCatching{JSONObject(AtomicFile(File(folder,KEPT)).readFully().decodeToString())}.getOrNull()
        if(retained!=null){
            val capture=AnnotateCaptureStatus.read(folder)
            return@runCatching Annotation(id,retained.getLong("createdAtMs"),maxOf(retained.getLong("durationMs"),capture?.elapsedMs?:0L),"",null,emptyList(),sheet,capture)
        }
        if(!whole.exists())return@runCatching null
        val made = JSONObject(whole.readText()).getJSONObject("annotation")
        val pictures = made.getJSONArray("keyframes").let { list -> List(list.length()) { File(folder, list.getJSONObject(it).getString("file")) } }
        Annotation(id, made.getLong("createdAtMs"), made.getLong("durationMs"), made.getJSONObject("transcript").getString("text"), File(folder, "summary.md").readText(), pictures, sheet,AnnotateCaptureStatus.read(folder),made.optString("video").isNotBlank(),made.optBoolean("videoIncomplete"))
    }.getOrNull()
    /** Newest first. */
    fun all() = root.listFiles().orEmpty().filter { it.name.endsWith(KIND) }.mapNotNull { read(it.name.removeSuffix(KIND)) }.sortedByDescending { it.at }
    /** A process kill can leave capture and packing incomplete. Recover the
     * local receipt on return; the existing Finish action repairs retained
     * audio/stills without secretly starting the recorder again. */
    fun recoverInterrupted():List<String> {
        val recoveredIds=mutableListOf<String>()
        for(item in root.listFiles().orEmpty().filter{it.isDirectory&&it.name.endsWith(KIND)}){
            val recovered=runCatching{AnnotateCaptureStatus.recover(context,item)}.getOrNull()?:continue
            recoveredIds+=item.name.removeSuffix(KIND)
            KeyboardStats.event(KeyboardStats.consent,"Annotate recording","capture","recovered",
                details=mapOf("durationMs" to recovered.elapsedMs,"audioSamples" to recovered.samples,"stills" to recovered.stills.toLong()))
        }
        return recoveredIds
    }

    fun title(one: Annotation) = one.said.trim().take(80).ifEmpty { date(one) }
    fun date(one: Annotation): String = DateFormat.getDateTimeInstance(DateFormat.MEDIUM, DateFormat.SHORT).format(Date(one.at))

    fun delete(id: String):Boolean {
        AnnotateShare.clear(id)
        AnnotateExport.delete(context,id)
        return folder(id).deleteRecursively()
    }
    fun organized(one:Annotation,wanted:()->Boolean={true})=AnnotateExport.prepare(context,one,folder(one.id),wanted)
    /** The ones that were kept as long as the person chose; one that isn't finished stays. */
    fun sweep(now: Long) { if (days > 0) all().filter { it.summary != null && now - it.at > days * 86_400_000L }.forEach { delete(it.id) } }

    /** Copies for the app that is chosen, gone the next time something is shared. */
    private fun outbox() = File(context.cacheDir, "annotations-out").apply { deleteRecursively(); mkdirs() }
    fun copies(one: Annotation): List<File> = outbox().let { to -> one.pictures.map { from -> File(to, from.name).also { from.copyTo(it) } } }

    companion object { const val KIND = ".hexannotation"; const val KEPT = "kept.json"; const val STILLS = "stills" }
}

/** The desktop's annotation code (android/annotate) through libhexannotate.so: it finds the marks, chooses the pictures, draws on
 * them and writes the package. */
internal object AnnotatePack {
    fun make(folder: File, kept: String) {
        if(!NativeFeatures.has(NativeFeature.Annotation))throw IOException("Annotation component is not installed")
        val why = arrayOfNulls<ByteArray>(1)
        Native.pack(folder.path.encodeToByteArray(), kept.encodeToByteArray(), why) ?: throw IOException(why[0]?.decodeToString())
    }
    private object Native {
        init { System.loadLibrary("hexannotate") }
        external fun pack(folder: ByteArray, kept: ByteArray, why: Array<ByteArray?>): ByteArray?
    }
}
