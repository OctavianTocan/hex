package ly.anoma.hex.own

import android.content.ComponentName
import android.content.Context
import android.content.pm.PackageManager
import android.service.textservice.SpellCheckerService
import android.view.textservice.SentenceSuggestionsInfo
import android.view.textservice.SuggestionsInfo
import android.view.textservice.TextInfo
import android.view.textservice.TextServicesManager
import ly.anoma.hex.typing.ImportedWords
import ly.anoma.hex.typing.PersonalWords
import ly.anoma.hex.typing.TypingModel
import ly.anoma.hex.typing.TypingPreferences
import ly.anoma.hex.typing.TypingWord

/** h4x as Android's spell checker, for text in any app. Android binds it only while the person has chosen it there.
 * A service can't tell a private field from another, so it answers from the word lists alone: the text is never kept,
 * logged, learned from or given to a model, and real words out of place are not reported. */
class SpellService : SpellCheckerService() {
    override fun createSession(): SpellCheckerService.Session = Checker(this)

    private class Checker(private val context: Context) : SpellCheckerService.Session() {
        private var models = emptyList<TypingModel>()
        private var words = emptyList<PersonalWords>()
        private var read = 0L
        @Volatile private var closed = false

        override fun onCreate() {}
        override fun onClose() { closed = true; words = emptyList() }

        /** Android calls in on a thread of its own, one request after another. */
        private fun ready(): Boolean {
            if (models.isEmpty()) {
                val main = locale.orEmpty().substringBefore('_').substringBefore('-').lowercase()
                if (main !in Spelling.JUDGED) return false
                val second = TwoLanguages.second(context, main)?.takeIf { it in Spelling.JUDGED && it != main }
                models = listOfNotNull(main, second).map { TypingModel.sharedAsset(context.assets, it) }
            }
            val now = android.os.SystemClock.elapsedRealtime()
            if (words.isEmpty() || now - read > FRESH_MS) {
                read = now
                val imported = if (TypingPreferences(context).importedWords) ImportedWords.read(context) else emptyList()
                words = models.map { PersonalWords.read(context.contentResolver, it, imported + Names.missing(context, it)) }
            }
            return true
        }

        private fun find(text: String): List<Spelling.Finding> = Crashes.guard("spell checker", emptyList()) {
            if (closed || text.isBlank() || !ready()) emptyList()
            else Spelling.check(text, models, { word -> words.any { it.owns(word) } || TypingWord.isShorthand(word) },
                context = false) { !closed }.orEmpty()
        }

        private fun info(finding: Spelling.Finding, asked: TextInfo, most: Int): SuggestionsInfo {
            val flags = SuggestionsInfo.RESULT_ATTR_LOOKS_LIKE_TYPO or
                if (finding.sure) SuggestionsInfo.RESULT_ATTR_HAS_RECOMMENDED_SUGGESTIONS else 0
            return SuggestionsInfo(flags and supportedAttributes, finding.fixes.take(most.coerceAtLeast(0)).toTypedArray(),
                asked.cookie, asked.sequence)
        }

        override fun onGetSuggestions(asked: TextInfo, most: Int): SuggestionsInfo {
            val text = asked.text.orEmpty()
            val one = find(text).firstOrNull { it.start == 0 && it.word.length == text.length }
            // Neither a typo nor a claim that the word is in a dictionary.
            return one?.let { info(it, asked, most) } ?: SuggestionsInfo(0, emptyArray(), asked.cookie, asked.sequence)
        }

        /** The whole sentence at once, so the words around each say which language it is in. A range that isn't reported
         * keeps its old underline in Android's own fields, so every word is answered for. */
        override fun onGetSentenceSuggestionsMultiple(asked: Array<TextInfo>, most: Int): Array<SentenceSuggestionsInfo> =
            Array(asked.size) { i ->
                val one = asked[i]
                val text = one.text.orEmpty()
                val found = find(text).associateBy { it.start }
                val places = WORDS.findAll(text).map { it.range }.toList()
                SentenceSuggestionsInfo(
                    Array(places.size) { n ->
                        found[places[n].first]?.let { info(it, one, most) } ?: SuggestionsInfo(0, emptyArray(), one.cookie, one.sequence)
                    },
                    IntArray(places.size) { n -> places[n].first },
                    IntArray(places.size) { n -> places[n].last + 1 - places[n].first })
            }
    }

    companion object {
        private const val FRESH_MS = 60_000L
        private val WORDS = Regex("""\p{L}+(?:['’]\p{L}+)*""")

        private fun component(context: Context) = ComponentName(context, SpellService::class.java)
        fun offered(context: Context) =
            context.packageManager.getComponentEnabledSetting(component(context)) == PackageManager.COMPONENT_ENABLED_STATE_ENABLED
        /** Lets Android list h4x among its spell checkers, or stops that. Choosing one stays with the person. */
        fun offer(context: Context, on: Boolean) = context.packageManager.setComponentEnabledSetting(component(context),
            if (on) PackageManager.COMPONENT_ENABLED_STATE_ENABLED else PackageManager.COMPONENT_ENABLED_STATE_DEFAULT,
            PackageManager.DONT_KILL_APP)
        fun chosen(context: Context) = runCatching {
            val manager = context.getSystemService(TextServicesManager::class.java)
            manager.isSpellCheckerEnabled && manager.currentSpellCheckerInfo?.packageName == context.packageName
        }.getOrDefault(false)
    }
}
