package ly.anoma.hex.own

import android.content.Context
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import kotlinx.coroutines.delay
import ly.anoma.hex.R
import ly.anoma.hex.keyboard.KeyColor
import ly.anoma.hex.label
import ly.anoma.hex.speech.DictationLanguage
import ly.anoma.hex.speech.SoundSet
import ly.anoma.hex.speech.SpeechPreferences
import ly.anoma.hex.speech.Spoken
import ly.anoma.hex.speech.Style
import ly.anoma.hex.speech.WordReplacement
import ly.anoma.hex.keyboard.HardwareShortcut
import ly.anoma.hex.keyboard.HoldDelay
import ly.anoma.hex.keyboard.HoldSpace
import ly.anoma.hex.keyboard.KeyboardHeight
import ly.anoma.hex.typing.TypingPreferences
import ly.anoma.hex.words.WordsLists
import ly.anoma.hex.words.WordsMerged
import ly.anoma.hex.words.WordsStore
import ly.anoma.hex.words.WordsSummary

/** What [CopyService] read on the original Hex's settings pages, by the names those pages show. */
internal class Found(val switches: Map<String, Boolean>, val values: Map<String, String>, val vocabulary: List<String>,
                     val replacements: List<WordReplacement>, val signature: String)

/** Settings › Copy from Hex: takes over the settings of the original Hex on this phone. Android keeps an app's settings
 * from every other app, so [CopyService] reads them off its pages. Each switch here then takes the state its namesake
 * had: Settings steps through its own pages, and [Take] in every switch does the rest, so new switches need no list. */
internal object Copy {
    enum class Phase { Idle, Reading, Applying, Done, Failed }

    val apps = listOf("ly.anoma.hex", "ly.anoma.hex.preview")

    var phase by mutableStateOf(Phase.Idle)
    /** How many settings were taken, and the names this Hex has no place for. */
    var taken by mutableIntStateOf(0)
    var missing by mutableStateOf(emptyList<String>())
    private var switches by mutableStateOf(emptyMap<String, Boolean>())
    private var changedAt = 0L

    /** The original Hex on this phone, or null. */
    fun original(context: Context) = apps.firstOrNull { context.packageManager.getLaunchIntentForPackage(it) != null }

    /** Sets what isn't a switch, then opens each page of switches in turn and waits until nothing on it changes. */
    suspend fun apply(context: Context, found: Found, pages: List<() -> Unit>) {
        phase = Phase.Applying
        val lost = choices(context, found.values)
        val speech = SpeechPreferences(context)
        val words = WordsStore(context)
        val before = words.lists()
        val heard = found.replacements.map { it.heard.lowercase() }.toSet()
        val after = WordsLists((before.terms + found.vocabulary).filter { it.isNotBlank() }.distinct(),
            before.replacements.filter { it.heard.lowercase() !in heard } + found.replacements)
        if (after != before) words.add(before, WordsMerged(after, WordsSummary(), emptyList(), emptyList()), turnOn = false)
        if (found.signature.isNotEmpty()) speech.signatureText = found.signature
        switches = found.switches
        for (open in pages) {
            open()
            changedAt = System.currentTimeMillis()
            while (System.currentTimeMillis() - changedAt < 700) delay(50)
        }
        missing = lost + switches.keys
        taken = found.switches.size + found.values.size - missing.size
        switches = emptyMap()
        phase = Phase.Done
    }

    /** In every switch: takes the state its namesake had. */
    @Composable
    fun Take(title: String, on: Boolean, enabled: Boolean, change: (Boolean) -> Unit) {
        val wanted = switches[title] ?: return
        LaunchedEffect(title, wanted, enabled) {
            if (!enabled) return@LaunchedEffect
            changedAt = System.currentTimeMillis()
            if (wanted != on) change(wanted)
            switches = switches - title
        }
    }

    /** The rows that open a list of choices, by the choice they show. Returns the ones this Hex doesn't have. */
    private fun choices(context: Context, values: Map<String, String>): List<String> {
        val speech = SpeechPreferences(context)
        val typing = TypingPreferences(context)
        fun <T> List<T>.named(value: String, label: (T) -> Int) = firstOrNull { context.getString(label(it)) == value }
        val automatic = context.getString(R.string.settings_automatic)
        fun number(value: String) = value.filter(Char::isDigit).toIntOrNull()
        val takes = mapOf<Int, (String) -> Any?>(
            R.string.settings_style to { v -> Style.entries.named(v) { it.label }?.also { speech.style = it } },
            R.string.settings_dictation_language to { v ->
                if (v == automatic) { speech.language = null; v }
                else DictationLanguage.entries.firstOrNull { it.label == v }?.also { speech.language = it }
            },
            R.string.dictation_sound to { v -> SoundSet.entries.named(v) { it.label }?.also { speech.soundSet = it } },
            R.string.settings_keyboard_layout to { v ->
                if (v == automatic) { typing.layout = null; v }
                else Spoken.entries.firstOrNull { it.label == v }?.also { typing.layout = it }
            },
            R.string.settings_keyboard_height to { v ->
                KeyboardHeight.entries.named(v) { it.label }?.also { typing.height = it; typing.customHeight = false }
                    ?: number(v)?.also { typing.customHeightPercent = it; typing.customHeight = true }
            },
            R.string.hold_delay to { v ->
                HoldDelay.entries.named(v) { it.label }?.also { typing.holdDelay = it }
                    ?: number(v)?.also { typing.holdDelayCustom = it; typing.holdDelay = HoldDelay.Custom }
            },
            R.string.hold_space to { v -> HoldSpace.entries.named(v) { it.label }?.also { typing.holdSpace = it } },
            R.string.key_color to { v -> KeyColor.entries.named(v) { it.label }?.also { typing.keyColor = it } },
            R.string.hardware_shortcut to { v ->
                HardwareShortcut.entries.named(v) { it.label }?.also { typing.hardwareShortcut = it }
            },
            R.string.delete_words_delay to { v -> number(v)?.also { typing.deleteWordsDelay = it } },
            R.string.delete_words_speedup to { v -> number(v)?.also { typing.deleteWordsSpeedup = it } },
            R.string.key_click_volume to { v -> number(v)?.also { typing.keyClickPercent = it } },
            R.string.key_vibration to { v -> number(v)?.also { typing.keyVibrationPercent = it } },
        ).mapKeys { context.getString(it.key) }
        return values.filter { (title, value) -> takes[title]?.invoke(value) == null }.keys.toList()
    }

    /** The titles whose value [CopyService] keeps. */
    fun titles(context: Context) = listOf(R.string.settings_style, R.string.settings_dictation_language, R.string.dictation_sound,
        R.string.settings_keyboard_layout, R.string.settings_keyboard_height, R.string.hold_delay, R.string.hold_space,
        R.string.key_color, R.string.hardware_shortcut).map(context::getString).toSet()

    /** The sliders on those pages, by the name TalkBack reads. */
    fun sliders(context: Context) = listOf(R.string.delete_words_delay, R.string.delete_words_speedup,
        R.string.key_click_volume, R.string.key_vibration).map(context::getString).toSet()

    /** What was read, until Settings takes it. */
    var found by mutableStateOf<Found?>(null)
}
