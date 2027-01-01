package ly.anoma.hex.speech

import android.content.Context
import android.media.AudioAttributes
import android.media.SoundPool
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import ly.anoma.hex.own.Loudness

/** Labs › Dictation sounds' sets: desktop Hex's, in its picker order. Each folder is desktop's own
 * `resources/audio/sounds/<folder>`, packed as assets at build time. Classic and Thock have no done sound. */
internal enum class SoundSet(val folder: String, val hasDone: Boolean) {
    Classic("classic", false), Signature("signature", true), Click("click", true), Soft("soft", true),
    Wood("wood", true), Analog("analog", true), Thock("thock", false),
    Chip("chip", true), Laser("laser", true), Switch("switch", true), Forge("forge", true), Mana("mana", true), BubbleJet("bubblejet", true), Glitch("glitch", true), Radar("radar", true), Astro("astro", true), Rune("rune", true);

    companion object {
        /** Desktop Hex's default, Classic, for nothing saved or a name this build doesn't know. */
        fun matching(name: String?) = entries.firstOrNull { it.name == name } ?: Classic
    }
}

/** A moment of dictation that has its own sound. */
internal enum class SoundCue(val file: String) { Start("start"), Stop("stop"), Done("done"), Cancel("cancel"), Error("error") }

/** The asset [cue] plays in [set], or null when the set has none. Classic has no error of its own: like desktop Hex
 * off macOS, it borrows Kalimba's. */
internal fun soundAsset(set: SoundSet, cue: SoundCue): String? = when {
    cue == SoundCue.Done && !set.hasDone -> null
    cue == SoundCue.Error && set == SoundSet.Classic -> "sounds/${SoundSet.Signature.folder}/error.wav"
    else -> "sounds/${set.folder}/${cue.file}.wav"
}

/** The least time between the stop sound and the text going in for the done sound to play, as on desktop: a dictation
 * whose text goes in at once is already over when stop sounds. */
internal const val DONE_AFTER_STOP_MS = 2_000L

/** The recording is zeroed for the start sound's length and this much more, so the start sound is never transcribed. */
internal const val START_GUARD_EXTRA_MS = 120L

/** How long a WAV file's audio lasts in ms, from its `fmt ` byte rate and its `data` chunk's size; null when the bytes
 * aren't a RIFF WAVE file with both. */
internal fun wavDurationMs(bytes: ByteArray): Long? {
    fun u32(at: Int): Long = (0..3).fold(0L) { sum, i -> sum or ((bytes[at + i].toLong() and 0xff) shl (8 * i)) }
    fun tag(at: Int) = String(bytes, at, 4, Charsets.US_ASCII)
    if (bytes.size < 12 || tag(0) != "RIFF" || tag(8) != "WAVE") return null
    var byteRate = 0L
    var at = 12
    while (at + 8 <= bytes.size) {
        val size = u32(at + 4)
        when (tag(at)) {
            "fmt " -> if (at + 20 <= bytes.size) byteRate = u32(at + 16)
            "data" -> return if (byteRate > 0) size * 1000 / byteRate else null
        }
        // Chunks are padded to an even length.
        val next = at + 8 + size + (size and 1)
        if (next > Int.MAX_VALUE) return null
        at = next.toInt()
    }
    return null
}

/** How long a sound asked for while its set still loads may wait before it is dropped. */
internal const val SOUND_WAIT_MS = 300L

/** The samples at the head of a recording that started at [recordingStartedMs] (uptime) to zero under the start sound:
 * all of them while the sound is [pending] (asked for, neither played nor dropped yet), then everything up to [endsAtMs]
 * (when it played, plus its length and [START_GUARD_EXTRA_MS]; 0: it never played, nothing to zero). */
internal fun startMuteSamples(pending: Boolean, endsAtMs: Long, recordingStartedMs: Long, rate: Int = 16_000): Int = when {
    pending -> Int.MAX_VALUE
    endsAtMs <= recordingStartedMs -> 0
    else -> ((endsAtMs - recordingStartedMs) * rate / 1000).coerceAtMost(Int.MAX_VALUE.toLong()).toInt()
}

