package ly.anoma.hex.own

import android.content.Context
import ly.anoma.hex.keyboard.CursorRuler
import ly.anoma.hex.keyboard.CustomHeight
import ly.anoma.hex.keyboard.HardwareShortcut
import ly.anoma.hex.keyboard.HeldDeleteWords
import ly.anoma.hex.keyboard.HintShape
import ly.anoma.hex.keyboard.HintColor
import ly.anoma.hex.keyboard.HintMotion
import ly.anoma.hex.keyboard.HintLook
import ly.anoma.hex.keyboard.FloatingLook
import ly.anoma.hex.keyboard.IdleBubbleLook
import ly.anoma.hex.keyboard.HoldDelay
import ly.anoma.hex.keyboard.HoldSpace
import ly.anoma.hex.keyboard.KeyClick
import ly.anoma.hex.keyboard.KeyColor
import ly.anoma.hex.keyboard.KeyVibration
import ly.anoma.hex.keyboard.KeyboardHeight
import ly.anoma.hex.keyboard.Tap
import ly.anoma.hex.keyboard.TrackScale
import ly.anoma.hex.keyboard.StripText
import ly.anoma.hex.keyboard.StripFit
import ly.anoma.hex.speech.DictationLanguage
import ly.anoma.hex.speech.Signature
import ly.anoma.hex.speech.SoundCue
import ly.anoma.hex.speech.SoundSet
import ly.anoma.hex.speech.SpeechPreferences
import ly.anoma.hex.speech.Spoken
import ly.anoma.hex.speech.Style
import ly.anoma.hex.speech.VocabularySpelling
import ly.anoma.hex.typing.TypingPreferences

/** What a setting takes. [stored] turns a value from a file into what the preference holds, or says why it can't. */
internal sealed class Takes {
    class Refused(why: String) : Exception(why)
    abstract val says: String
    abstract fun stored(value: Any): Any?
    /** What the preference holds, as it is written in a file. */
    open fun shown(stored: Any?): String = Toml.write(stored)

    data object Flag : Takes() {
        override val says = "true or false"
        override fun stored(value: Any) = value as? Boolean ?: throw Refused("needs true or false")
    }
    class Number(val range: IntRange, val unit: String) : Takes() {
        override val says = "${range.first} to ${range.last}" + if (unit.isEmpty()) "" else " $unit"
        override fun stored(value: Any): Any {
            val whole = value as? Long ?: throw Refused("needs a whole number, $says")
            if (whole < range.first || whole > range.last) throw Refused("$whole is outside $says")
            return whole.toInt()
        }
    }
    /** Names and what is stored for each. null takes the preference out, for what is the usual by being absent. [byHand] names
     * what may be stored too but a file can't choose. */
    class Choice(val values: Map<String, Any?>, val byHand: Map<Any, String> = emptyMap()) : Takes() {
        override val says = "one of " + values.keys.joinToString(", ") { "\"$it\"" }
        override fun stored(value: Any): Any? {
            if (value !is String) throw Refused("needs $says")
            if (value !in values) throw Refused("\"$value\" isn’t ${if (values.size > 24) "a name h4x knows" + near(value, values.keys) else says}")
            return values[value]
        }
        override fun shown(stored: Any?) = Toml.write(values.entries.firstOrNull { it.value == stored }?.key ?: byHand[stored] ?: stored ?: "automatic")
    }
    /** A bar's tools: those named are shown, in this order, and the others hidden. */
    class Order(val names: Map<String, String>, private val retired: Set<String> = emptySet()) : Takes() {
        override val says = "a list, in order, of " + names.keys.joinToString(", ") { "\"$it\"" } + ". What is left out is hidden"
        override fun stored(value: Any): Any {
            val list = (value as? List<*>)?.map { it as String }?.filterNot { it in retired } ?: throw Refused("needs a list, such as [\"${names.keys.first()}\"]")
            list.firstOrNull { it !in names }?.let { throw Refused("\"$it\" isn’t one of ${names.keys.joinToString(", ")}") }
            if (list.toSet().size != list.size) throw Refused("names a tool twice")
            return (list.map(names::getValue) + names.filterKeys { it !in list }.values.map { "-$it" }).joinToString(",")
        }
        override fun shown(stored: Any?): String {
            val plain = names.entries.associate { (name, tool) -> tool to name }
            return Toml.write(stored?.toString().orEmpty().split(',').filter { !it.startsWith("-") }.mapNotNull(plain::get))
        }
    }
    /** Somebody's own words: never written into a guide. */
    class Own(override val says: String, val write: (Any?) -> String, val check: (Any) -> Any) : Takes() {
        override fun stored(value: Any) = check(value)
        override fun shown(stored: Any?) = write(stored)
    }
}

/**
 * One setting a file can change: its [path] there and its preference, [key] in [file], which every other part of the app reads.
 * [usual] is what the preference counts as while it is absent. [now] is for the few whose usual value depends on others, and
 * [writes] for a choice kept in more than one preference.
 */
internal class Setting(val path: String, val file: String, val key: String, val takes: Takes, val usual: Any?, val note: String = "",
                       val now: ((Context) -> Any?)? = null, val writes: ((Any?) -> Map<String, Any?>)? = null) {
    fun current(context: Context): Any? = if (now != null) now.invoke(context) else {
        val all = context.getSharedPreferences(file, Context.MODE_PRIVATE).all
        if (key in all) all[key] else usual
    }
    fun change(stored: Any?): Map<String, Any?> = writes?.invoke(stored) ?: mapOf(key to stored)
}

