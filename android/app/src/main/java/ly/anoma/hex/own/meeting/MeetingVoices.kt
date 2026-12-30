package ly.anoma.hex.own

import android.app.ActivityManager
import android.content.Context
import android.util.AtomicFile
import android.util.Base64
import java.io.File
import java.io.RandomAccessFile
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.sqrt
import ly.anoma.hex.speech.ModelStore
import ly.anoma.hex.speech.SpeechModel
import org.json.JSONArray
import org.json.JSONObject

/** Knows the voices of people somebody asked it to remember, so that the next meeting names them by itself. A voice is kept as 256
 * numbers that say how alike two voices are, and no sound: only for a name somebody chose, only after a screen that says to ask that
 * person first, on this phone and in none of its backups, until it is forgotten there. A meeting in which nobody is known leaves
 * nothing behind. */
internal object MeetingVoices {
    /** WeSpeaker by the WeSpeaker community and pyannote, CC BY 4.0, as audio.cpp's authors converted it. */
    val store = ModelStore("wespeaker-resnet34-lm", 26_530_432L, "33d838bfaf023b980e93ad898b51f98c4dc51e59dc1a40b11c23449310a693b3",
        "https://huggingface.co/audio-cpp/audio.cpp-gguf/resolve/0dc9c9307387635eb7731ae879671026c6994824/WeSpeaker-ResNet34-LM-GGUF/wespeaker-resnet34-lm-f32.gguf",
        "gguf", wifiFirst = true)
    val able get() = Voices.able

    class Known(val name: String, val print: FloatArray, /** How many meetings it was made from. */ val times: Int)

    private fun file(context: Context) = AtomicFile(File(context.noBackupFilesDir, "meeting-voices.json"))
    fun known(context: Context): List<Known> = runCatching {
        val said = JSONObject(file(context).readFully().decodeToString()).getJSONArray("voices")
        List(said.length()) { said.getJSONObject(it) }.map { Known(it.getString("name"), unpack(it.getString("print")), it.getInt("times")) }
    }.getOrDefault(emptyList())
    private fun keep(context: Context, all: List<Known>) {
        if (all.isEmpty()) { file(context).delete(); store.delete(context); return }
        val out = file(context).startWrite()
        try {
            out.write(JSONObject().put("voices", JSONArray(all.map { JSONObject().put("name", it.name).put("times", it.times).put("print", pack(it.print)) })).toString().toByteArray())
            file(context).finishWrite(out)
        } catch (why: Exception) { file(context).failWrite(out); throw why }
    }
    @Synchronized fun forget(context: Context, name: String) = keep(context, known(context).filterNot { same(it.name, name) })
    /** The voice of [who] in this meeting, by this name from now on; one that is known already gets better by it. */
    @Synchronized fun remember(context: Context, file: RandomAccessFile, turns: List<MeetingRules.Turn>, who: Int, name: String): Boolean {
        val print = prints(context, file, turns.filter { it.who == who })[who] ?: return false
        val all = known(context)
        val before = all.firstOrNull { same(it.name, name) }
        val now = if (before == null) Known(name.trim(), print, 1)
            else Known(before.name, even(FloatArray(print.size) { before.print[it] * before.times + print[it] }), before.times + 1)
        keep(context, all.filterNot { same(it.name, name) } + now)
        return true
    }
    fun same(one: String, other: String) = one.trim().equals(other.trim(), ignoreCase = true)

    /** The names of those in this meeting whose voices are known. */
    fun names(context: Context, file: RandomAccessFile, turns: List<MeetingRules.Turn>): Map<Int, String> {
        val all = known(context)
        return if (all.isEmpty() || !able) emptyMap() else match(prints(context, file, turns), all)
    }
    /** The surest first, each name once. A voice about as close to two names gets neither. */
    fun match(prints: Map<Int, FloatArray>, all: List<Known>): Map<Int, String> {
        val out = HashMap<Int, String>()
        val near = prints.flatMap { (who, print) ->
            val close = all.map { it.name to alike(print, it.print) }.sortedByDescending { it.second }
            if (close.size > 1 && close[0].second - close[1].second < CLEAR) emptyList() else close.take(1).map { Triple(who, it.first, it.second) }
        }
        for ((who, name, how) in near.sortedByDescending { it.third }) if (how >= ALIKE && name !in out.values) out[who] = name
        return out
    }

