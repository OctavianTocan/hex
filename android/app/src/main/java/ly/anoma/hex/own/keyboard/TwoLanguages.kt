package ly.anoma.hex.own

import android.content.Context
import android.os.LocaleList
import androidx.core.content.edit
import ly.anoma.hex.speech.DictationLanguage
import ly.anoma.hex.typing.TypingModel

/** A second language typed on the same keys, as Gboard has it: every word is read in both ([TypingWord.twin]), whichever it fits
 * better corrects it, the strip offers words of both, and the language of the last words is thought likelier for the next. */
internal object TwoLanguages {
    val all = listOf("en", "es", "de", "fr", "it", "nb", "pt")
    private const val NONE = "none"
    private const val STRANGE = 17.0
    private const val LISTED = 14.0
    private val WORD = Regex("\\p{L}[\\p{L}'’]*")

    private fun saved(context: Context) = context.getSharedPreferences("own.typing", Context.MODE_PRIVATE)

    /** The language typed beside [main]: the chosen one, or while none is chosen, or the keys were switched to that very one,
     * the first other of the phone's own languages that Hex can read. */
    fun second(context: Context, main: String?): String? {
        val chosen = saved(context).getString("second", null)
        if (chosen == NONE) return null
        if (chosen != null && chosen != main && chosen in all) return chosen
        val phone = LocaleList.getDefault()
        return (0 until phone.size()).map { phone[it].language }.map { if (it == "no" || it == "nn") "nb" else it }
            .firstOrNull { it in all && it != main }
    }
    fun choice(context: Context) = saved(context).getString("second", null).orEmpty()
    fun choose(context: Context, choice: String) = saved(context).edit {
        if (choice.isEmpty()) remove("second") else putString("second", choice)
    }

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

    /** Whether two spellings differ only in their accents ("version", "versión"). */
    fun accents(one: String, two: String) = plain(one).equals(plain(two), ignoreCase = true)
    private fun plain(word: String) = java.text.Normalizer.normalize(word, java.text.Normalizer.Form.NFD).filter { Character.getType(it) != Character.NON_SPACING_MARK.toInt() }

    /** Whether [word] is rather [other]'s than [now]'s. */
    fun nearer(word: String, now: TypingModel, other: TypingModel): Boolean {
        val plain = word.lowercase().replace('’', '\'')
        return cost(other, plain) + 1.0 < cost(now, plain)
    }

    /** Which of the [among] a dictation was written in, by its words, when the model that wrote it doesn't say. The first one
     * stays unless another fits clearly better. */
    fun heard(context: Context, text: String, among: List<DictationLanguage>): DictationLanguage {
        val first = among.first()
        val letters = text.filter { it.isLetter() }
        if (letters.isEmpty()) return first
        fun mostly(script: Character.UnicodeScript) = letters.count { Character.UnicodeScript.of(it.code) == script } * 2 > letters.length
        if (mostly(Character.UnicodeScript.CYRILLIC)) return DictationLanguage.Russian.takeIf { it in among } ?: first
        if (mostly(Character.UnicodeScript.HAN)) return DictationLanguage.Chinese.takeIf { it in among } ?: first
        val words = WORD.findAll(text).map { it.value.lowercase().replace('’', '\'') }.take(60).toList()
        val fits = among.mapNotNull { one ->
            val code = one.layout?.takeIf { it.hasModel }?.layoutCode ?: return@mapNotNull null
            val model = TypingModel.sharedAsset(context.assets, code)
            one to words.sumOf { cost(model, it) }
        }
        val best = fits.minByOrNull { it.second } ?: return first
        // Words that no list has are of the one language without a list, if there is just one.
        val strange = words.count { word -> fits.none { TypingModel.sharedAsset(context.assets, it.first.layout!!.layoutCode).index(word) >= 0 } }
        if (strange * 2 > words.size) return among.singleOrNull { one -> fits.none { it.first == one } } ?: first
        val own = fits.firstOrNull { it.first == first }?.second ?: return if (strange * 5 <= words.size) best.first else first
        return if (own - best.second > 3.0) best.first else first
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