/** The nearest of [names] to something mistyped, as a question, or nothing. */
internal fun near(name: String, names: Collection<String>): String {
    fun apart(a: String, b: String): Int {
        var old = IntArray(b.length + 1) { it }
        for (i in 1..a.length) {
            val next = IntArray(b.length + 1); next[0] = i
            for (j in 1..b.length) next[j] = minOf(old[j] + 1, next[j - 1] + 1, old[j - 1] + if (a[i - 1] == b[j - 1]) 0 else 1)
            old = next
        }
        return old[b.length]
    }
    // The right name under another heading is the likeliest slip.
    val last = name.substringAfterLast('.')
    val best = names.firstOrNull { it.substringAfterLast('.') == last }
        ?: names.minByOrNull { apart(name, it) }?.takeIf { apart(name, it) <= maxOf(2, name.length / 4) }
    return if (best == null) "" else ". Did you mean \"$best\"?"
}

/** Every setting a file can change. The one list that import, its checks, its preview and the guide for agents are made from. */
internal object SettingsSchema {
    /** The only version so far. A file for a later one is refused; new settings don't make a new version, other meanings would. */
    const val FORMAT = 1L
    const val PRESET = "press.preset"
    private const val TYPING = "typing"; private const val OWN = "own.typing"; private const val LOOK = KeyLook.FILE
    private const val MOVES = "own.moves"; private const val SPEECH = "speech"

    /** What only a person may turn on, by hand, and why. */
    val byHand = listOf(
        "Private typing, clipboard history, local analytics and usage stats (including word history)" to "they decide what is kept",
        "Dictation’s words in the field, live words at the cursor and names from screenshots" to "they read what is on your screen",
        "Android’s spell checker and h4x as Android’s spell checker, speech service or voice keyboard" to "they connect h4x to other apps or to Android",
        "Word replacements" to "they come in a words file (.hexwords), opened in Vocabulary and replacements",
        "Vocabulary packs" to "they are picked in Vocabulary and replacements",
        "Annotation screen video at start" to "it chooses whether a new explicitly started screen annotation includes a continuous local movie; the person changes it in Recorders",
        "Annotation microphone at start" to "it chooses whether a new explicitly started screen annotation includes voice; the person changes it in Recorders",
        "Temporary annotation upload access and automatic sharing" to "the device enrolls with a private credential and the person chooses whether completed screen annotations are uploaded as fixed 24-hour public links, in Recording controls or annotation settings",
        "Dictation processing modes, app rules and transformation instructions" to "they contain personal prompts, not reusable switches",
        "Thumb practice and profiles, your dictionary and imported words, rewriting samples, a background photo and single sounds" to "they are your data, not switches",
    )

    /** Settings that became part of another one. */
    val moved = mapOf("look.smart_font" to "look.font")

    /** "ExtraShort" is written "extra_short". */
    private fun plain(name: String) = name.replace(Regex("([a-z0-9])([A-Z])"), "$1_$2").lowercase(java.util.Locale.ROOT)
    private inline fun <reified E : Enum<E>> named() = Takes.Choice(enumValues<E>().associate { plain(it.name) to it.name })
    private inline fun <reified E : Enum<E>> numbered() = Takes.Choice(enumValues<E>().associate { plain(it.name) to it.ordinal })
    private fun options(vararg names: String) = Takes.Choice(names.withIndex().associate { (at, name) -> name to at })
    private fun percent(range: IntRange) = Takes.Number(range, "percent")
    private fun millis(range: IntRange) = Takes.Number(range, "milliseconds")

    @Volatile private var made: List<Setting>? = null
    fun all(context: Context): List<Setting> = made ?: build(context.applicationContext ?: context).also { list ->
        check(list.map { it.path }.toSet().size == list.size)
        made = list
    }