    /** One for each person who said enough, from the longest things they said. */
    private fun prints(context: Context, file: RandomAccessFile, turns: List<MeetingRules.Turn>): Map<Int, FloatArray> {
        val model = store.verified(context) ?: return emptyMap()
        val memory = ActivityManager.MemoryInfo().also(context.getSystemService(ActivityManager::class.java)::getMemoryInfo)
        if (memory.lowMemory || memory.availMem < ROOM) return emptyMap()
        val handle = try { Native.open(model.path.encodeToByteArray(), SpeechModel.threads) } catch (_: LinkageError) { 0L }
        if (handle == 0L) return emptyMap()
        try {
            val samples = (file.length() - MeetingRules.HEADER) / 2
            return turns.groupBy { it.who }.mapNotNull { (who, said) ->
                val some = said.sortedByDescending { it.to - it.from }.take(CLIPS).filter { it.to - it.from >= LEAST_MS }
                if (some.sumOf { minOf(it.to - it.from, CLIP_MS) } < ENOUGH_MS) return@mapNotNull null
                val made = some.mapNotNull { turn ->
                    // The middle of it: where turns change, two may speak at once.
                    val spare = (turn.to - turn.from - CLIP_MS).coerceAtLeast(0) / 2
                    val from = ((turn.from + spare) * MeetingRules.RATE / 1000).coerceIn(0, samples)
                    val to = ((turn.to - spare) * MeetingRules.RATE / 1000).coerceIn(from, samples)
                    Native.of(handle, MeetingSound.read(file, from, to))
                }
                if (made.isEmpty()) null else who to even(FloatArray(made[0].size) { i -> made.sumOf { it[i].toDouble() }.toFloat() })
            }.toMap()
        } finally { Native.free(handle) }
    }
    private fun alike(one: FloatArray, other: FloatArray): Float =
        if (one.size != other.size) 0f else { var sum = 0f; for (i in one.indices) sum += one[i] * other[i]; sum }
    /** Made as long as one again. */
    private fun even(print: FloatArray): FloatArray {
        val length = sqrt(print.sumOf { it.toDouble() * it }).toFloat()
        return if (length == 0f) print else FloatArray(print.size) { print[it] / length }
    }
    private fun pack(print: FloatArray): String =
        Base64.encodeToString(ByteBuffer.allocate(print.size * 4).order(ByteOrder.LITTLE_ENDIAN).apply { print.forEach(::putFloat) }.array(), Base64.NO_WRAP)
    private fun unpack(text: String): FloatArray =
        ByteBuffer.wrap(Base64.decode(text, Base64.NO_WRAP)).order(ByteOrder.LITTLE_ENDIAN).asFloatBuffer().let { from -> FloatArray(from.remaining()).also(from::get) }

    /** In 38 recordings of 26 people, half of them made to sound like a room, this knew 13 of 14 again and took 1 in 700 for somebody
     * else (scripts/own/verify/voiceprint.cpp). A missing name is better than a wrong one. */
    private const val ALIKE = .55f
    private const val CLEAR = .1f
    private const val CLIPS = 3
    private const val CLIP_MS = 10_000L
    private const val LEAST_MS = 1_500L
    private const val ENOUGH_MS = 4_000L
    private const val ROOM = 400_000_000L

    private object Native {
        init { System.loadLibrary("hexvoice") }
        external fun open(file: ByteArray, threads: Int): Long
        external fun free(prints: Long)
        external fun of(prints: Long, pcm: ShortArray): FloatArray?
    }
}