/** Labs › Dictation sounds: plays the chosen set's sounds through one [SoundPool] as sonification, so silent and
 * vibrate mute them, as they do the phone's other interface sounds. Shared by the keyboard, Home and the Quick Settings
 * sheet (one process); used on the main thread only. Off, nothing is loaded and nothing plays. */
internal object DictationSounds {
    private val session = CuePlayer()
    private val picker = CuePlayer()
    // Main-thread ownership of pending network previews. A newer preview,
    // settings dismissal or actual recording makes an arriving sample stale.
    private var previewEpoch=0L
    fun prepare(context: Context): Long? { endPreview(); return session.prepare(context) }
    fun play(cue: SoundCue, wanted: () -> Boolean = { true }, played: ((Long?) -> Unit)? = null) =
        session.play(cue,wanted,played)
    fun audition(context: Context, set: SoundSet, cue: SoundCue? = null,
                 sample: ly.anoma.hex.own.Tonette.Effect? = null){previewEpoch++;picker.audition(context,set,cue,sample)}
    fun beginPreviewRequest():Long {endPreview();return previewEpoch}
    /** One exact disposable start sound, owned by the settings picker only. */
    fun auditionPreview(context:Context,sample:ly.anoma.hex.own.LeanCues.Preview,ticket:Long){
        if(ticket==previewEpoch)picker.auditionPreview(context,sample)else sample.close()
    }
    fun endPreview(){previewEpoch++;picker.release()}
    fun invalidateAssignments() {
        // A settings change applies at the next recording, never between the
        // start and stop cues of a recording that already owns the session.
        endPreview()
        session.reloadOnPrepare = true
    }
    fun release() { session.release(); endPreview() }
}

// Settings must never replace a live ticket's sound bank or its start-mute guard.
private class CuePlayer {
    var reloadOnPrepare = false
    private var pool: SoundPool? = null
    private var set: SoundSet? = null
    private var loadedFamily: String?=null
    private val ids = HashMap<SoundCue, Int>()
    private val loaded = HashSet<Int>()
    /** Sounds asked for before they loaded, by sample id: told when one plays (its uptime) or is dropped (null), and
     * dropped when no longer [wanted] by the time it loads. */
    private class Waiting(val played: ((Long?) -> Unit)?, val wanted: () -> Boolean)
    private val waiting = HashMap<Int, Waiting>()
    private var startGuardMs = 0L
    private var trimStart = false
    private val main = Handler(Looper.getMainLooper())

    /** Before a dictation: loads the chosen set when the lab is on and returns how long to zero the recording's start
     * for (the start sound and [START_GUARD_EXTRA_MS]); null with the lab off, which also frees the sounds. */
    fun prepare(context: Context): Long? {
        endPreview()
        if (reloadOnPrepare) { release(); reloadOnPrepare = false }
        val prefs = SpeechPreferences(context)
        if (!prefs.dictationSounds) { release(); return null }
        load(context, prefs.soundSet)
        return startGuardMs + START_GUARD_EXTRA_MS
    }

    /** Plays [cue] of the loaded set, or once it has loaded if that takes under [SOUND_WAIT_MS]; a set without that
     * sound plays nothing. [played] hears when it played (uptime ms), or null when it didn't. A sound that has to wait
     * plays only if it is still [wanted] once loaded (a start sound whose dictation already stopped is dropped). */
    fun play(cue: SoundCue, wanted: () -> Boolean = { true }, played: ((Long?) -> Unit)? = null) {
        val pool = pool
        val id = ids[cue]
        when {
            pool == null || id == null || volume(cue) <= 0f -> played?.invoke(null)
            id in loaded -> { val time = sound(pool, id, cue); played?.invoke(time) }
            else -> {
                waiting.remove(id)?.played?.invoke(null)
                val wait = Waiting(played, wanted)
                waiting[id] = wait
                main.postAtTime({ if (waiting[id] === wait) { waiting.remove(id); played?.invoke(null) } }, this,
                    SystemClock.uptimeMillis() + if (previewing) 1200L else SOUND_WAIT_MS)
            }
        }
    }

