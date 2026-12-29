package ly.anoma.hex.own

import android.content.Context
import android.os.Handler
import android.os.Looper
import android.view.textservice.SentenceSuggestionsInfo
import android.view.textservice.SpellCheckerSession
import android.view.textservice.SuggestionsInfo
import android.view.textservice.TextInfo
import android.view.textservice.TextServicesManager
import androidx.core.content.edit
import ly.anoma.hex.R

/** Asks the spell checker chosen in Android, Google's for one, about a message under review. Off until turned on, and even
 * then the text leaves h4x only on a tap. Android reaches only the checker that is chosen there, and says nothing of where
 * that app does its work. */
internal class SystemSpelling private constructor(private val done: (List<Grammar.Issue>?) -> Unit) :
    SpellCheckerSession.SpellCheckerSessionListener {
    private val main = Handler(Looper.getMainLooper())
    private var session: SpellCheckerSession? = null
    private var text = ""
    private var over = false
    private val late = Runnable { finish(null) }

    private fun finish(found: List<Grammar.Issue>?) {
        if (over) return
        cancel()
        done(found)
    }
    /** Nothing more is reported. */
    fun cancel() {
        over = true
        main.removeCallbacks(late)
        session?.close(); session = null
        text = ""
    }

    override fun onGetSuggestions(results: Array<out SuggestionsInfo>?) {}
    override fun onGetSentenceSuggestions(results: Array<out SentenceSuggestionsInfo?>?) {
        // Its lists may not even be of one length: a bad answer counts as none.
        if (!over) finish(Crashes.guard("other spell checker", null) { issues(results) })
    }
    private fun issues(results: Array<out SentenceSuggestionsInfo?>?): List<Grammar.Issue> {
        val found = ArrayList<Grammar.Issue>()
        for (sentence in results.orEmpty()) for (i in 0 until (sentence?.suggestionsCount ?: 0)) {
            val info = sentence?.getSuggestionsInfoAt(i) ?: continue
            val wrong = info.suggestionsAttributes and (SuggestionsInfo.RESULT_ATTR_LOOKS_LIKE_TYPO or
                SuggestionsInfo.RESULT_ATTR_LOOKS_LIKE_GRAMMAR_ERROR)
            val start = sentence.getOffsetAt(i); val end = start + sentence.getLengthAt(i)
            // Another app's answer: every range and text is checked before it is shown.
            if (wrong == 0 || info.cookie != COOKIE || start < 0 || end <= start || end > text.length || end - start > 64) continue
            val old = text.substring(start, end)
            val fixes = (0 until info.suggestionsCount).mapNotNull { info.getSuggestionAt(it) }
                .filter { it.isNotBlank() && it != old && it.length <= 64 && '\n' !in it }.distinct().take(3)
            if (fixes.isEmpty() || '\n' in old || found.any { it.start < end && start < it.end }) continue
            found += Grammar.Issue(start, old, fixes[0], R.string.spelling_system, R.string.spelling_system_why,
                Grammar.By.System, fixes)
        }
        return found
    }

    companion object {
        private const val COOKIE = 0x6834
        private const val WAIT_MS = 5_000L
        private fun prefs(context: Context) = context.getSharedPreferences("own.typing", Context.MODE_PRIVATE)
        fun on(context: Context) = prefs(context).getBoolean(KEY, false)
        fun turn(context: Context, on: Boolean) = prefs(context).edit { putBoolean(KEY, on) }
        const val KEY = "askSystemChecker"

        /** The checker chosen in Android, by name, unless there is none or it is h4x. */
        fun name(context: Context): String? = runCatching {
            val manager = context.getSystemService(TextServicesManager::class.java)
            val info = manager.takeIf { it.isSpellCheckerEnabled }?.currentSpellCheckerInfo ?: return null
            if (info.packageName == context.packageName) null else info.loadLabel(context.packageManager)?.toString()?.ifBlank { null }
        }.getOrNull()

        /** Null to [done], once, when the checker can't be reached or doesn't answer in time. */
        fun ask(context: Context, text: String, done: (List<Grammar.Issue>?) -> Unit): SystemSpelling? {
            if (name(context) == null) return null
            val request = SystemSpelling(done)
            request.text = text
            return runCatching {
                val params = SpellCheckerSession.SpellCheckerSessionParams.Builder()
                    .setShouldReferToSpellCheckerLanguageSettings(true)
                    .setSupportedAttributes(SuggestionsInfo.RESULT_ATTR_IN_THE_DICTIONARY or
                        SuggestionsInfo.RESULT_ATTR_LOOKS_LIKE_TYPO or SuggestionsInfo.RESULT_ATTR_LOOKS_LIKE_GRAMMAR_ERROR or
                        SuggestionsInfo.RESULT_ATTR_HAS_RECOMMENDED_SUGGESTIONS).build()
                val session = context.getSystemService(TextServicesManager::class.java)
                    .newSpellCheckerSession(params, context.mainExecutor, request) ?: return null
                request.session = session
                request.main.postDelayed(request.late, WAIT_MS)
                session.getSentenceSuggestions(arrayOf(TextInfo(text, COOKIE, 1)), 3)
                request
            }.getOrElse { request.cancel(); null }
        }
    }
}
