package ly.anoma.hex.own

import android.content.Context
import android.os.LocaleList
import androidx.core.content.edit
import ly.anoma.hex.typing.TypingModel
import java.util.Locale

/** A second language typed on the same keys, as Gboard has it: the words of both are left alone, and the one the last words
 * were in corrects and completes the next. */
internal object TwoLanguages {
    val all = listOf("en", "es", "de", "fr", "it", "nb", "pt")
    private const val NONE = "none"
    private const val STRANGE = 17.0
    private const val LISTED = 14.0
    private val WORD = Regex("\\p{L}[\\p{L}'’]*")

    private fun saved(context: Context) = context.getSharedPreferences("own.typing", Context.MODE_PRIVATE)

    /** The chosen one, or until one is chosen the next of the phone's own languages that Hex can read. */
    fun second(context: Context): String? = when (val chosen = saved(context).getString("second", null)) {
        null -> LocaleList.getDefault().let { list -> (1 until list.size()).map { list[it].language } }
            .map { if (it == "no" || it == "nn") "nb" else it }.firstOrNull { it in all && it != Locale.getDefault().language }
        else -> chosen.takeIf { it in all }
    }
    fun choose(context: Context, language: String?) = saved(context).edit { putString("second", language ?: NONE) }

    /** How strange [word] is to [model], in nats. */
    private fun cost(model: TypingModel, word: String): Double {
        val id = model.index(word)
        return if (id >= 0) model.unigramCost(id) else if (model.known(word)) LISTED else STRANGE
    }

    /** Whether [word] is one [model] has and that is not rare, so no typo. */
    fun has(model: TypingModel, word: String): Boolean {
        val id = model.index(word.lowercase().replace('’', '\''))
        return word.length > 1 && id >= 0 && model.unigramCost(id) < 12.5
    }

    /** By how much the end of [text] is more [other]'s than [now]'s, in nats, the last word counting most. */
    fun lean(text: String, now: TypingModel, other: TypingModel): Double {
        var weight = 1.0; var sum = 0.0
        for (one in WORD.findAll(text.substringAfterLast('\n')).toList().takeLast(4).reversed()) {
            val word = one.value.lowercase().replace('’', '\'')
            sum += weight * (cost(now, word) - cost(other, word)).coerceIn(-8.0, 8.0)
            weight *= 0.6
        }
        return sum
    }
}
