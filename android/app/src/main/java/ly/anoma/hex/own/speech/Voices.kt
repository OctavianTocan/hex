package ly.anoma.hex.own

import android.content.Context
import android.system.ErrnoException
import android.system.Os
import java.io.File
import java.io.IOException
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import kotlin.math.abs
import ly.anoma.hex.R
import ly.anoma.hex.speech.ModelStore
import ly.anoma.hex.speech.SpeechModel

/** Somebody a [VoiceModel] can speak as: one of its own by [id], or one kept in a file beside it. */
internal class Speaker(val id: String, val name: String, languages: String, val store: ModelStore?) {
    private val languages = languages.split(' ')
    fun speaks(language: String) = "*" in languages || language in languages
}

/** A voice from assets/models/voices.txt for reading aloud. [tongue] is what the model itself calls its language, for a family
 * that has to be told when it is opened. [files] are what it needs whoever speaks, the one to open first, and [names] what their makers call them. */
internal class VoiceModel(val id: String, val name: String, val family: String, val tongue: String, val languages: List<String>, val bytes: Long,
                          val files: List<ModelStore>, val names: List<String>, val speakers: List<Speaker>) {
    val everything get() = files + speakers.mapNotNull { it.store }
    fun speaks(language: String) = language in languages
    /** What to know before choosing it. */
    val note = when (family) { "kokoro_tts", "kitten_tts" -> R.string.voices_slow; "lfm3_audio", "zonos3" -> R.string.voices_large
        "sanotts", "chotu_tts", "tiny_voca" -> R.string.voices_tiny; else -> null }
    /** These make a sentence in one go: nothing sounds until all of it is there, and every second of it takes another 100 MB.
     * So they get a few words at a time. */
    val inOneGo = family == "kokoro_tts" || family == "kitten_tts"
    /** eSpeak tells these how words sound. */
    val spelled = family in setOf("kokoro_tts", "kitten_tts", "chotu_tts", "sanotts")
    /** What reading needs beside the file. */
    val room = if (inOneGo) 600_000_000L else 350_000_000L
    fun parts(text: String): List<String> {
        val out = ArrayList<String>()
        var start = 0; var end = text.length
        while (inOneGo && end - start > BREATH) {
            // Where a reader would breathe, if that isn't too soon. Keep a window into the
            // original sentence instead of repeatedly copying its entire unread suffix.
            var stop = start + BREATH - 1
            while (stop >= start && text[stop] !in ",;:.!?)…—–") stop--
            if (stop < start + BREATH / 3 || !text[stop + 1].isWhitespace()) {
                stop = start + BREATH
                while (stop > start && text[stop] != ' ') stop--
                if (stop == start) stop = start + BREATH - 1
            }
            var pieceStart = start; var pieceEnd = stop + 1
            while (pieceStart < pieceEnd && text[pieceStart].isWhitespace()) pieceStart++
            while (pieceEnd > pieceStart && text[pieceEnd - 1].isWhitespace()) pieceEnd--
            out += text.substring(pieceStart, pieceEnd)
            start = stop + 1
            while (start < end && text[start].isWhitespace()) start++
            while (end > start && text[end - 1].isWhitespace()) end--
        }
        if (start < end) out += text.substring(start, end)
        return out
    }
    private companion object { const val BREATH = 80 }
}

/** Voices that are downloaded and run on the phone, through audio.cpp (cpp/voice.h) in a library of its own, which loads only
 * once one of them reads something. */
internal object Voices {
    private const val FILE = "read"
    private const val IDLE = 45L
    /** Softer than this is silence. */
    private const val QUIET = 300
    /** The library is built with the same instructions as the one for language models. */
    val able get() = Language.able

