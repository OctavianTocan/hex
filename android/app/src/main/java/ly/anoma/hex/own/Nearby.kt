package ly.anoma.hex.own

import android.app.assist.AssistStructure
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import android.service.voice.VoiceInteractionService
import android.service.voice.VoiceInteractionSession
import android.service.voice.VoiceInteractionSessionService
import android.text.InputType
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.core.content.edit
import ly.anoma.hex.Entry
import ly.anoma.hex.R
import ly.anoma.hex.Rule
import ly.anoma.hex.SpeechRecognizerLab
import ly.anoma.hex.Toggle
import ly.anoma.hex.typing.TypingModel
import ly.anoma.hex.typing.TypingWord

/** Names and other words no dictionary has that stand around the cursor: in the field, and on the screen where somebody lets
 * Hex read it. Dictation listens for them and typing knows how they are spelled. They are only in memory, and gone with the
 * next app. */
internal object Nearby {
    private const val MOST = 60
    /** So many are told to the dictation models, whose memory for them is short. */
    private const val SAID = 30
    private val WORD = Regex("[\\p{L}][\\p{L}\\p{N}]*(?:['’_-][\\p{L}\\p{N}]+)*")
    @Volatile private var field = emptyList<String>()
    @Volatile private var screen = emptyList<String>()
    @Volatile private var spelled = emptyMap<String, String>()

    // A worker still reading an old field must never refill the next field, even in the same app.
    @Volatile var session = Any()
        private set
    @Synchronized fun forget() { session = Any(); field = emptyList(); screen = emptyList(); spelled = emptyMap() }
    fun read(at: Any, texts: List<String>, models: List<TypingModel>, fromScreen: Boolean) {
        val found = pick(texts, models, titles = fromScreen)
        synchronized(this) {
            if (at !== session) return
            if (fromScreen) screen = found else field = found
            join()
        }
    }
    private fun join() { spelled = (screen + field).associateBy { it.lowercase().replace('’', '\'') } }

    fun hints(): List<String> = (field.take(SAID / 2) + screen).distinct().take(SAID)
    fun spelling(word: String): String? = spelled[word]
    fun completions(prefix: String): List<String> = if (spelled.isEmpty()) emptyList() else
        spelled.entries.filter { it.key.length > prefix.length && it.key.startsWith(prefix) }.map { it.value }.take(2)

    /** The words worth knowing among [texts]: those with a capital or a number inside, and names and terms no list has, the
     * ones that come most first. A capital that begins a text says something only where that may be a title ([titles]). */
    private fun pick(texts: List<String>, models: List<TypingModel>, titles: Boolean): List<String> {
        val times = LinkedHashMap<String, Int>()
        for (text in texts) for (found in WORD.findAll(text.take(4_000))) {
            val word = found.value
            if (word.length !in 3..24 || text.getOrNull(found.range.first - 1)?.let { it in "@/.:_#" } == true ||
                text.getOrNull(found.range.last + 1)?.let { it in "@/_" } == true) continue
            val plain = word.lowercase().replace('’', '\'')
            if (models.any { it.index(plain) >= 0 || it.known(plain) }) continue
            val letters = word.count(Char::isLetter)
            // Times, prices, codes and made-up numbers.
            if (letters * 2 < word.length || word.count(Char::isDigit) > 3) continue
            val odd = word.drop(1).any(Char::isUpperCase) || word.any(Char::isDigit)
            if (!odd && word[0].isLowerCase() && letters < 5) continue
            val name = word[0].isUpperCase() && (titles || !TypingWord.startsSentence(text.substring(0, found.range.first).takeLast(8)))
            times.merge(word, if (odd || name) 3 else 1, Int::plus)
        }
        // A small word seen once is as likely a typo.
        return times.entries.filter { it.value > 1 }.sortedByDescending { it.value }.take(MOST).map { it.key }
    }
}

/** Reading the screen as Android lets the phone's digital assistant do it, without the accessibility permission. Nothing of it
 * is there until it is turned on, and Android asks every app whether it may be read: one that hides itself stays hidden. */
internal object ScreenReader {
    internal const val OURS = "ours"
    private fun service(context: Context) = ComponentName(context, ScreenService::class.java)
    @Volatile internal var running: ScreenService? = null
    @Volatile internal var waiting: ((List<String>) -> Unit)? = null

    fun wanted(context: Context) =
        context.packageManager.getComponentEnabledSetting(service(context)) == PackageManager.COMPONENT_ENABLED_STATE_ENABLED
    /** Whether Hex is the phone's assistant. */
    fun works(context: Context) = wanted(context) && VoiceInteractionService.isActiveService(context, service(context))

    fun want(context: Context, on: Boolean) {
        // Android makes an assistant's recognizer the one other apps use, so there has to be one.
        val prefs = context.getSharedPreferences("own-assistant", Context.MODE_PRIVATE)
        if (on && !SpeechRecognizerLab.enabled(context)) {
            prefs.edit { putBoolean("enabledRecognizer", true) }
            SpeechRecognizerLab.setEnabled(context, true)
        }
        context.packageManager.setComponentEnabledSetting(service(context),
            if (on) PackageManager.COMPONENT_ENABLED_STATE_ENABLED else PackageManager.COMPONENT_ENABLED_STATE_DEFAULT, PackageManager.DONT_KILL_APP)
        if (!on) {
            waiting = null
            Nearby.forget()
            // Leave an independently enabled recognizer alone, including on upgrade from an older build.
            if (prefs.getBoolean("enabledRecognizer", false)) {
                SpeechRecognizerLab.setEnabled(context, false)
                prefs.edit { remove("enabledRecognizer") }
            }
        }
    }

