package ly.anoma.hex.own

import android.content.Context
import android.util.AtomicFile
import java.io.File
import java.io.FileOutputStream
import java.io.RandomAccessFile
import java.nio.channels.FileLock
import java.text.DateFormat
import java.util.Date
import org.json.JSONArray
import org.json.JSONObject

/** The states of upstream's meetings, by the same names in the file. */
internal enum class MeetingState { Recording, Transcribing, Complete, Failed }
internal class MeetingGap(val startMs: Long, val durationMs: Long, val why: String)
internal class Meeting(val id: String, val state: MeetingState, val startedAt: Long, val endedAt: Long? = null,
                       val samples: Long = 0, val gaps: List<MeetingGap> = emptyList(), val error: String? = null) {
    val durationMs get() = samples * 1000 / MeetingRules.RATE
    fun with(state: MeetingState = this.state, endedAt: Long? = this.endedAt, samples: Long = this.samples,
             gaps: List<MeetingGap> = this.gaps, error: String? = null) = Meeting(id, state, startedAt, endedAt, samples, gaps, error)
}
/** What the recorder tells the keyboard and the screens while it runs. [began] is on [android.os.SystemClock.elapsedRealtime]. */
internal class LiveMeeting(val id: String, val began: Long, val held: Boolean, val silenced: Boolean, val stopping: Boolean)

/** Meetings on this phone, each in a folder of its own as upstream lays it out: manifest.json, microphone.wav, transcript.ndjson
 * and transcript.md. The recorder's process alone writes a meeting while it runs, which it shows by holding [lock]; the title is
 * the screens' own file, so neither overwrites the other. */
internal class MeetingStore(private val context: Context) {
    fun speaker(who: Int): String = context.getString(ly.anoma.hex.R.string.meeting_speaker, who)
    val root = File(context.filesDir, "meetings")
    private val prefs = context.getSharedPreferences("meetings", Context.MODE_PRIVATE)
    fun folder(id: String) = File(root, id)
    fun audio(id: String) = File(folder(id), "microphone.wav")
    /** The same sound, smaller, once the words are written. */
    fun small(id: String) = File(folder(id), "microphone.m4a")
    /** What there is to listen to, or null. */
    fun sound(id: String) = listOf(small(id), audio(id)).firstOrNull { it.exists() }
    fun markdown(id: String) = File(folder(id), "transcript.md")
    private fun lines(id: String) = File(folder(id), "transcript.ndjson")
    private fun manifest(id: String) = AtomicFile(File(folder(id), "manifest.json"))

    /** The person was told what is saved, and to tell everybody else. */
    var told by Saved("told")
    /** Days a finished meeting stays; 0 is for good. */
    var days: Int
        get() = prefs.getInt("days", 7)
        set(value) { prefs.edit().putInt("days", value).apply() }
    private inner class Saved(val key: String) {
        operator fun getValue(owner: Any?, of: kotlin.reflect.KProperty<*>) = prefs.getBoolean(key, false)
        operator fun setValue(owner: Any?, of: kotlin.reflect.KProperty<*>, value: Boolean) { prefs.edit().putBoolean(key, value).apply() }
    }

    /** Only for the recorder's process. It is let go by [FileLock.release] or the process ending, however it ends. */
    fun lock(): FileLock { root.mkdirs(); return RandomAccessFile(File(root, "lock"), "rw").channel.lock() }
    /** Whether a recorder is there, asked from another process. */
    fun running(): Boolean = synchronized(ASKING) {
        val file = File(root, "lock")
        if (!file.exists()) return false
        runCatching { RandomAccessFile(file, "rw").use { it.channel.tryLock()?.release() == null } }.getOrDefault(false)
    }
    fun live(): LiveMeeting? {
        val said = runCatching { JSONObject(AtomicFile(File(root, LIVE)).readFully().decodeToString()) }.getOrNull() ?: return null
        if (!running()) return null
        return LiveMeeting(said.optString("id"), said.optLong("began"), said.optBoolean("held"), said.optBoolean("silenced"), said.optBoolean("stopping"))
    }
    fun tell(live: LiveMeeting?) {
        if (live == null) { File(root, LIVE).delete(); return }
        write(AtomicFile(File(root, LIVE)), JSONObject().put("id", live.id).put("began", live.began).put("held", live.held)
            .put("silenced", live.silenced).put("stopping", live.stopping).toString())
    }