    @Volatile private var read: List<VoiceModel>? = null
    /** Lines of the file: a model, then its speakers, each starting with ">". */
    fun all(context: Context): List<VoiceModel> = read ?: synchronized(this) {
        read ?: context.applicationContext.assets.open("models/voices.txt").bufferedReader().useLines { parse(it) }.also { read = it }
    }
    private fun parse(lines: Sequence<String>): List<VoiceModel> {
        val out = ArrayList<VoiceModel>()
        var speakers = ArrayList<Speaker>()
        for (line in lines) {
            val part = line.split('\t')
            if (line.startsWith(">")) {
                val id = part[1]
                val store = if (part.size > 4) ModelStore("voice-${out.last().id}-$id", part[4].toLong(), part[5], url(part[6]), kind(part[6]), wifiFirst = true) else null
                speakers += Speaker(id, part[2], part[3], store)
            } else if (line.isNotBlank()) {
                speakers = ArrayList()
                val places = 5 until part.size step 3
                // LFM3 looks for a file called "mmproj-" next to its first.
                val files = places.mapIndexed { i, at -> ModelStore(listOf("voice", "mmproj", "more").getOrElse(i) { "more$i" } + "-" + part[0], part[at].toLong(), part[at + 1], url(part[at + 2]), kind(part[at + 2]), wifiFirst = true) }
                out += VoiceModel(part[0], part[1], part[2], part[3], part[4].split(' '), files.sumOf { it.size }, files,
                    places.map { part[it + 2].substringAfterLast('/') }, speakers)
            }
        }
        return out
    }
    private fun url(from: String) = "https://huggingface.co/$from"
    private fun kind(path: String) = path.substringAfterLast('.')

    /** Whether all it needs is on the phone. */
    fun here(context: Context, model: VoiceModel, speaker: Speaker) =
        NativeFeatures.has(context,NativeFeature.Voice) && (model.files + listOfNotNull(speaker.store)).all { it.installed(context) != null } && (!model.spelled || phonemesReady(context))

    fun phonemesReady(context:Context)=LeanData.source(context,"voice-phonemes")!=null

    private fun kept(context: Context) = context.getSharedPreferences(FILE, Context.MODE_PRIVATE)
    /** "model/speaker" for a language, or null for the phone's own voice. */
    fun choice(context: Context, language: String): String? = kept(context).getString(language, null)
    fun choose(context: Context, language: String, id: String?) = kept(context).edit().putString(language, id).apply()

    /** The voice picked for a language, once it is on the phone. */
    fun picked(context: Context, language: String): Pair<VoiceModel, Speaker>? {
        if (!able) return null
        val (id, who) = choice(context, language)?.split('/')?.takeIf { it.size == 2 } ?: return null
        val model = all(context).firstOrNull { it.id == id && it.speaks(language) } ?: return null
        val speaker = model.speakers.firstOrNull { it.id == who && it.speaks(language) } ?: return null
        return (model to speaker).takeIf { here(context, model, speaker) }
    }

    /** Gets the sound as it is made; false stops it. Called on the voice's own thread, by its name: proguard-rules.pro keeps it. */
    fun interface Sound { fun sound(samples: ShortArray, rate: Int): Boolean }
    enum class Said { Done, Stopped, Failed }

    // One voice is in memory at a time, and one thread uses it.
    private val work=ModelWork()
    private val worker = Executors.newSingleThreadScheduledExecutor { Thread(it, "h4x voice") }
    @Volatile private var handle = 0L
    private var held: String? = null
    private var uses = 0

    /** Runs [work] on the voice's thread, after whatever it is doing. [failed] hears of anything that went wrong in it. */
    fun run(failed: () -> Unit = {}, work: () -> Unit) {
        val lease=this.work.enter()
        try{worker.execute{try{work()}catch(_:Throwable){failed()}finally{lease.close()}}}
        catch(error:java.util.concurrent.RejectedExecutionException){lease.close();throw error}
    }
    fun requestIdleReclaim(deadline:Long,wanted:()->Boolean)=if(handle==0L)null else work.request(worker,deadline,wanted=wanted){
        if(handle==0L)false else{drop();true}
    }

    /** The file to open. sanoTTS and ZONOS3 look for their others next to it, under their makers' names. */
    private fun placed(context: Context, model: VoiceModel): File? {
        val files = model.files.map { it.verified(context) ?: return null }
        if (model.family != "sanotts" && model.family != "zonos3") return files[0]
        val folder = File(context.noBackupFilesDir, "voices")
        folder.deleteRecursively(); folder.mkdirs()
        val links = model.names.map { File(folder, it) }
        files.zip(links).forEach { (file, link) -> Os.symlink(file.path, link.path) }
        return links[0]
    }