    /** [heard] gets the texts on the screen a moment later, on the main thread, or nothing where that can't be. */
    fun look(heard: (List<String>) -> Unit) {
        val service = running ?: return
        if (!works(service)) return
        waiting = heard
        Crashes.guard("screen", Unit) {
            service.showSession(Bundle().apply { putBoolean(OURS, true) }, VoiceInteractionSession.SHOW_WITH_ASSIST)
        }
    }

    internal fun texts(structure: AssistStructure): List<String> {
        val texts = ArrayList<String>(); var left = MOST_VIEWS
        fun read(view: AssistStructure.ViewNode) {
            if (left-- <= 0 || view.visibility != android.view.View.VISIBLE || view.isAssistBlocked) return
            val type = view.inputType
            val kind = type and InputType.TYPE_MASK_VARIATION
            val secret = when (type and InputType.TYPE_MASK_CLASS) {
                InputType.TYPE_CLASS_TEXT -> kind == InputType.TYPE_TEXT_VARIATION_PASSWORD || kind == InputType.TYPE_TEXT_VARIATION_WEB_PASSWORD ||
                    kind == InputType.TYPE_TEXT_VARIATION_VISIBLE_PASSWORD
                InputType.TYPE_CLASS_NUMBER -> kind == InputType.TYPE_NUMBER_VARIATION_PASSWORD
                else -> false
            }
            if (!secret) {
                view.text?.takeIf { it.isNotBlank() }?.let { texts += it.toString() }
                    ?: view.contentDescription?.takeIf { it.isNotBlank() }?.let { texts += it.toString() }
            }
            for (i in 0 until view.childCount) read(view.getChildAt(i))
        }
        for (i in 0 until structure.windowNodeCount) read(structure.getWindowNodeAt(i).rootViewNode)
        return texts
    }
    private const val MOST_VIEWS = 3_000
}

/** Android keeps this running while Hex is the assistant. */
class ScreenService : VoiceInteractionService() {
    override fun onReady() {
        super.onReady()
        // The words are enough: no pictures.
        Crashes.guard("screen", Unit) { setDisabledShowContext(VoiceInteractionSession.SHOW_WITH_SCREENSHOT) }
        ScreenReader.running = this
    }
    override fun onShutdown() { ScreenReader.running = null; super.onShutdown() }
    override fun onDestroy() { ScreenReader.running = null; super.onDestroy() }
}

class ScreenSessions : VoiceInteractionSessionService() {
    override fun onNewSession(args: Bundle?): VoiceInteractionSession = Look(this)

    private class Look(context: Context) : VoiceInteractionSession(context) {
        private val main = Handler(Looper.getMainLooper())
        private val texts = ArrayList<String>()
        private var recipient: ((List<String>) -> Unit)? = null
        private val leave = Runnable { Crashes.guard("screen", Unit) { hide() } }
        private var ours = false

        override fun onPrepareShow(args: Bundle?, showFlags: Int) {
            super.onPrepareShow(args, showFlags)
            ours = args?.getBoolean(ScreenReader.OURS) == true
            recipient = if (ours) ScreenReader.waiting else null
            // There is nothing to see, and the keyboard keeps the field.
            setUiEnabled(false)
        }
        override fun onShow(args: Bundle?, showFlags: Int) {
            super.onShow(args, showFlags)
            texts.clear()
            main.removeCallbacks(leave)
            if (ours) main.postDelayed(leave, PATIENCE_MS) else {
                // Somebody called the assistant: that is still Google's, where it is installed.
                runCatching { startAssistantActivity(Intent(Intent.ACTION_VOICE_COMMAND).setPackage("com.google.android.googlequicksearchbox").addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
                main.postDelayed(leave, 300)
            }
        }
        override fun onHandleAssist(state: VoiceInteractionSession.AssistState) {
            val deliver = recipient ?: return
            val structure = state.assistStructure ?: return
            Thread {
                val found = Crashes.guard("screen", emptyList()) { ScreenReader.texts(structure) }
                main.post {
                    if (deliver !== recipient || deliver !== ScreenReader.waiting) return@post
                    texts += found
                    deliver(texts.toList())
                    main.removeCallbacks(leave); main.postDelayed(leave, 150)
                }
            }.start()
        }
        override fun onHide() {
            super.onHide()
            main.removeCallbacks(leave)
            texts.clear()
            if (ScreenReader.waiting === recipient) ScreenReader.waiting = null
            recipient = null
        }
    }
    private companion object { const val PATIENCE_MS = 2_000L }
}

/** The switch for [ScreenReader], and the way to where Android has the assistant chosen. */
@Composable
internal fun ScreenRows() {
    val context = LocalContext.current
    var on by remember { mutableStateOf(ScreenReader.wanted(context)) }
    var works by remember { mutableStateOf(ScreenReader.works(context)) }
    // Coming back from Android's settings.
    val life = androidx.lifecycle.compose.LocalLifecycleOwner.current.lifecycle
    DisposableEffect(life) {
        val watch = androidx.lifecycle.LifecycleEventObserver { _, event ->
            if (event == androidx.lifecycle.Lifecycle.Event.ON_RESUME) works = ScreenReader.works(context)
        }
        life.addObserver(watch)
        onDispose { life.removeObserver(watch) }
    }
    fun choose() { runCatching { context.startActivity(Intent(Settings.ACTION_VOICE_INPUT_SETTINGS)) } }
    Toggle(stringResource(R.string.own_screen), stringResource(R.string.own_screen_detail), on, noteLines = Int.MAX_VALUE) {
        on = it; ScreenReader.want(context, it)
        works = ScreenReader.works(context)
        if (it && !works) choose()
    }
    if (on && !works) { Rule(); Entry(stringResource(R.string.own_screen_choose), stringResource(R.string.own_screen_choose_detail), action = ::choose, noteLines = Int.MAX_VALUE) }
}
