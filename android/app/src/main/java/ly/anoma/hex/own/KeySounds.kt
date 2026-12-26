package ly.anoma.hex.own

import android.content.Context
import android.media.AudioAttributes
import android.media.AudioManager
import android.media.SoundPool
import android.os.Handler
import android.os.Looper

/** The families of key sounds: four of Hex's own (assets/keys, made by scripts/own/sounds), or the phone's clicks. */
internal enum class Sounds(val files: String?) { Soft("soft"), Click("click"), Bubble("bubble"), Press("press"), Phone(null),
    Chip("chip"), Laser("laser"), Switch("switch"), Forge("forge"), Mana("mana"), BubbleJet("bubblejet"), Glitch("glitch"), Radar("radar"), Astro("astro"), Rune("rune") }

/** What was pressed, as each sounds a little different. */
internal enum class Pressed(val file: String, val takes: Int = 1) {
    Letter("letter", 3), Space("space"), Delete("delete"), Enter("enter"),
    /** A suggestion. */
    Word("word"),
    /** Shift, ?123 and everything in the top bar and the pages. */
    Button("button");

    val systemEffect get() = when (this) {
        Space -> AudioManager.FX_KEYPRESS_SPACEBAR
        Enter -> AudioManager.FX_KEYPRESS_RETURN
        Delete -> AudioManager.FX_KEYPRESS_DELETE
        else -> AudioManager.FX_KEYPRESS_STANDARD
    }

    companion object {
        /** By the phone's click for the key. */
        fun of(click: Int) = when (click) {
            AudioManager.FX_KEYPRESS_SPACEBAR -> Space
            AudioManager.FX_KEYPRESS_DELETE -> Delete
            AudioManager.FX_KEYPRESS_RETURN -> Enter
            else -> Letter
        }
    }
}

/** Plays Hex's own key sounds. A few short files, there only while the keyboard is up. Used on the main thread only. */
internal object KeySounds {
    /** How long they stay after the keyboard went away. */
    private const val STAY_MS = 20_000L
    fun pref(context: Context) = context.getSharedPreferences("own.keyAudio", Context.MODE_PRIVATE)
    private var pool: SoundPool? = null
    private var family: Sounds? = null
    private val ids = HashMap<Pressed, List<Int>>()
    private val ready = HashSet<Int>()
    private val main = Handler(Looper.getMainLooper())
    private val drop = Runnable { release() }
    private var last = 0
    /** One asked for before it was read, and how loud: the settings play each family as it is chosen. */
    private var waiting: Triple<Int, Float, Float>? = null

    private var up = false

    /** The keyboard comes up; [heard] tells whether anything would be heard now. */
    fun prepare(context: Context, heard: Boolean) { up = true; main.removeCallbacks(drop); if (heard) load(context, KeyLook(context).sounds) }

    private fun load(context: Context, chosen: Sounds) {
        if (family == chosen && (pool != null || chosen.files == null)) return
        release()
        family = chosen
        val files = chosen.files.orEmpty()
        val new = SoundPool.Builder().setMaxStreams(4).setAudioAttributes(AudioAttributes.Builder()
            .setUsage(AudioAttributes.USAGE_ASSISTANCE_SONIFICATION).setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION).build()).build()
        new.setOnLoadCompleteListener { from, id, status ->
            if (from !== pool || status != 0) return@setOnLoadCompleteListener
            ready.add(id)
            waiting?.takeIf { it.first == id }?.let { waiting = null; from.play(id, it.second, it.second, 1, 0, it.third) }
        }
        pool = new
        val assets = context.applicationContext.assets
        for (kind in Pressed.entries) {
            val custom = Tonette.assigned(context, kind.file)
            if (custom != null) {
                ids[kind] = listOfNotNull(runCatching { custom.load(context, new) }.getOrNull()?.takeIf { it > 0 })
                continue
            }
            if (files.isEmpty()) continue
            ids[kind] = (1..kind.takes).mapNotNull { take ->
                runCatching { assets.openFd("keys/$files-${kind.file}$take.wav").use { new.load(it, 1) } }.getOrNull()?.takeIf { it != 0 }
            }
        }
    }

    /** Plays [kind] at [level] from 0 to 1. No two letters in a row are the same take, and none is quite the same height. */
    fun play(context: Context, chosen: Sounds, kind: Pressed, level: Float, late: Boolean = false) {
        if (chosen != family) load(context, chosen)
        if (!up) { main.removeCallbacks(drop); main.postDelayed(drop, STAY_MS) }
        val takes = ids[kind].orEmpty()
        if (takes.isEmpty() || level <= 0f) return
        last = (last + 1 + (0 until maxOf(1, takes.size - 1)).random()) % takes.size
        val id = takes[last]
        val pref = pref(context)
        val loud = (level * pref.getInt(kind.file, 100) / 100f).coerceIn(0f, 1f)
        val rate = ((pref.getInt("pitch", 100) + (Math.random().toFloat() * 2 - 1) *
            pref.getInt("variation", 3)) / 100f).coerceIn(.5f, 2f)
        if (id in ready) pool?.play(id, loud, loud, 1, 0, rate)
        else if (late) waiting = Triple(id, loud, rate)
    }

    /** The keyboard went away. */
    fun leave() { up = false; main.removeCallbacks(drop); main.postDelayed(drop, STAY_MS) }

    fun resetBank() = release()

    private fun release() { pool?.release(); pool = null; family = null; ids.clear(); ready.clear(); waiting = null; last = 0 }
}