    /** The sound picker: a short dictation in [set], start, stop and done, at desktop Hex's moments. */
    private val preview = Any()
    private var generation = 0
    private var auditionSample: ly.anoma.hex.own.Tonette.Effect? = null
    private var remotePreview:ly.anoma.hex.own.LeanCues.Preview?=null
    private var previewing = false
    private val streams = mutableListOf<Int>()
    fun endPreview() {
        generation++
        main.removeCallbacksAndMessages(preview)
        streams.forEach { pool?.stop(it) }
        streams.clear()
        previewing = false
    }
    fun audition(context: Context, set: SoundSet, cue: SoundCue? = null,
                 sample: ly.anoma.hex.own.Tonette.Effect? = null) {
        endPreview()
        val problem = when {
            !SpeechPreferences(context).dictationSounds -> {
                android.widget.Toast.makeText(context,context.getString(ly.anoma.hex.R.string.need_option,
                    context.getString(ly.anoma.hex.R.string.dictation_sounds)),android.widget.Toast.LENGTH_SHORT).show()
                return
            }
            cue != null && context.getSharedPreferences("own.cues",0).getInt(cue.file,100) == 0 -> ly.anoma.hex.R.string.need_mix
            else -> 0
        }
        if (!Loudness.previewAllowed(context,problem)) return
        if(sample==null&&!ly.anoma.hex.own.LeanCues.available(context,set)){
            android.widget.Toast.makeText(context,ly.anoma.hex.R.string.lean_cue_missing,android.widget.Toast.LENGTH_SHORT).show()
            return
        }
        load(context,set,sample)
        val token = generation
        previewing = true
        fun emit(which: SoundCue) {
            if (token == generation) play(which, wanted = { generation == token })
        }
        emit(cue ?: SoundCue.Start)
        if (cue == null) {
            main.postAtTime({ emit(SoundCue.Stop) }, preview, SystemClock.uptimeMillis() + 1400)
            main.postAtTime({ emit(SoundCue.Done) }, preview, SystemClock.uptimeMillis() + 2100)
        }
        main.postAtTime({ if (token == generation) release() },preview,SystemClock.uptimeMillis()+6000)
    }