    fun create(now: Long): Meeting {
        val id = "$now-" + java.util.UUID.randomUUID().toString().take(8)
        check(folder(id).mkdirs())
        return Meeting(id, MeetingState.Recording, now).also(::save)
    }
    fun save(meeting: Meeting) = write(manifest(meeting.id), JSONObject().put("schema_version", 1).put("id", meeting.id)
        .put("status", meeting.state.name.lowercase()).put("created_at_ms", meeting.startedAt)
        .put("ended_at_ms", meeting.endedAt ?: JSONObject.NULL).put("duration_ms", meeting.durationMs)
        .put("error", meeting.error ?: JSONObject.NULL)
        .put("microphone", JSONObject().put("file", if (small(meeting.id).exists()) "microphone.m4a" else "microphone.wav").put("sample_rate", MeetingRules.RATE).put("samples", meeting.samples)
            .put("gaps", JSONArray(meeting.gaps.map { JSONObject().put("start_ms", it.startMs).put("duration_ms", it.durationMs).put("why", it.why) }))).toString(1))
    private fun write(file: AtomicFile, text: String) {
        val out = file.startWrite()
        try { out.write(text.toByteArray()); file.finishWrite(out) } catch (why: Exception) { file.failWrite(out); throw why }
    }
    fun read(id: String): Meeting? = runCatching {
        val said = JSONObject(manifest(id).readFully().decodeToString())
        val track = said.getJSONObject("microphone")
        val gaps = track.optJSONArray("gaps") ?: JSONArray()
        Meeting(id, MeetingState.entries.first { it.name.lowercase() == said.getString("status") }, said.getLong("created_at_ms"),
            if (said.isNull("ended_at_ms")) null else said.getLong("ended_at_ms"), track.optLong("samples"),
            List(gaps.length()) { i -> gaps.getJSONObject(i).let { MeetingGap(it.optLong("start_ms"), it.optLong("duration_ms"), it.optString("why")) } },
            if (said.isNull("error")) null else said.getString("error"))
    }.getOrNull()
    /** Newest first. */
    fun all() = root.listFiles().orEmpty().filter { it.isDirectory }.mapNotNull { read(it.name) }.sortedByDescending { it.startedAt }

    fun title(meeting: Meeting) = runCatching { File(folder(meeting.id), TITLE).readText().trim() }.getOrNull()?.takeIf { it.isNotEmpty() }
        ?: notes(meeting.id)?.title?.takeIf { it.isNotEmpty() }
        ?: DateFormat.getDateTimeInstance(DateFormat.MEDIUM, DateFormat.SHORT).format(Date(meeting.startedAt))
    fun rename(id: String, title: String) = File(folder(id), TITLE).writeText(title.trim().take(120))

    /** The screens' own file, as the title is. */
    fun notes(id: String) = runCatching {
        JSONObject(AtomicFile(File(folder(id), NOTES)).readFully().decodeToString()).let { MeetingNotes(it.getString("title"), it.getString("summary"), it.optBoolean("partly")) }
    }.getOrNull()
    fun note(id: String, notes: MeetingNotes) = write(AtomicFile(File(folder(id), NOTES)),
        JSONObject().put("title", notes.title).put("summary", notes.summary).put("partly", notes.partly).toString())

