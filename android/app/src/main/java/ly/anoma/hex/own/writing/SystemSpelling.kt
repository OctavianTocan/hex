package ly.anoma.hex.own

import android.content.Context
import android.os.Build
import android.os.SystemClock
import android.os.Handler
import android.os.Looper
import android.view.textservice.SentenceSuggestionsInfo
import android.view.textservice.SpellCheckerInfo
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

        private data class Selected(val packageName:String,val label:String?)
        private var legacyAt=Long.MIN_VALUE
        private var legacySelected:Selected?=null
        private fun info(context:Context,checker:SpellCheckerInfo):Selected =
            Selected(checker.packageName,checker.loadLabel(context.packageManager)?.toString()?.ifBlank { null })

        // The current-provider getters are public only from API 31. Earlier Android can expose the
        // actual selected service through its legacy session, without sending even an empty sentence.
        // Cache this local status briefly, so repeated review redraws don't bind another service.
        @Suppress("DEPRECATION")
        private fun legacySession(manager:TextServicesManager,listener:SystemSpelling):SpellCheckerSession? =
            manager.newSpellCheckerSession(null,null,listener,true)
        private fun selected(context:Context,refreshLegacy:Boolean=false):Selected?=runCatching {
            val manager=context.getSystemService(TextServicesManager::class.java)
            if(Build.VERSION.SDK_INT>=31) {
                val checker=manager.takeIf{it.isSpellCheckerEnabled}?.currentSpellCheckerInfo?:return null
                info(context,checker)
            }else{
                if(Looper.myLooper()!=Looper.getMainLooper())return null
                val now=SystemClock.elapsedRealtime()
                if(!refreshLegacy&&legacyAt!=Long.MIN_VALUE&&now-legacyAt in 0L..2000L)return legacySelected
                val probe=SystemSpelling{}
                val selection=legacySession(manager,probe)?.let{session->
                    try{info(context,session.spellChecker)}finally{session.close()}
                }
                legacyAt=now;legacySelected=selection;selection
            }
        }.getOrNull()
        fun refresh(context:Context){selected(context,refreshLegacy=true)}
        fun ownChosen(context:Context)=selected(context)?.packageName==context.packageName
        /** The checker chosen in Android, by name, unless there is none or it is h4x. */
        fun name(context: Context): String? = selected(context)?.takeUnless{it.packageName==context.packageName}?.label

        /** Null to [done], once, when the checker can't be reached or doesn't answer in time. */
        fun ask(context: Context, text: String, done: (List<Grammar.Issue>?) -> Unit): SystemSpelling? {
            val expected=selected(context)?.takeIf{it.packageName!=context.packageName&&it.label!=null}?:return null
            val request = SystemSpelling(done)
            return runCatching {
                val manager=context.getSystemService(TextServicesManager::class.java)
                val session=if(Build.VERSION.SDK_INT>=31){
                    val params = SpellCheckerSession.SpellCheckerSessionParams.Builder()
                        .setShouldReferToSpellCheckerLanguageSettings(true)
                        .setSupportedAttributes(SuggestionsInfo.RESULT_ATTR_IN_THE_DICTIONARY or
                            SuggestionsInfo.RESULT_ATTR_LOOKS_LIKE_TYPO or SuggestionsInfo.RESULT_ATTR_LOOKS_LIKE_GRAMMAR_ERROR or
                            SuggestionsInfo.RESULT_ATTR_HAS_RECOMMENDED_SUGGESTIONS).build()
                    manager.newSpellCheckerSession(params,context.mainExecutor,request)
                }else legacySession(manager,request)
                if(session==null)return null
                request.session=session
                // A switch in Android Settings between the review button and the actual session
                // must not send this message to h4x itself or to a different provider.
                if(session.spellChecker.packageName!=expected.packageName){request.cancel();return null}
                request.text = text
                request.main.postDelayed(request.late, WAIT_MS)
                session.getSentenceSuggestions(arrayOf(TextInfo(text, COOKIE, 1)), 3)
                request
            }.getOrElse { request.cancel(); null }
        }
    }
}
