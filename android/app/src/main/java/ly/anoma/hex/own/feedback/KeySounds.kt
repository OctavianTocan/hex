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
    // Auditioning a temporary sample must not evict the IME's playing bank.
    private val keyboard = KeyBank()
    private val picker = KeyBank()
    fun pref(context: Context) = context.getSharedPreferences("own.keyAudio", Context.MODE_PRIVATE)
    fun prepare(context: Context, heard: Boolean) = keyboard.prepare(context,heard)
    fun play(context: Context, chosen: Sounds, kind: Pressed, level: Float, late: Boolean = false,
             sample: Tonette.Effect? = null) =
        (if (late) picker else keyboard).play(context,chosen,kind,level,late,sample)
    fun cancelPreview() = picker.cancelPreview()
    fun releasePreview() = picker.resetBank()
    fun leave() = keyboard.leave()
    fun resetBank() { picker.resetBank(); keyboard.invalidateAssignments() }
}

private class KeyBank {
    /** How long they stay after the keyboard went away. */
    private val STAY_MS = 20_000L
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
    private var audition: Tonette.Effect? = null
    private var previewStream = 0
    fun cancelPreview() {
        waiting = null
        if (previewStream != 0) pool?.stop(previewStream)
        previewStream = 0
    }

    /** The keyboard comes up; [heard] tells whether anything would be heard now. */
    fun prepare(context: Context, heard: Boolean) { up = true; main.removeCallbacks(drop); if (heard) load(context, KeyLook(context).sounds) }

    private fun load(context: Context, chosen: Sounds, sample: Tonette.Effect? = null) {
        if (sample == audition && family == chosen && (pool != null || chosen.files == null)) return
        release()
        audition = sample
        family = chosen
        val files = chosen.files.orEmpty()
        val new = SoundPool.Builder().setMaxStreams(4).setAudioAttributes(AudioAttributes.Builder()
            .setUsage(AudioAttributes.USAGE_ASSISTANCE_SONIFICATION).setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION).build()).build()
        new.setOnLoadCompleteListener { from, id, status ->
            if (from !== pool || status != 0) return@setOnLoadCompleteListener
            ready.add(id)
            waiting?.takeIf { it.first == id }?.let { waiting = null; previewStream = from.play(id, it.second, it.second, 1, 0, it.third) }
        }
        pool = new
        val assets = context.applicationContext.assets
        // A temporary audition shares the same mix and pitch path without
        // replacing any saved event. Load the sample once for the whole bank.
        if (sample != null) {
            val one = listOfNotNull(runCatching { sample.load(context,new) }.getOrNull()?.takeIf { it > 0 })
            Pressed.entries.forEach { ids[it] = one }
            return
        }
        for (kind in Pressed.entries) {
            val custom = Tonette.assigned(context, kind.file)
            if (custom != null) {
                val retained = runCatching { custom.load(context, new) }.getOrNull()?.takeIf { it > 0 }
                if (retained != null) { ids[kind] = listOf(retained); continue }
                // Keep the saved assignment; if the asset is genuinely missing,
                // use the actual base family rather than silently losing feedback.
            }
            if (files.isEmpty()) continue
            ids[kind] = (1..kind.takes).mapNotNull { take ->
                runCatching { assets.openFd("keys/$files-${kind.file}$take.wav").use { new.load(it, 1) } }.getOrNull()?.takeIf { it != 0 }
            }
        }
    }

    /** Plays [kind] at [level] from 0 to 1. No two letters in a row are the same take, and none is quite the same height. */
    fun play(context: Context, chosen: Sounds, kind: Pressed, level: Float, late: Boolean = false, sample: Tonette.Effect? = null): Boolean {
        if (chosen != family || sample != audition) load(context, chosen, sample)
        if (!up) { main.removeCallbacks(drop); main.postDelayed(drop, STAY_MS) }
        val takes = ids[kind].orEmpty()
        if (takes.isEmpty()) return false
        if (level <= 0f) return true
        last = (last + 1 + (0 until maxOf(1, takes.size - 1)).random()) % takes.size
        val id = takes[last]
        val pref = KeySounds.pref(context)
        val loud = (level * pref.getInt(kind.file, 100) / 100f).coerceIn(0f, 1f)
        val rate = ((pref.getInt("pitch", 100) + (Math.random().toFloat() * 2 - 1) *
            pref.getInt("variation", 3)) / 100f).coerceIn(.5f, 2f)
        if (id in ready) {
            val stream = pool?.play(id, loud, loud, 1, 0, rate) ?: 0
            if (late) previewStream = stream
        }
        else if (late) waiting = Triple(id, loud, rate)
        return true
    }

    /** The keyboard went away. */
    fun leave() { up = false; main.removeCallbacks(drop); main.postDelayed(drop, STAY_MS) }

    fun invalidateAssignments() { family = null }
    fun resetBank() = release()

    private fun release() { cancelPreview(); audition = null; pool?.release(); pool = null; family = null; ids.clear(); ready.clear(); waiting = null; last = 0 }
}