    private fun build(c: Context): List<Setting> = buildList {
        fun flag(path: String, file: String, key: String, usual: Boolean, note: String = "") = add(Setting(path, file, key, Takes.Flag, usual, note))
        fun number(path: String, file: String, key: String, takes: Takes.Number, usual: Int, note: String = "") = add(Setting(path, file, key, takes, usual, note))
        fun choice(path: String, file: String, key: String, takes: Takes.Choice, usual: Any?, note: String = "", now: ((Context) -> Any?)? = null) =
            add(Setting(path, file, key, takes, usual, note, now))

        // Keyboard
        choice("keyboard.layout", TYPING, "layout", Takes.Choice(mapOf<String, Any?>("automatic" to null) + Spoken.entries.associate { it.layoutCode to it.layoutCode }), null,
            "Letter layout; choices without a typing model are literal or local script composition (Telex, basic Kana); ar and ko also need arabic_layout or korean_layout")
        choice("keyboard.second_language", OWN, "second", Takes.Choice(mapOf<String, Any?>("automatic" to null, "none" to "none") + TwoLanguages.all.associateWith { it }), null, "Typed on the same keys")
        choice("keyboard.height", TYPING, TypingPreferences.HEIGHT, Takes.Choice(KeyboardHeight.entries.associate { it.key to it.key }), KeyboardHeight.Normal.key)
        flag("keyboard.custom_height", TYPING, TypingPreferences.CUSTOM_HEIGHT, false, "Uses custom_height_percent in place of height")
        add(Setting("keyboard.custom_height_percent", TYPING, TypingPreferences.CUSTOM_HEIGHT_PERCENT, percent(CustomHeight.MIN..CustomHeight.MAX), 100, now = { TypingPreferences(it).customHeightPercent }))
        flag("keyboard.number_row", TYPING, TypingPreferences.NUMBER_ROW, false)
        flag("keyboard.letter_symbols", TYPING, "letterSymbols", true, "Hold a letter for its symbol")
        flag("keyboard.local_currency", TYPING, TypingPreferences.LOCAL_CURRENCY, true)
        flag("keyboard.split_unfolded", TYPING, TypingPreferences.SPLIT_UNFOLDED, false, "Two halves on an unfolded phone or tablet")
        flag("keyboard.swiftkey_layout", TYPING, TypingPreferences.SWIFTKEY_LAYOUT, false)
        flag("keyboard.compact_german", TYPING, TypingPreferences.COMPACT_GERMAN, false)
        flag("keyboard.hungarian_qwerty", TYPING, TypingPreferences.HUNGARIAN_QWERTY, false)
        flag("keyboard.arabic_layout", TYPING, TypingPreferences.ARABIC_LAYOUT, false)
        flag("keyboard.korean_layout", TYPING, TypingPreferences.KOREAN_LAYOUT, false)
        choice("keyboard.side_key", LOOK, "sideKey", numbered<SideKey>(), SideKey.Comma.ordinal, "The key beside the space bar")
        choice("keyboard.voice_key", LOOK, "voiceKey", named<VoiceKey>(), VoiceKey.None.name)
        choice("keyboard.one_handed", LOOK, "hand", numbered<Hand>(), Hand.Both.ordinal)
        flag("keyboard.honeycomb", LOOK, "honeycomb", false, "Hexagonal keys. Turns thumb fitting and side keys off while it is on")

        // The bars over the keys
        flag("top_bar.tools", TYPING, TypingPreferences.KEYBOARD_TOOLS, true)
        add(Setting("top_bar.order", LOOK, "tools", Takes.Order(BarTool.entries.associate { plain(it.name) to it.name }, retired = setOf("walkie")), "", now = { BarTool.saved(BarTool.arranged(it)) }))
        flag("top_bar.tools_between_words", TYPING, TypingPreferences.TOOLS_BETWEEN_WORDS, false)
        flag("top_bar.clipboard_keys", TYPING, TypingPreferences.CLIPBOARD_KEYS, false)
        flag("top_bar.microphone_left", TYPING, TypingPreferences.HEX_KEY_LEFT, false)
        flag("top_bar.volume_in_menu", TYPING, TypingPreferences.VOLUME_IN_MENU, false)
        flag("top_bar.rounded_corners", LOOK, "shoulders", true)
        flag("editing_toolbar.enabled", LOOK, "editing", false)
        add(Setting("editing_toolbar.order", LOOK, "editOrder", Takes.Order(EditTool.entries.associate { plain(it.name) to it.name }), "",
            now = { context -> EditTool.order(KeyLook(context)).joinToString(",") { (tool, on) -> if (on) tool.name else "-" + tool.name } }))
        number("editing_toolbar.height", LOOK, "editHeight", percent(100..150), 100)
        flag("editing_toolbar.repeat_arrows", LOOK, "repeatArrows", true)
        choice("editing_toolbar.join", MOVES, "topJoin", numbered<TopJoin>(), TopJoin.Line.ordinal, "How it meets the bar under it, and what it does while you dictate")
        flag("voice_bar.from_menu", TYPING, TypingPreferences.VOICE_BAR_FROM_MENU, false)
        flag("voice_bar.open_first", TYPING, TypingPreferences.VOICE_BAR_FIRST, false, "Needs from_menu")
        flag("voice_bar.editing_toolbar", TYPING, TypingPreferences.VOICE_BAR_EDITING, false)
        flag("voice_bar.tools", TYPING, TypingPreferences.VOICE_BAR_TOOLS, true)
        flag("voice_bar.suggestions", TYPING, TypingPreferences.VOICE_BAR_WORDS, false)

        // Typing
        flag("typing.autocorrect", TYPING, "autocorrect", true)
        flag("typing.check_sentence", OWN, "wholeSentence", true, "Corrects the sentence once more at its end")
        flag("typing.mark_corrections", OWN, "underlineFixes", true)
        flag("typing.auto_capitals", TYPING, "autoCapitalize", true)
        flag("typing.marks_join_word", TYPING, TypingPreferences.MARKS_TAKE_FIX_SPACE, true, "Takes the space before a comma or period away")
        flag("typing.space_after_marks", TYPING, TypingPreferences.MARKS_KEEP_SPACE, true)
        flag("typing.closing_quote_joins_word", TYPING, TypingPreferences.CLOSING_QUOTE_TAKES_SPACE, true)
        flag("typing.smart_quotes", TYPING, TypingPreferences.SMART_QUOTES, false)
        flag("accuracy.spatial", TYPING, "spatial", true, "Reads where each tap landed. The others here need it")
        flag("accuracy.adaptive_touch", TYPING, TypingPreferences.ADAPTIVE_TOUCH, true)
        add(Setting("accuracy.improve_fit", TYPING, TypingPreferences.IMPROVE_FIT, Takes.Flag, true, "Needs a practiced thumb profile", now = { TypingPreferences(it).improveFit }))
        flag("accuracy.looser_fast_taps", TYPING, TypingPreferences.FAST_TAPS, false)
        flag("accuracy.letters_as_spaces", TYPING, TypingPreferences.LETTER_SPACES, false)
        flag("accuracy.shifted_words", TYPING, TypingPreferences.SHIFTED_WORDS, false)
        flag("learning.how_you_write", OWN, "habits", true)
        flag("learning.new_words", TYPING, TypingPreferences.LEARN_WORDS, true)
        flag("suggestions.swear_words", TYPING, TypingPreferences.SUGGEST_SWEAR_WORDS, false)
        flag("suggestions.expanded_chooser", TYPING, TypingPreferences.EXPANDED_SUGGESTIONS, false)
        number("suggestions.text_size", LOOK, "suggestionSize", percent(StripText.SIZES), StripText.DEFAULT_SIZE, "Height is capped to the existing strip")
        number("suggestions.text_spacing", LOOK, "suggestionPadding", Takes.Number(StripText.GAPS,"dp"), StripText.PADDING, "Padding on each side")
        choice("suggestions.long_words", LOOK, "suggestionFit", named<StripFit>(), StripFit.Shrink.name)
        number("suggestions.smallest_text", LOOK, "suggestionSmallest", percent(StripText.SMALLEST), StripText.DEFAULT_SMALLEST, "Used by modes that shrink text")
        number("suggestions.narrowest_letters", LOOK, "suggestionNarrowest", percent(StripText.NARROWEST), StripText.DEFAULT_NARROWEST, "Used by modes that narrow text")
        flag("suggestions.emoji", TYPING, TypingPreferences.EMOJI_SUGGESTIONS, true)
        flag("suggestions.emoji_search", TYPING, TypingPreferences.EMOJI_SEARCH, true)
        flag("suggestions.emoji_favourites", TYPING, TypingPreferences.EMOJI_FAVOURITES, false)
        flag("suggestions.copied_text", TYPING, TypingPreferences.OFFER_COPIED, true, "Needs clipboard history")
        flag("suggestions.password_manager", TYPING, TypingPreferences.PASSWORD_MANAGER_SUGGESTIONS, true, "Inline chips require Android 11; older devices use system autofill")
        flag("suggestions.next_key", TYPING, TypingPreferences.NEXT_KEY, false, "Marks the letter that nearly always comes next")
        choice("suggestions.next_key_shape", TYPING, TypingPreferences.NEXT_KEY_SHAPE, named<HintShape>(), HintShape.Outline.name, "Visual cue only; needs next_key")
        choice("suggestions.next_key_color", TYPING, TypingPreferences.NEXT_KEY_COLOR, named<HintColor>(), HintColor.Accent.name, "Adaptive contrast; needs next_key")
        choice("suggestions.next_key_motion", TYPING, TypingPreferences.NEXT_KEY_MOTION, named<HintMotion>(), HintMotion.Expand.name, "One entrance; Android motion and power policy still applies")
        number("suggestions.next_key_strength", TYPING, TypingPreferences.NEXT_KEY_STRENGTH, percent(HintLook.STRENGTH), HintLook.DEFAULT_STRENGTH, "Visual emphasis only")
        flag("suggestions.prediction_model", OWN, "usePredictionModel", true, "Uses the downloaded model when it is there")
        add(Setting("ghost_text.enabled", MOVES, "phrases", Takes.Flag, true, now = { Moves.of(it).phrases }, writes = { mapOf("phrases" to it, "phraseCursor" to null) }))
        choice("ghost_text.source", MOVES, "phraseModel", options("built_in", "lfm", "nano", "classic"), 0)
        number("ghost_text.words", MOVES, "phraseLength", Takes.Number(2..5, ""), 3)
        choice("ghost_text.confidence", MOVES, "phraseThreshold", options("often", "balanced", "only_likely"), 1)
        number("ghost_text.delay", MOVES, "phrasePause", millis(20..600), 50)
        number("ghost_text.opacity", MOVES, "cursorOpacity", percent(35..85), 60)
        flag("ghost_text.make_room", MOVES, "phraseCompose", true)
        flag("ghost_text.at_rest", MOVES, "idlePredictions", true)
        flag("ghost_text.sentence_starts", MOVES, "sentenceStarts", true)
        flag("ghost_text.space_accepts", MOVES, "acceptSpace", true)
        flag("ghost_text.space_hint", MOVES, "spaceHint", true)
        flag("gestures.swipe_typing", TYPING, "swipe", true)
        flag("gestures.delete_swiped_letters", TYPING, TypingPreferences.SWIPE_DELETE_LETTERS, false)
        flag("gestures.hold_delete_words", TYPING, TypingPreferences.DELETE_WORDS, false)
        number("gestures.hold_delete_delay", TYPING, TypingPreferences.DELETE_WORDS_DELAY, millis(HeldDeleteWords.DELAY_MIN..HeldDeleteWords.DELAY_MAX), HeldDeleteWords.FIRST_GAP)
        number("gestures.hold_delete_speedup", TYPING, TypingPreferences.DELETE_WORDS_SPEEDUP, percent(HeldDeleteWords.SPEEDUP_MIN..HeldDeleteWords.SPEEDUP_MAX), HeldDeleteWords.SPEEDUP)
        flag("gestures.swipe_clear", TYPING, TypingPreferences.SWIPE_CLEAR, false, "Swipe up on Delete to preview clearing an entire field; release to confirm")
        flag("gestures.slide_delete", TYPING, TypingPreferences.SLIDE_DELETE, false, "Slide away from Delete to mark text, lift to delete it")
        flag("gestures.word_snap", TYPING, TypingPreferences.SLIDE_WORD_SNAP, true, "Select a whole Latin word per mark; turn off for the precise character ruler")
        number("gestures.slide_delete_step", TYPING, TypingPreferences.SLIDE_DELETE_STEP, Takes.Number(TrackScale.MIN..TrackScale.MAX, "dp"), TrackScale.DEFAULT, "How far the finger goes for one letter")
        flag("gestures.cursor_nub", TYPING, TypingPreferences.CURSOR_NUB, false, "Optional G/H/B cursor nub: pause then nudge, available on ordinary joined letter layouts")
        flag("gestures.cursor_ruler", TYPING, TypingPreferences.CURSOR_RULER, false, "Shows a ruler while the cursor follows the space bar")
        number("gestures.cursor_ruler_step", TYPING, TypingPreferences.CURSOR_RULER_STEP, Takes.Number(CursorRuler.MIN..CursorRuler.MAX, "dp"), CursorRuler.DEFAULT, "How far the finger goes for one character")
        choice("gestures.hold_delay", TYPING, TypingPreferences.HOLD_DELAY, Takes.Choice(HoldDelay.entries.associate { it.key to it.key }), HoldDelay.Default.key)
        number("gestures.hold_delay_custom", TYPING, TypingPreferences.HOLD_DELAY_CUSTOM, millis(HoldDelay.CUSTOM_MIN..HoldDelay.CUSTOM_MAX), HoldDelay.Custom.millis.toInt(), "Needs hold_delay = \"custom\"")
        choice("gestures.hold_space", TYPING, TypingPreferences.HOLD_SPACE, Takes.Choice(HoldSpace.entries.associate { it.key to it.key }), HoldSpace.Languages.key, now = { TypingPreferences(it).holdSpace.key })
        flag("hardware_keyboard.enabled", TYPING, TypingPreferences.HARDWARE_KEYBOARD, false)
        choice("hardware_keyboard.shortcut", TYPING, TypingPreferences.HARDWARE_SHORTCUT, Takes.Choice(HardwareShortcut.entries.associate { plain(it.key) to it.key }), HardwareShortcut.CtrlSpace.key)
        flag("hardware_keyboard.keep_keys", MOVES, "fullKeys", false, "Shows the whole keyboard beside a physical one")
        flag("hardware_keyboard.hold_to_talk", TYPING, TypingPreferences.HARDWARE_SHORTCUT_HOLD, false)

        choice("recorder.style", RecorderLook.FILE, "style", named<RecorderStyle>(), RecorderStyle.Classic.name)
        number("recorder.compact_width", RecorderLook.FILE, "width", Takes.Number(RecorderLook.WIDTH, "dp"), RecorderLook.DEFAULT)
        number("recorder.opacity", RecorderLook.FILE, "opacity", percent(RecorderLook.OPACITY), 100)
        choice("anywhere.menu_style", AnywhereLook.FILE, "menuStyle", named<AnywhereMenuStyle>(), AnywhereMenuStyle.Bloom.name)
        choice("anywhere.motion_style", AnywhereLook.FILE, "motionStyle", named<AnywhereMotionStyle>(), AnywhereMotionStyle.Expressive.name)
        choice("anywhere.close_motion", AnywhereLook.FILE, "closeMotion", named<AnywhereMotionOverride>(), AnywhereMotionOverride.Follow.name)
        choice("anywhere.select_motion", AnywhereLook.FILE, "selectMotion", named<AnywhereMotionOverride>(), AnywhereMotionOverride.Follow.name)
        choice("anywhere.morph_style", AnywhereLook.FILE, "morphStyle", named<AnywhereMorphStyle>(), AnywhereMorphStyle.Follow.name)
        choice("anywhere.hold_style", AnywhereLook.FILE, "holdStyle", named<AnywhereHoldStyle>(), AnywhereHoldStyle.Move.name, "Move-first holds move the closed bubble; hold-select is available from the open menu")
        number("anywhere.size", AnywhereLook.FILE, "size", percent(AnywhereLook.SIZE), AnywhereLook.DEFAULT)
        number("anywhere.opacity", AnywhereLook.FILE, "opacity", percent(AnywhereLook.OPACITY), 100)
        flag("anywhere.tiny_idle", AnywhereLook.FILE, "tinyIdle", false)
        number("anywhere.idle_size", AnywhereLook.FILE, "idleSize", percent(IdleBubbleLook.SIZE), IdleBubbleLook.DEFAULT_SIZE, "Visual scale only; the touch target stays the same")
        number("anywhere.idle_seconds", AnywhereLook.FILE, "idleSeconds", Takes.Number(IdleBubbleLook.SECONDS,"seconds"), IdleBubbleLook.DEFAULT_SECONDS)
        add(Setting("anywhere.shortcuts", AnywhereLook.FILE, "shortcuts", Takes.Order(AnywhereAction.recorders.associate { plain(it.name) to it.name }, setOf("keyboard")), "", "Old keyboard shortcut is ignored; if no supported shortcuts remain, the four defaults are restored. Settings is always shown and is not a recording shortcut", now = { AnywhereLook(it).shortcuts.joinToString(",") { action -> action.name } }))

        // Looks
        choice("look.theme", "own.theme", "id", Takes.Choice(Themes.plain(c).associate { it.id to it.id }), GoogleThemes.PHONE)
        choice("look.shade", "own.theme", "shade", numbered<Shade>(), Shade.Automatic.ordinal)
        choice("look.font", LOOK, "font", named<KeyFont>(), KeyFont.Google.name, "The smart ones, such as geist_everything, also mark up what is dictated on h4x’s home. Public Sans, Open Runde and Cal Sans Text UI are licensed optional downloads; their saved choices use the bundled default font until installed. No Apple system font is included", now = { KeyLook(it).font.name })
        number("look.font_weight", LOOK, "weight", Takes.Number(KeyLook.WEIGHTS, ""), KeyLook.REGULAR, "400 is regular, 700 bold. A font without it uses its nearest")
        number("look.letter_size", LOOK, "letters", percent(KeyLook.SIZES), 100)
        choice("look.icons", LOOK, "icons", named<Icons>(), Icons.Google.name, now = { KeyLook(it).icons.name })
        flag("look.key_borders", LOOK, "borders", true)
        flag("look.round_action_keys", LOOK, "round", true)
        choice("look.key_shape", LOOK, "silhouette", named<Silhouette>(), Silhouette.Classic.name)
        number("look.key_corners", LOOK, "corners", percent(KeyLook.SHARES), KeyLook.CORNERS, "For the classic shape")
        choice("look.key_finish", LOOK, "depth", numbered<Depth>(), Depth.Flat.ordinal)
        flag("look.space_shows_language", LOOK, "spaceName", true)
        choice("look.background", LOOK, "ground", Takes.Choice(mapOf("plain" to Ground.Plain.ordinal, "gradient" to Ground.Gradient.ordinal), mapOf(Ground.Photo.ordinal to "photo")), Ground.Plain.ordinal)
        choice("look.phone_palette", LOOK, "phonePalette", named<PhonePalette>(), PhonePalette.Off.name, "Keyboard-local palette only; explicit key colours still win")
        choice("look.knob_palette", LOOK, "knobPalette", named<KnobPalette>(), KnobPalette.Off.name, "Optional keyboard-local mechanical look; other settings retained")
        flag("look.phone_uniform_caps", LOOK, "phoneUniformCaps", false)
        flag("look.phone_custom_finish", LOOK, "phoneCustomFinish", false, "Uses saved corners, depth and strength within uniform caps")
        flag("look.phone_icons", LOOK, "phoneIcons", false, "Independent original rounded icon set; keeps the selected key shape and palette")
        flag("look.phone_compact_row", LOOK, "phoneCompactRow", false, "Standard plain letters only; preserves dedicated voice and punctuation keys, split, secure and address fields")
        flag("look.phone_equal_slots", LOOK, "phoneEqualSlots", false)
        flag("look.phone_corner_language", LOOK, "phoneCornerLanguage", false, "Does not override Space shows language or translation")
        flag("look.phone_rounded_top", LOOK, "phoneRoundedTop", false)
        flag("look.phone_emoji_search_first", LOOK, "phoneEmojiSearchFirst", false)
        choice("look.typing_buddy", LOOK, "typingBuddy", named<TypingBuddy>(), TypingBuddy.Off.name, "Decorative reactions only; off in protected fields")
        flag("look.buddy_microphone", LOOK, "buddyMicrophone", false, "Use the selected companion on the existing dictation button instead of a separate perch")
        flag("look.buddy_microphone_motion", LOOK, "buddyMicrophoneMotion", true, "Animate the microphone companion only; follows system motion and power policy")
        flag("look.buddy_typing_effects", LOOK, "buddyTypingEffects", true, "Keep the companion visible without reactions to key presses; independent of microphone mode")
        choice("look.background_scene", LOOK, "backgroundScene", named<BackgroundScene>(), BackgroundScene.Off.name)
        number("look.scene_speed", LOOK, "sceneSpeed", percent(25..200), 100)
        number("look.scene_strength", LOOK, "sceneStrength", percent(0..100), 75)
        flag("look.scene_paused", LOOK, "scenePaused", false)
        flag("look.scene_through_keys", LOOK, "sceneThroughKeys", true)
        number("look.gradient", LOOK, "gradient", percent(0..65), 32)
        number("look.photo_fade", LOOK, "veil", percent(KeyLook.VEILS), 45, "For a photo chosen by hand; minimum effective fade when photo contrast is on")
        flag("look.photo_contrast", LOOK, "photoContrast", false, "Only for a selected photo; locally improves readability without changing the saved fade")
        flag("look.color_action_key", TYPING, TypingPreferences.KEY_COLORS, false)
        choice("look.key_color", TYPING, TypingPreferences.KEY_COLOR, Takes.Choice(KeyColor.entries.associate { it.key to it.key }), KeyColor.Automatic.key, "Needs color_action_key")
        for (shape in Silhouette.entries) number("look.shape_detail." + plain(shape.name), LOOK, "cut.$shape", percent(KeyLook.SHARES), if (shape == Silhouette.Capsule) 100 else 50)
        for (finish in Depth.entries) number("look.finish_strength." + plain(finish.name), LOOK, "finish.$finish", percent(KeyLook.SHARES), if (finish == Depth.Flat) 0 else 50)

        // Movement
        flag("press.popups", TYPING, "popups", true)
        choice("press.popup", MOVES, "popup", named<Motion>(), Motion.Rise.name)
        number("press.speed", MOVES, "speed", percent(Moves.SPEEDS), 100)
        number("press.strength", MOVES, "strength", percent(Moves.STRENGTHS), 100)
        number("press.size", MOVES, "size", percent(Moves.SIZES), 100)
        number("press.stay", MOVES, "stay", millis(Moves.STAYS), 50)
        choice("press.key", MOVES, "press", numbered<Press>(), Press.Still.ordinal, "What the key itself does")
        number("press.key_strength", MOVES, "pressStrength", percent(25..150), 100)
        number("press.key_release", MOVES, "pressRelease", millis(60..400), 240)
        choice("swipe_trail.style", MOVES, "trail", numbered<Trail>(), Trail.Line.ordinal)
        number("swipe_trail.width", MOVES, "trailWidth", percent(30..200), 100)
        number("swipe_trail.length", MOVES, "trailLength", millis(100..800), 450)
        number("swipe_trail.fade", MOVES, "trailFade", millis(50..500), 200)
        choice("suggestion_motion.style", MOVES, "words", Takes.Choice(WordMove.entries.associate { (if (it == WordMove.Still) "none" else plain(it.name)) to it.name }), WordMove.Letters.name)
        number("suggestion_motion.speed", MOVES, "wordSpeed", percent(Moves.SPEEDS), 100)
        number("suggestion_motion.fade", MOVES, "wordFade", percent(10..160), 100)
        number("suggestion_motion.distance", MOVES, "wordDistance", percent(0..150), 100)
        number("suggestion_motion.stagger", MOVES, "wordStagger", percent(0..85), 50, "For cascade")
        number("suggestion_motion.zoom", MOVES, "wordZoom", percent(20..150), 100, "For zoom and stretch")
        choice("suggestion_motion.direction", MOVES, "wordDirection", options("forward", "reverse"), 0, "For slide, arc and fan")
        choice("suggestion_motion.easing", MOVES, "wordCurve", options("ease_out", "smooth", "linear"), 0)
        choice("suggestion_motion.exit", MOVES, "wordDeparture", options("match", "fade", "none"), 0)
        number("suggestion_motion.exit_time", MOVES, "wordExit", percent(25..200), 100)
        flag("suggestion_motion.move_matching_words", MOVES, "wordsGlide", true)
        number("suggestion_motion.move_time", MOVES, "wordGlideTime", millis(50..400), 170)
        flag("suggestion_motion.wait_for_pause", MOVES, "wordsWait", false)
        number("suggestion_motion.pause", MOVES, "wordPause", millis(Moves.PAUSES), Moves.PAUSE, "Needs wait_for_pause")

        // Dictation
        choice("dictation.language", SPEECH, "spoken", Takes.Choice(mapOf<String, Any?>("automatic" to null) + DictationLanguage.entries.associate { it.code to it.code }), null)
        add(Setting("dictation.listen_for_language", SPEECH, "listenForLanguage", Takes.Flag, true, "Used while language is automatic", now = { SpeechPreferences(it).listenForLanguage }))
        choice("dictation.model", "own", "model", Takes.Choice(mapOf<String, Any?>("automatic" to "") + Models.all(c).associate { it.id to it.id }), "", "Download it in the app if it isn’t there yet")
        choice("dictation.backup_model", "own", "backupModel", Takes.Choice(mapOf<String, Any?>("none" to "", "automatic" to Models.AUTOMATIC_BACKUP) + Models.all(c).associate { it.id to it.id }), "", "Optional. Only used if the primary fails, and only if a different installed model is available")
        choice("dictation.style", SPEECH, "style", named<Style>(), Style.Polished.name)
        flag("dictation.clean_up", SPEECH, "clean", true)
        flag("dictation.voice_edits", SPEECH, "voiceEdits", true)
        flag("dictation.processing", DictationProcess.FILE, "enabled", false, "Local review-only transforms take precedence over automatic spoken edits when a mode applies")
        flag("dictation.translate_spanish", SPEECH, "translation", false)
        flag("dictation.lowercase", SPEECH, "lowercase", false)
        flag("dictation.end_with_period", SPEECH, "endWithPeriod", true)
        flag("dictation.format_lists", SPEECH, "formatLists", true)
        flag("dictation.spoken_punctuation", SPEECH, "spokenPunctuation", true)
        flag("dictation.custom_vocabulary", SPEECH, "customVocabulary", false)
        add(Setting("dictation.vocabulary", SPEECH, "vocabularyTerms", Takes.Own("a list of names and terms. It replaces your list",
            { Toml.write(it?.toString().orEmpty().split('\n').filter(String::isNotEmpty)) }) { value ->
            val list = (value as? List<*>)?.map { it as String } ?: throw Takes.Refused("needs a list, such as [\"Anomaly\"]")
            val kept = VocabularySpelling.sanitize(list)
            list.firstOrNull { term -> kept.none { it == term.trim() } }?.let { throw Takes.Refused("\"${it.take(40)}\" is empty, too long or here twice") }
            kept.joinToString("\n")
        }, "", "Needs custom_vocabulary"))
        flag("dictation.learn_from_fixes", SPEECH, "learnFixes", false)
        flag("dictation.faster_english", SPEECH, "fastEnglish", false, "Used once its model is downloaded in Advanced recognition, and only with listen_for_language = false or English as the language")
        flag("dictation.pick_english_model", SPEECH, "pickModel", false)
        flag("dictation.signature", SPEECH, "signature", false)
        add(Setting("dictation.signature_text", SPEECH, "signatureText", Takes.Own("one line of text", { Toml.write(it ?: "") }) { value ->
            val line = value as? String ?: throw Takes.Refused("needs text in quotes")
            if (line.isBlank() || Signature.textProblem(line) != null) throw Takes.Refused("needs one line of at most ${Signature.MAX_CHARS} characters")
            line.trim()
        }, Signature.DEFAULT_TEXT, "Needs signature"))
        flag("dictation.signature_same_line", SPEECH, "signatureSameLine", false)
        flag("dictation.recent_languages_first", TYPING, TypingPreferences.RECENT_LANGUAGES_FIRST, false)
        choice("voice.scene", MOVES, "scene", named<Scene>(), Scene.Dots.name)
        add(Setting("voice.layout", MOVES, "slimVoice", options("standard", "compact", "expanded"), 0,
            now = { context -> Moves.of(context).let { if (it.slimVoice) 1 else if (it.expandedVoice) 2 else 0 } },
            writes = { mapOf("slimVoice" to (it == 1), "expandedVoice" to (it == 2)) }))
        flag("voice.accent_color", MOVES, "sceneAccent", false)
        number("voice.sensitivity", MOVES, "sceneGain", percent(Moves.GAINS), 100)
        number("voice.speed", MOVES, "sceneSpeed", percent(Moves.SPEEDS), 100)
        number("voice.size", MOVES, "sceneScale", percent(50..135), 100)
        number("voice.fall", MOVES, "sceneDecay", percent(35..200), 100)
        flag("voice.upside_down", MOVES, "sceneMirror", false)
        flag("voice.floating_control", MOVES, "floatingVoice", false, "Show one optional floating microphone instead of the idle bar mic; hold and drag to move")
        flag("voice.floating_tiny_idle", MOVES, "floatingTinyIdle", false)
        number("voice.floating_idle_size", MOVES, "floatingIdleSize", percent(IdleBubbleLook.SIZE), IdleBubbleLook.DEFAULT_SIZE, "Visual scale only; the touch target stays the same")
        number("voice.floating_idle_seconds", MOVES, "floatingIdleSeconds", Takes.Number(IdleBubbleLook.SECONDS,"seconds"), IdleBubbleLook.DEFAULT_SECONDS)
        choice("voice.floating_start_gesture", MOVES, "floatingStartGesture", named<FloatingStartGesture>(), FloatingStartGesture.Move.name)
        number("voice.floating_size", MOVES, "floatingSize", percent(FloatingLook.SIZE), FloatingLook.DEFAULT_SIZE, "Explicit floating body size; touch targets stay at least 48dp")
        number("voice.floating_width", MOVES, "floatingWidth", percent(FloatingLook.WIDTH), FloatingLook.DEFAULT_WIDTH, "Active floating dictation width; collapsed-bar pinch stays independent")
        number("voice.floating_rail_height", MOVES, "floatingRailHeight", Takes.Number(FloatingLook.RAIL_HEIGHT, "dp"), FloatingLook.DEFAULT_RAIL_HEIGHT, "Visual height inside independent 48dp touch targets")
        number("voice.floating_rail_text", MOVES, "floatingRailText", percent(FloatingLook.TEXT_SIZE), 100)
        choice("voice.floating_rail_shape", MOVES, "floatingRailShape", named<FloatingRailShape>(), FloatingRailShape.Capsule.name)
        flag("voice.floating_rail_transition", MOVES, "floatingRailTransition", true)
        choice("voice.floating_controls_shape", MOVES, "floatingControlShape", named<FloatingControlShape>(), FloatingControlShape.Matched.name)
        number("voice.compact_text_size", MOVES, "compactTextSize", percent(85..140), 100)
        choice("voice.compact_text_font", MOVES, "compactTextFont", named<CompactWordsFont>(), CompactWordsFont.Keyboard.name)
        choice("voice.compact_text_weight", MOVES, "compactTextWeight", named<CompactWordsWeight>(), CompactWordsWeight.Follow.name)
        choice("voice.compact_text_color", MOVES, "compactTextColor", named<CompactWordsColor>(), CompactWordsColor.Ink.name)
        number("voice.compact_text_opacity", MOVES, "compactTextOpacity", percent(70..100), 100, "Raised if needed to keep the recognized words legible")
        choice("voice.compact_text_align", MOVES, "compactTextAlign", named<CompactWordsAlign>(), CompactWordsAlign.Start.name)
        choice("voice.compact_text_motion", MOVES, "compactTextMotion", named<CompactWordsMotion>(), CompactWordsMotion.Still.name)
        number("voice.floating_opacity", MOVES, "floatingOpacity", percent(FloatingLook.OPACITY), FloatingLook.DEFAULT_OPACITY, "Floating microphone and undocked collapsed bar surface opacity; labels and icons stay opaque")
        choice("read_aloud.motion", MOVES, "readMotion", named<ReadMotion>(), ReadMotion.Glow.name)
        choice("read_aloud.shape", MOVES, "readShape", named<ReadRailShape>(), ReadRailShape.Capsule.name)
        choice("read_aloud.color", MOVES, "readColor", named<ReadColor>(), ReadColor.Accent.name)
        number("read_aloud.text_size", MOVES, "readTextSize", percent(ReadLook.TEXT_SIZE), 100)
        flag("live_text.enabled", MOVES, "liveWords", true)
        choice("live_text.style", MOVES, "liveStyle", options("rise", "fade", "float", "pop", "drift", "plain"), 0)
        choice("live_text.position", MOVES, "livePosition", options("top", "middle", "bottom"), 0)
        number("live_text.size", MOVES, "liveSize", percent(70..145), 100)
        number("live_text.speed", MOVES, "liveSpeed", percent(Moves.SPEEDS), 100)
        number("live_text.fade", MOVES, "liveFade", percent(0..200), 100)
        number("live_text.tint", MOVES, "liveTint", percent(0..100), 100)
        number("live_text.word_gap", MOVES, "liveStep", millis(0..100), 45)
        number("live_text.stay", MOVES, "liveStay", millis(0..2000), 0)
        flag("live_text.glow", MOVES, "liveGlow", true)
        number("live_text.cursor_opacity", MOVES, "liveOpacity", percent(35..85), 60, "Used by live words at the cursor, which is turned on by hand")

        // Writing
        flag("grammar.hints", OWN, "grammarHints", true)
        flag("grammar.automatic", OWN, "autoGrammar", true)
        number("grammar.pause", OWN, "grammarPause", millis(250..2000), 650)
        flag("grammar.underline", OWN, "underlines", true)
        flag("grammar.spelling", OWN, "spelling", true)
        flag("grammar.word_mix_ups", OWN, "spellingMixups", false)
        for (kind in GrammarSettings.groups.values.flatten()) GrammarSettings.key(c, kind).let { flag("grammar.check." + it.substringAfter("check.grammar_"), OWN, it, true) }
        val writers = Writer.entries.associate { plain(it.name) to it.model.name }
        flag("writing.prefer_gemini_nano", OWN, "nano", true)
        choice("writing.grammar_model", OWN, "grammarModel", Takes.Choice(mapOf<String, Any?>("automatic" to null) + writers), null)
        choice("writing.rewrite_model", OWN, "rewriteModel", Takes.Choice(mapOf<String, Any?>("automatic" to null) + writers - Writer.entries.filter { it.grammarOnly }.map { plain(it.name) }.toSet()), null)

        // Sound and touch
        choice("sounds.keys", LOOK, "sounds", named<Sounds>(), Sounds.Soft.name)
        flag("sounds.silent_keys", TYPING, TypingPreferences.SILENT_KEYS, false)
        flag("sounds.own_volume", TYPING, TypingPreferences.KEY_CLICK_VOLUME, false, "Uses volume in place of the phone’s level")
        number("sounds.volume", TYPING, TypingPreferences.KEY_CLICK_PERCENT, percent(KeyClick.MIN..KeyClick.MAX), KeyClick.DEFAULT)
        number("sounds.pitch", "own.keyAudio", "pitch", percent(65..150), 100)
        number("sounds.variation", "own.keyAudio", "variation", percent(0..15), 3)
        for (key in Pressed.entries) number("sounds.level." + key.file, "own.keyAudio", key.file, percent(0..100), 100)
        flag("sounds.dictation", SPEECH, "dictationSounds", false)
        choice("sounds.dictation_set", SPEECH, "soundSet", named<SoundSet>(), SoundSet.Classic.name)
        for (cue in SoundCue.entries) number("sounds.dictation_level." + cue.file, "own.cues", cue.file, percent(0..100), 100)
        flag("haptics.enabled", TYPING, "haptics", true)
        flag("haptics.when_hold_opens", TYPING, TypingPreferences.HOLD_CLICK, true)
        flag("haptics.while_sliding", TYPING, TypingPreferences.SLIDE_TICKS, true)
        flag("haptics.own_strength", TYPING, TypingPreferences.KEY_VIBRATION, false, "Uses strength in place of the phone’s tap")
        number("haptics.strength", TYPING, TypingPreferences.KEY_VIBRATION_PERCENT, percent(KeyVibration.MIN..KeyVibration.MAX), KeyVibration.DEFAULT)
        for (tap in Tap.entries) choice("haptics.feel." + plain(tap.name), "own.haptics", tap.name, options("default", "light", "click", "heavy", "double", "off"), 0)
        flag("app.test_keyboard_on_home", TYPING, TypingPreferences.TEST_KEYBOARD_ON_HOME, false)
        choice("app.update_dot", "own-updates", "corner", options("right", "left", "none"), 0)
    }
}