    /** Exact eSpeak data for the current model. A full bundle or complete
     * verified private group feeds the same conventional native directory.
     * Do not discard an older working copy while installing a new one. */
    private fun sounds(context:Context):Boolean {
        val source=LeanData.source(context,"voice-phonemes")?:return false
        return try {
        val all=File(context.noBackupFilesDir,"espeak").apply{mkdirs()}
        val mine=File(all,"lean-"+source.identity.substringBefore(':'))
        if(!mine.isDirectory){
            val part=java.nio.file.Files.createTempDirectory(all.toPath(),"phonemes-").toFile()
            try{
                source.paths().forEach{path->
                    val target=File(part,"espeak-ng-data/"+path.removePrefix("espeak/"))
                    target.parentFile?.mkdirs()
                    source.open(path).use{input->target.outputStream().use{output->input.copyTo(output)}}
                }
                java.nio.file.Files.move(part.toPath(),mine.toPath(),java.nio.file.StandardCopyOption.ATOMIC_MOVE)
            }finally{if(part.exists())part.deleteRecursively()}
        }
        Os.setenv("AUDIOCPP_ESPEAK_DATA",File(mine,"espeak-ng-data").path,true)
        true
    }catch(_:IOException){false}catch(_:ErrnoException){false}
    }

    /** Only on the voice's thread. */
    fun open(context: Context, model: VoiceModel,current:()->Boolean={true}): Boolean {
        if(!current()||!NativeFeatures.has(context,NativeFeature.Voice))return false
        uses++
        if (handle != 0L && held == model.id) return true
        drop()
        val file = try { placed(context, model) } catch (_: ErrnoException) { null } ?: return false
        val required=model.bytes+model.room
        if(!ModelMemory.room(context,ModelMemory.Kind.Voice,required,current=current))return false
        if (model.spelled && !sounds(context)) return false
        fun loadExact()=try{Native.open(file.path.encodeToByteArray(),model.family.encodeToByteArray(),model.tongue.encodeToByteArray(),SpeechModel.threads)}
            catch(_:LinkageError){0L}catch(_:OutOfMemoryError){-2L}
        if(!current())return false
        var opened=loadExact()
        if(opened==-2L||opened==0L&&!OwnSpeech.roomFor(context,required)){
            if(!ModelMemory.room(context,ModelMemory.Kind.Voice,required,force=true,current=current))return false
            opened=loadExact()
        }
        // Never store or free a native error code as if it were a handle.
        handle=opened.takeIf{it>0L}?:0L
        held=model.id.takeIf{handle!=0L}
        return handle!=0L
    }
    fun say(context: Context, text: String, language: String, speaker: Speaker, speed: Float = 0f, to: Sound): Said {
        if (handle == 0L) return Said.Failed
        val file: File? = speaker.store?.let { it.verified(context) ?: return Said.Failed }
        return when (Native.say(handle, text.encodeToByteArray(), language.encodeToByteArray(), if (file == null) speaker.id.encodeToByteArray() else null,
            file?.path?.encodeToByteArray(), speed, to)) { 0 -> Said.Done; 1 -> Said.Stopped; else -> Said.Failed }
    }
    /** A part of a sentence, as a voice that makes it in one go gives it: the voice is silent for almost half a second around
     * each, which stays only around the sentence. */
    fun trimmed(all: ShortArray, rate: Int, part: String, first: Boolean, last: Boolean): ShortArray {
        val from = if (first) 0 else all.indexOfFirst { abs(it.toInt()) > QUIET } - rate / 50
        val breath = if (part.last().isLetterOrDigit()) rate / 50 else rate / 6
        val to = if (last) all.size else all.indexOfLast { abs(it.toInt()) > QUIET } + breath
        val start = from.coerceIn(0, all.size)
        return all.copyOfRange(start, to.coerceIn(start, all.size))
    }
    /** Gives the memory back once nobody has read anything for a while. */
    fun rest() {
        val then = uses
        worker.schedule({ if (uses == then) drop() }, IDLE, TimeUnit.SECONDS)
    }
    /** Before a voice's file is deleted. */
    fun forget() = run { drop() }
    private fun drop() { if (handle != 0L) Native.free(handle); handle = 0L; held = null }

    private object Native {
        init { System.loadLibrary("hexvoice") }
        external fun open(file: ByteArray, family: ByteArray, language: ByteArray, threads: Int): Long
        external fun free(voice: Long)
        external fun say(voice: Long, text: ByteArray, language: ByteArray, speaker: ByteArray?, file: ByteArray?, speed: Float, to: Sound): Int
    }
}
