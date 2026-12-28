package ly.anoma.hex.own

import android.content.Context
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import ly.anoma.hex.R
import ly.anoma.hex.speech.DictationLanguage
import ly.anoma.hex.speech.ModelStore
import ly.anoma.hex.speech.SpeechOptions

/** A speech model from the Mac app's list. */
internal class Model(val id: String, val name: String, val bytes: Long, hash: String, path: String,
                     /** The languages it writes; "*" is all of Hex's. */
                     val languages: List<String>,
                     /** Words it gets wrong out of a hundred, on the test the Mac app shows (LibriSpeech, or its own language's). */
                     val errors: Double?,
                     /** It can be told which language is spoken; the others hear it for themselves. */
                     private val hint: Boolean) {
    val store = ModelStore("own-$id", bytes, hash, "https://huggingface.co/$path", "gguf", wifiFirst = true)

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
        val hints = if (id.startsWith("Cohere")) listOf(first) else supported
        return options.copy(spoken = first, candidates = hints)
    }
    fun writes(options: SpeechOptions) = forSpeech(options) != null
    fun language(options: SpeechOptions) = options.languages.singleOrNull()?.code?.takeIf { hint }
}

/** What the Mac app says about a model it advises for a language. */
internal enum class Badge(val title: Int) {
    Recommended(R.string.own_badge_recommended), MostAccurate(R.string.own_badge_accurate),
    Fastest(R.string.own_badge_fastest), Vocabulary(R.string.own_badge_words)
}

/** The models of assets/models/own.txt (scripts/own/models.mjs writes it) and the one chosen for dictation. */
internal object Models {
    private const val CHOSEN = "model"
    private var read: List<Model>? = null
    private var shown by mutableStateOf<String?>(null)

    @Synchronized fun all(context: Context): List<Model> = read ?: context.assets.open("models/own.txt").bufferedReader().useLines { lines ->
        lines.filter { it.isNotBlank() }.map {
            val part = it.split('\t')
            Model(part[0], part[1], part[2].toLong(), part[3], part[4], part[5].split(' '), part[6].toDoubleOrNull(), part[7] == "hint")
        }.toList()
    }.also { read = it }

    /** The Mac app's advice for this language, null while Automatic listens for it, best first (assets/models/advice.txt). */
    fun advice(context: Context, language: DictationLanguage?): List<Pair<Model, Badge>> {
        val code = language?.code ?: "auto"
        val line = context.assets.open("models/advice.txt").bufferedReader().useLines { lines -> lines.firstOrNull { it.startsWith("$code\t") } }
        return line.orEmpty().split('\t').drop(1).mapNotNull { choice ->
            val (id, badge) = choice.split(' ')
            all(context).firstOrNull { it.id == id }?.to(Badge.entries.firstOrNull { it.name == badge } ?: return@mapNotNull null)
        }
    }

    private fun kept(context: Context) = context.getSharedPreferences("own", Context.MODE_PRIVATE)

    /** The chosen model's id, "" for Hex's own. */
    fun selection(context: Context) = kept(context).getString(CHOSEN, "").orEmpty()
    fun chosen(context: Context) = shown ?: selection(context).also { shown = it }
    fun choose(context: Context, id: String) { kept(context).edit().putString(CHOSEN, id).apply(); shown = id }

    fun name(context: Context) = chosen(context).let { id -> all(context).firstOrNull { it.id == id }?.name } ?: context.getString(R.string.app_name)

    /** The chosen model once it is on the phone. */
    fun picked(context: Context): Model? = kept(context).getString(CHOSEN, "").orEmpty().ifEmpty { null }?.let { id -> all(context).firstOrNull { it.id == id } }?.takeIf { it.store.installed(context) != null }

    fun pinned(context: Context, options: SpeechOptions) =
        if (options.modelId.isEmpty()) null else all(context).firstOrNull { it.id == options.modelId }

    fun problem(context: Context, options: SpeechOptions): String? {
        if (options.modelId.isEmpty()) return null
        val model = pinned(context,options) ?: return context.getString(R.string.voice_missing_choice)
        return when {
            options.translate -> context.getString(R.string.voice_no_translate,model.name)
            !model.writes(options) -> context.getString(R.string.voice_no_language,model.name,options.spoken.label)
            model.store.installed(context) == null -> context.getString(R.string.model_not_installed,model.name)
            else -> null
        }
    }

    /** Resolve at the boundary shared by keyboard, app and Android recognition requests.
     * A failed pin is never represented as a request for Automatic. */
    fun resolve(context: Context, options: SpeechOptions): SpeechOptions {
        if (options.modelId.isEmpty()) return options
        problem(context,options)?.let { throw SpeechUnavailable(it) }
        return pinned(context,options)?.forSpeech(options)
            ?: throw SpeechUnavailable(context.getString(R.string.voice_missing_choice))
    }
}

internal class SpeechUnavailable(val reason: String) : IllegalStateException(reason)
