package ly.anoma.hex.own

import android.content.Context
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import ly.anoma.hex.R
import ly.anoma.hex.speech.DictationLanguage
import ly.anoma.hex.speech.ModelStore
import ly.anoma.hex.speech.SpeechOptions

/** What runs a model. [Blood] has TinyASR's to itself, and those of [Transcribe] while [Ears] is on. */
internal enum class Engine { Transcribe, Freya, Blood }

/** What [Model.errors] was counted on. [dataset] is null where the source didn't say. */
internal data class ErrorTest(val language: String, val dataset: String?, val letters: Boolean)

/** A speech model from assets/models/own.txt. [url] is where its pinned file is. */
internal class Model(val id: String, val name: String, val bytes: Long, hash: String, url: String,
                     /** The languages it writes; "*" is all of Hex's. */
                     val languages: List<String>,
                     /** Words it gets wrong out of a hundred, on the test the Mac app shows (LibriSpeech, or its own language's). */
                     val errors: Double?,
                     /** It can be told which language is spoken; the others hear it for themselves. */
                     val hint: Boolean,
                     /** Seconds of speech written in one, on some computer: it compares models with each other, never a phone. */
                     val speed: Int? = null, val test: ErrorTest? = null) {
    private val extension = listOf(Ears.TINY, "fry").firstOrNull { url.endsWith(".$it") } ?: "gguf"
    /** Freya's Miskal runs on its own engine and Telegram's TinyASR on Blood STT; every other model could run on transcribe.cpp. */
    val engine = when (extension) { Ears.TINY -> Engine.Blood; "fry" -> Engine.Freya; else -> Engine.Transcribe }
    val store = ModelStore("own-$id", bytes, hash, url, extension, wifiFirst = true)
    /** This independently verified GGUF uses the shipped Blood engine; the legacy Android loader is Parakeet-only. */
    val requiresBlood get() = id == "GraniteSpeech5Q4KM"

    /** It writes nonsense, or English, unless it is told one language. */
    private val oneLanguage get() = id.startsWith("Cohere") || id.startsWith("Canary")
    fun writes(language: DictationLanguage) = "*" in languages || language.code in languages
    /** Automatic dictation may narrow its hints to a model's actual languages.
     * An explicit speech language or translation request is never rewritten. */
    fun forSpeech(options: SpeechOptions): SpeechOptions? {
        if (options.translate) return null
        if (!options.automaticLanguage) return options.takeIf { writes(it.spoken) }
        val supported = options.languages.filter(::writes).ifEmpty {
            DictationLanguage.entries.filter(::writes).take(1)
        }
        val first = supported.firstOrNull() ?: return null
        val hints = if (oneLanguage) listOf(first) else supported
        return options.copy(spoken = first, candidates = hints)
    }
    fun writes(options: SpeechOptions) = forSpeech(options) != null
    /** The language to tell it. */
    fun language(options: SpeechOptions) = options.languages.singleOrNull()?.code?.takeIf { hint }
    /** The languages it may choose among when it isn't told one, the preferred one first: it would take any of the hundred it knows otherwise. A model
     * that can't be told a language still leaves out letters none of these is written with. */
    fun among(options: SpeechOptions): List<String> = if (engine == Engine.Freya || language(options) != null) emptyList() else options.languages.map { it.code }
}

/** What the Mac app says about a model it advises for a language. */
internal enum class Badge(val title: Int) {
    Recommended(R.string.own_badge_recommended), MostAccurate(R.string.own_badge_accurate),
    Fastest(R.string.own_badge_fastest), Vocabulary(R.string.own_badge_words)
}

/** The models of assets/models/own.txt (scripts/own/models.mjs writes it) and the one chosen for dictation. */
internal object Models {
    /** How many seconds a model hears well at once. */
    fun seconds(id: String) = if (listOf("Cohere", "Canary", "Moonshine", "SenseVoice", "Miskal").any(id::startsWith)) 35 else 55
    private const val CHOSEN = "model"
    private const val BACKUP = "backupModel"
    const val AUTOMATIC_BACKUP="@automatic"
    private var shown by mutableStateOf<String?>(null)
    private var shownBackup by mutableStateOf<String?>(null)

    fun all(context: Context) = SpeechCatalog.all(context)
    fun advice(context: Context, language: DictationLanguage?) = SpeechCatalog.advice(context, language)

    private fun kept(context: Context) = context.getSharedPreferences("own", Context.MODE_PRIVATE)

    /** The chosen model's id, "" for Hex's own. */
    fun selection(context: Context) = kept(context).getString(CHOSEN, "").orEmpty()
    fun chosen(context: Context) = shown ?: selection(context).also { shown = it }
    fun choose(context: Context, id: String) { kept(context).edit().putString(CHOSEN, id).apply(); shown = id }
    fun backupSelection(context:Context)=kept(context).getString(BACKUP,"").orEmpty()
    fun backupChosen(context:Context)=shownBackup?:backupSelection(context).also{shownBackup=it}
    fun chooseBackup(context:Context,id:String){kept(context).edit().putString(BACKUP,id).apply();shownBackup=id}
    /** None is distinct from a deliberate choice of the app's original Automatic route. */
    fun backupModelId(choice:String):String?=when(choice){""->null;AUTOMATIC_BACKUP->"";else->choice}
    fun nameFor(context:Context,id:String)=if(id.isEmpty())context.getString(R.string.models_auto)else all(context).firstOrNull{it.id==id}?.name?:id
    fun backupOptions(original:SpeechOptions):SpeechOptions?=backupModelId(original.backupModelId)
        ?.takeIf{it!=original.modelId}?.let{original.copy(modelId=it,backupModelId="")}

    fun name(context: Context) = chosen(context).let { id -> all(context).firstOrNull { it.id == id }?.name } ?: context.getString(R.string.app_name)

    /** The chosen model once it is on the phone. */
    fun picked(context: Context): Model? = kept(context).getString(CHOSEN, "").orEmpty().ifEmpty { null }?.let { id -> all(context).firstOrNull { it.id == id } }?.takeIf { it.store.installed(context) != null }

    fun pinned(context: Context, options: SpeechOptions) =
        if (options.modelId.isEmpty()) null else all(context).firstOrNull { it.id == options.modelId }

    fun problem(context: Context, options: SpeechOptions): String? {
        if (options.modelId.isEmpty()) return NativeFeatures.speechProblem(context,options)?:LeanSpeechAssets.problem(context,options)
        val model = pinned(context,options) ?: return context.getString(R.string.voice_missing_choice)
        return when {
            options.translate -> context.getString(R.string.voice_no_translate,model.name)
            !model.writes(options) -> context.getString(R.string.voice_no_language,model.name,options.spoken.label)
            model.store.installed(context) == null -> context.getString(R.string.model_not_installed,model.name)
            else -> NativeFeatures.speechProblem(context,options)?:LeanSpeechAssets.problem(context,options)
        }
    }

    /** Resolve at the boundary shared by keyboard, app and Android recognition requests.
     * A failed pin is never represented as a request for Automatic. */
    fun resolve(context: Context, options: SpeechOptions): SpeechOptions {
        problem(context,options)?.let { throw SpeechUnavailable(it) }
        if (options.modelId.isEmpty()) return options
        return pinned(context,options)?.forSpeech(options)
            ?: throw SpeechUnavailable(context.getString(R.string.voice_missing_choice))
    }
}

internal class SpeechUnavailable(val reason: String,val allocation:Boolean=false,val pressure:Boolean=false,
                                 val canRetryMemory:Boolean=allocation||pressure) : IllegalStateException(reason)
