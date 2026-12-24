package ly.anoma.hex.own

import android.content.Context
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import ly.anoma.hex.R
import ly.anoma.hex.speech.ModelStore
import ly.anoma.hex.speech.SpeechOptions

/** A speech model from the Mac app's list that a phone has room for. */
internal class Model(val id: String, val name: String, val bytes: Long, hash: String, path: String,
                     /** The languages it writes; "*" is all of Hex's. */
                     val languages: List<String>,
                     /** Words it gets wrong out of a hundred, on the test the Mac app shows (LibriSpeech, or its own language's). */
                     val errors: Double?,
                     /** It can be told which language is spoken; the others hear it for themselves. */
                     private val hint: Boolean) {
    val store = ModelStore("own-$id", bytes, hash, "https://huggingface.co/$path", "gguf", wifiFirst = true)

    fun writes(options: SpeechOptions) = !options.translate && options.languages.all { "*" in languages || it.code in languages }
    fun language(options: SpeechOptions) = options.languages.singleOrNull()?.code?.takeIf { hint }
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

    private fun kept(context: Context) = context.getSharedPreferences("own", Context.MODE_PRIVATE)

    /** The chosen model's id, "" for Hex's own. */
    fun chosen(context: Context) = shown ?: (kept(context).getString(CHOSEN, "") ?: "").also { shown = it }
    fun choose(context: Context, id: String) { kept(context).edit().putString(CHOSEN, id).apply(); shown = id }

    fun name(context: Context) = chosen(context).let { id -> all(context).firstOrNull { it.id == id }?.name } ?: context.getString(R.string.app_name)

    /** The model for this dictation, or null when it is Hex's own: none chosen, not downloaded, or not one of its languages.
     * Read from storage each time, as the keyboard may run in another process than Settings. */
    fun of(context: Context, options: SpeechOptions): Model? {
        val id = kept(context).getString(CHOSEN, "").orEmpty().ifEmpty { return null }
        return all(context).firstOrNull { it.id == id && it.writes(options) && it.store.installed(context) != null }
    }
}