    fun auditionPreview(context:Context,sample:ly.anoma.hex.own.LeanCues.Preview){
        release()
        if(!SpeechPreferences(context).dictationSounds){
            sample.close()
            android.widget.Toast.makeText(context,context.getString(ly.anoma.hex.R.string.need_option,
                context.getString(ly.anoma.hex.R.string.dictation_sounds)),android.widget.Toast.LENGTH_SHORT).show()
            return
        }
        val problem=if(context.getSharedPreferences("own.cues",0).getInt(SoundCue.Start.file,100)==0)ly.anoma.hex.R.string.need_mix else 0
        if(!Loudness.previewAllowed(context,problem)){sample.close();return}
        app=context.applicationContext;remotePreview=sample
        try{
            val attributes=AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_ASSISTANCE_SONIFICATION)
                .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION).build()
            val next=SoundPool.Builder().setMaxStreams(1).setAudioAttributes(attributes).build()
            pool=next;previewing=true;val token=generation
            next.setOnLoadCompleteListener{loading,id,status->
                if(loading===pool&&token==generation&&ids[SoundCue.Start]==id){
                    if(status==0)sound(loading,id,SoundCue.Start) else release()
                }
            }
            val id=next.load(sample.file.path,1)
            if(id<=0){release();return}
            ids[SoundCue.Start]=id
            main.postAtTime({if(token==generation)release()},preview,SystemClock.uptimeMillis()+6000)
        }catch(_:Exception){release()}
    }

    fun release() {
        endPreview()
        main.removeCallbacksAndMessages(this)
        pool?.release()
        remotePreview?.close();remotePreview=null
        pool = null; set = null; loadedFamily=null
        ids.clear(); loaded.clear()
        // Nothing still waiting will play now.
        val dropped = waiting.values.toList()
        waiting.clear()
        dropped.forEach { it.played?.invoke(null) }
        startGuardMs = 0
        trimStart = false
    }

    private var app: Context? = null
    private fun volume(cue: SoundCue) = app?.let {
        Loudness.DICTATION * Loudness.share(it) * it.getSharedPreferences("own.cues", 0).getInt(cue.file, 100).coerceIn(0, 100) / 100f
    } ?: 0f
    private fun sound(pool: SoundPool, id: Int, cue: SoundCue): Long? {
        val level = volume(cue)
        if (level <= 0f) return null
        val stream = pool.play(id, level, level, 1, 0, 1f)
        if (stream == 0) return null
        if (previewing) streams.add(stream)
        val now = SystemClock.uptimeMillis()
        if (cue == SoundCue.Start && trimStart) {
            main.postAtTime({ if (this.pool === pool) pool.stop(stream) }, this, now + startGuardMs)
        }
        return now
    }

    private fun load(context: Context, chosen: SoundSet, sample: ly.anoma.hex.own.Tonette.Effect? = null) {
        app = context.applicationContext
        val actual=if(ly.anoma.hex.own.LeanCues.available(context,chosen))chosen else SoundSet.Classic
        val source=ly.anoma.hex.own.LeanCues.source(context,actual)
        val family=source?.identity?:actual.folder
        if (pool != null && set == chosen && auditionSample == sample && loadedFamily==family) return
        release()
        val attributes = AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_ASSISTANCE_SONIFICATION)
            .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION).build()
        val next = SoundPool.Builder().setMaxStreams(2).setAudioAttributes(attributes).build()
        next.setOnLoadCompleteListener { loading, id, status ->
            if (loading !== pool || status != 0) return@setOnLoadCompleteListener
            loaded += id
            // A sound asked for while it loaded still plays: it is at most SOUND_WAIT_MS late, else it was dropped.
            waiting.remove(id)?.let {
                if (!it.wanted()) { it.played?.invoke(null); return@let }
                val time = ids.entries.firstOrNull { entry -> entry.value == id }?.let { entry -> sound(loading, id, entry.key) }; it.played?.invoke(time)
            }
        }
        pool = next; set = chosen; auditionSample = sample;loadedFamily=family
        val assets = context.applicationContext.assets
        // The persisted selected ID is not altered. Real Classic is the
        // ordinary fallback only for a normal session, never a fake audition.
        for (cue in SoundCue.entries) {
            val custom = sample ?: ly.anoma.hex.own.Tonette.assigned(context, cue.file)
            if (custom != null) {
                val id = runCatching { custom.load(context, next) }.getOrDefault(0)
                if (id > 0) {
                    ids[cue] = id
                    if (cue == SoundCue.Start) {
                        // Never let a long sample obscure the first words of the recording.
                        startGuardMs = custom.ms.coerceAtMost(160L)
                        trimStart = custom.ms > startGuardMs
                    }
                    continue
                }
                // An unavailable explicit audition must not play another sound.
                if (sample != null) continue
                // An unavailable saved override retains its ID but uses the base family.
            }
            val path = soundAsset(actual, cue) ?: continue
            try {
                val local=source?.takeIf{it.has(path)}?.localFile(path)
                if(local==null)assets.openFd(path).use { ids[cue] = next.load(it, 1) }
                else ids[cue]=next.load(local.path,1)
                if (cue == SoundCue.Start) startGuardMs = (if(local==null)assets.open(path)else local.inputStream()).use { wavDurationMs(it.readBytes()) } ?: 0
            } catch (_: Exception) {}
        }
    }
}