    /** Who said what, once somebody asked for it: the screens' own file too. The transcript stays as it was written. */
    fun turns(id: String): List<MeetingRules.Turn> = runCatching {
        val said = JSONObject(AtomicFile(File(folder(id), SPEAKERS)).readFully().decodeToString()).getJSONArray("turns")
        List(said.length()) { said.getJSONObject(it) }.map { MeetingRules.Turn(it.getLong("start_ms"), it.getLong("end_ms"), it.getInt("speaker"), it.getString("text")) }
    }.getOrDefault(emptyList())
    fun people(id: String): Map<Int, String> = runCatching {
        val names = JSONObject(AtomicFile(File(folder(id), SPEAKERS)).readFully().decodeToString()).getJSONObject("names")
        names.keys().asSequence().associate { it.toInt() to names.getString(it) }
    }.getOrDefault(emptyMap())
    fun speakers(id: String, turns: List<MeetingRules.Turn>, names: Map<Int, String>) = write(AtomicFile(File(folder(id), SPEAKERS)), JSONObject()
        .put("names", JSONObject().apply { names.filterValues { it.isNotBlank() }.forEach { (who, name) -> put(who.toString(), name.trim().take(60)) } })
        .put("turns", JSONArray(turns.map { JSONObject().put("start_ms", it.from).put("end_ms", it.to).put("speaker", it.who).put("text", it.text.orEmpty()) })).toString())

    fun transcript(id: String): List<MeetingRules.Line> {
        val file = lines(id)
        if (!file.exists()) return emptyList()
        return MeetingRules.whole(file.readLines().map { line ->
            runCatching { JSONObject(line).let { MeetingRules.Line(it.getLong("from"), it.getLong("to"), it.getString("text")) } }.getOrNull()
        })
    }
    /** What a crash broke off is taken away, so that the next line follows on. */
    fun mend(id: String): List<MeetingRules.Line> = transcript(id).also { kept ->
        if (lines(id).exists()) write(AtomicFile(lines(id)), kept.joinToString("") { json(it) + "\n" })
    }
    fun append(id: String, line: MeetingRules.Line) = FileOutputStream(lines(id), true).use {
        it.write((json(line) + "\n").toByteArray()); it.fd.sync()
    }
    private fun json(line: MeetingRules.Line) = JSONObject().put("from", line.from).put("to", line.to)
        .put("start_ms", line.from * 1000 / MeetingRules.RATE).put("end_ms", line.to * 1000 / MeetingRules.RATE).put("text", line.text).toString()

    fun document(meeting: Meeting): String = buildString {
        append("# ").append(title(meeting)).append("\n\n- **Date:** ")
        append(DateFormat.getDateTimeInstance(DateFormat.LONG, DateFormat.SHORT).format(Date(meeting.startedAt)))
        append("\n- **Duration:** ").append(MeetingRules.clock(meeting.durationMs))
        notes(meeting.id)?.let { append("\n\n## Summary\n\n").append(it.summary) }
        append("\n\n## Transcript\n")
        val turns = turns(meeting.id)
        if (turns.isNotEmpty()) {
            val names = people(meeting.id)
            for (turn in turns) append("\n**").append(names[turn.who] ?: speaker(turn.who)).append(" · ").append(MeetingRules.clock(turn.from)).append("**\n")
                .append(turn.text.orEmpty().trim()).append('\n')
            return@buildString
        }
        for (line in transcript(meeting.id)) if (line.text.isNotBlank())
            append("\n**").append(MeetingRules.clock(line.from * 1000 / MeetingRules.RATE)).append("**\n").append(line.text.trim()).append('\n')
    }
    fun publish(meeting: Meeting) = write(AtomicFile(markdown(meeting.id)), document(meeting))

    fun delete(id: String) = folder(id).deleteRecursively()
    /** Audio goes only once its words are safe. */
    fun deleteAudio(id: String) { if (read(id)?.state == MeetingState.Complete) { small(id).delete(); audio(id).delete() } }
    /** Finished meetings that were kept as long as the person chose. An unfinished one is never swept away. */
    fun sweep(now: Long) {
        val kept = days
        // A crash can come between the small file being whole and the large one going.
        for (one in all()) if (one.state == MeetingState.Complete && small(one.id).exists()) audio(one.id).delete()
        if (kept <= 0) return
        for (one in all()) if (one.state == MeetingState.Complete && now - (one.endedAt ?: one.startedAt) > kept * 86_400_000L) delete(one.id)
    }
    companion object { const val LIVE = "live.json"; private const val TITLE = "title.txt"; private const val NOTES = "notes.json"; private const val SPEAKERS = "speakers.json"; private val ASKING = Any() }
}
