package ly.anoma.hex.own

import android.content.Context
import android.content.SharedPreferences
import androidx.core.content.edit
import ly.anoma.hex.R

/** Which side the keys keep to for one thumb. */
internal enum class Hand { Both, Left, Right }

/** Where the emoji are on the letters: on a key of their own, or as in Gboard held on the comma. That key can also be the
 * next keyboard's, or nothing. The order is what is saved. */
internal enum class SideKey { Emoji, Switch, None, Comma }

/** Where a microphone stands among the letters: held on a key that keeps its mark, or a key of its own in that mark's place. */
internal enum class VoiceKey(val title: Int) {
    None(R.string.own_voice_none), HoldComma(R.string.own_voice_hold_comma), HoldPeriod(R.string.own_voice_hold_period),
    Comma(R.string.own_voice_comma), Period(R.string.own_voice_period)
}

/** Whose icons the keys and the top bar have: Gboard's bolder ones, Hex's own lines, or OpenCode's. */
internal enum class Icons { Google, Hex, OpenCode }

/** How a keycap stands on the keyboard. The order is what is saved. */
internal enum class Depth(val title: Int) {
    Flat(R.string.own_depth_flat), Edge(R.string.own_depth_edge), Shadow(R.string.own_depth_shadow), Outline(R.string.own_depth_outline),
    Neon(R.string.key_rim), DoubleLine(R.string.key_twin), Glass(R.string.key_glass), Arcade(R.string.key_metal)
}

/** How the keys look beyond their colours, in Gboard's terms. As it comes, every value is Gboard's look. */
internal class KeyLook(private val context: Context) {
    private val saved: SharedPreferences = context.getSharedPreferences(FILE, Context.MODE_PRIVATE)

    /** A keycap behind every letter. Without them only Enter, ?123 and the space bar are drawn, as pills. */
    var borders: Boolean
        get() = saved.getBoolean("borders", true)
        set(value) = change { putBoolean("borders", value) }
    /** Enter and ?123 fully round, as in Gboard on newer phones. */
    var round: Boolean
        get() = saved.getBoolean("round", true)
        set(value) = change { putBoolean("round", value) }
    /** The size of the letters in percent. */
    var letters: Int
        get() = saved.getInt("letters", 100).coerceIn(SIZES)
        set(value) = change { putInt("letters", value.coerceIn(SIZES)) }
    private val selectedFont get() = saved.getString("font", null).let { name -> KeyFont.entries.firstOrNull { it.name == name } }
    var font: KeyFont
        get() = selectedFont ?: earlierFont
        set(value) = change { putString("font", value.name) }
    /** Only the old, unmigrated phone-font choice still uses action rounding and the saved icon family to pick lettering. */
    val legacyFontUsesStyle get() = selectedFont == null && saved.getBoolean("phoneFont", false)
    /** How heavy the letters on the keys are; 400 is regular. Kept as chosen when another font has no such weight. */
    var weight: Int
        get() = saved.getInt("weight", REGULAR).coerceIn(WEIGHTS)
        set(value) = change { putInt("weight", value.coerceIn(WEIGHTS)) }
    /** What a label that is [usual] has in the chosen weight. All go up or down together, so what stands out still does. */
    fun weigh(usual: Int) = font.nearest(usual + weight - REGULAR)
    /** What the switch before the choice of fonts said. With Gboard's look it stood for Gboard's font. */
    private val earlierFont get() = when {
        !saved.contains("phoneFont") -> KeyFont.Google
        !saved.getBoolean("phoneFont", false) -> KeyFont.Inter
        round && icons == Icons.Google -> KeyFont.Google
        else -> KeyFont.Phone
    }
    var hand: Hand
        get() = Hand.entries[saved.getInt("hand", 0).coerceIn(Hand.entries.indices)]
        set(value) = change { putInt("hand", value.ordinal) }
    /** The keycaps' corners in percent, from square to [ROUNDEST] dp. */
    var corners: Int
        get() = saved.getInt("corners", CORNERS).coerceIn(SHARES)
        set(value) = change { putInt("corners", value.coerceIn(SHARES)) }
    /** The same in dp. */
    val corner get() = corners * ROUNDEST / 100f
    var silhouette: Silhouette
        get() = saved.getString("silhouette", null).let { name -> Silhouette.entries.find { it.name == name } } ?: Silhouette.Classic
        set(value) = change { putString("silhouette", value.name) }
    var depth: Depth
        get() = Depth.entries[saved.getInt("depth", 0).coerceIn(Depth.entries.indices)]
        set(value) = change { putInt("depth", value.ordinal) }
    /** What the keys sound like. */
    var sounds: Sounds
        get() = saved.getString("sounds", null).let { name -> Sounds.entries.firstOrNull { it.name == name } } ?: Sounds.Soft
        set(value) = saved.edit().putString("sounds", value.name).apply()
    /** Before the choice of icons there was a switch for the bold ones. */
    var icons: Icons
        get() = saved.getString("icons", null).let { name -> Icons.entries.firstOrNull { it.name == name } }
            ?: if (saved.getBoolean("solid", true)) Icons.Google else Icons.Hex
        set(value) = change { putString("icons", value.name) }
    /** The language's name on the space bar. A translation is always named there. */
    var spaceName: Boolean
        get() = saved.getBoolean("spaceName", true)
        set(value) = change { putBoolean("spaceName", value) }
    var sideKey: SideKey
        get() = SideKey.entries[saved.getInt("sideKey", SideKey.Comma.ordinal).coerceIn(SideKey.entries.indices)]
        set(value) = change { putInt("sideKey", value.ordinal) }
    var voiceKey: VoiceKey
        get() = saved.getString("voiceKey", null).let { name -> VoiceKey.entries.firstOrNull { it.name == name } } ?: VoiceKey.None
        set(value) = change { putString("voiceKey", value.name) }
    var ground: Ground
        get() = Ground.entries[saved.getInt("ground", 0).coerceIn(Ground.entries.indices)]
        set(value) = change { putInt("ground", value.ordinal) }
    var knobPalette: KnobPalette
        get()=KnobPalette.read(saved.getString("knobPalette",null))
        set(value)=change { putString("knobPalette",value.name) }
    var phonePalette: PhonePalette
        get() = PhonePalette.read(saved.getString("phonePalette", null))
        set(value) = change { putString("phonePalette", value.name) }
    var phoneUniformCaps by setting("phoneUniformCaps", false)
    var phoneCustomFinish by setting("phoneCustomFinish", false)
    val uniformCustomFinish get()=phoneUniformCaps&&phoneCustomFinish
    var phoneIcons by setting(PHONE_ICONS, false)
    val effectiveIcons get()=if(phoneUniformCaps)Icons.Hex else icons
    var phoneCompactRow by setting("phoneCompactRow", false)
    var phoneEqualSlots by setting("phoneEqualSlots", false)
    /** Suggestion typography is independent of the keycap font size and
     * shape. Each preference keeps its saved value if another mode ignores it. */
    var suggestionSize:Int
        get()=saved.getInt("suggestionSize",ly.anoma.hex.keyboard.StripText.DEFAULT_SIZE).coerceIn(ly.anoma.hex.keyboard.StripText.SIZES)
        set(value)=change{putInt("suggestionSize",value.coerceIn(ly.anoma.hex.keyboard.StripText.SIZES))}
    var suggestionPadding:Int
        get()=saved.getInt("suggestionPadding",ly.anoma.hex.keyboard.StripText.PADDING).coerceIn(ly.anoma.hex.keyboard.StripText.GAPS)
        set(value)=change{putInt("suggestionPadding",value.coerceIn(ly.anoma.hex.keyboard.StripText.GAPS))}
    var suggestionFit:ly.anoma.hex.keyboard.StripFit
        get()=ly.anoma.hex.keyboard.StripFit.entries.firstOrNull{it.name==saved.getString("suggestionFit",null)}?:ly.anoma.hex.keyboard.StripFit.Shrink
        set(value)=change{putString("suggestionFit",value.name)}
    var suggestionSmallest:Int
        get()=saved.getInt("suggestionSmallest",ly.anoma.hex.keyboard.StripText.DEFAULT_SMALLEST).coerceIn(ly.anoma.hex.keyboard.StripText.SMALLEST)
        set(value)=change{putInt("suggestionSmallest",value.coerceIn(ly.anoma.hex.keyboard.StripText.SMALLEST))}
    var suggestionNarrowest:Int
        get()=saved.getInt("suggestionNarrowest",ly.anoma.hex.keyboard.StripText.DEFAULT_NARROWEST).coerceIn(ly.anoma.hex.keyboard.StripText.NARROWEST)
        set(value)=change{putInt("suggestionNarrowest",value.coerceIn(ly.anoma.hex.keyboard.StripText.NARROWEST))}
    val suggestionTypography get()=ly.anoma.hex.keyboard.StripTypography(suggestionSize,suggestionPadding,suggestionFit,suggestionSmallest,suggestionNarrowest)

    var phoneCornerLanguage by setting("phoneCornerLanguage", false)
    var phoneRoundedTop by setting("phoneRoundedTop", false)
    var phoneEmojiSearchFirst by setting("phoneEmojiSearchFirst", false)
    var typingBuddy: TypingBuddy
        get() = TypingBuddy.stored(saved.getString("typingBuddy", null))
        set(value) = change { putString("typingBuddy", value.name) }
    var buddyMicrophone by setting("buddyMicrophone", false)
    var buddyMicrophoneMotion by setting("buddyMicrophoneMotion", true)
    var buddyTypingEffects by setting("buddyTypingEffects", true)
    val buddyMicActive get()=buddyMicrophone&&typingBuddy!=TypingBuddy.Off
    var backgroundScene: BackgroundScene
        get() = BackgroundScene.stored(saved.getString("backgroundScene", null))
        set(value) = change { putString("backgroundScene", value.name) }
    var sceneSpeed: Int
        get() = saved.getInt("sceneSpeed", 100).coerceIn(25..200)
        set(value) = change { putInt("sceneSpeed", value.coerceIn(25..200)) }
    var sceneStrength: Int
        get() = saved.getInt("sceneStrength", 75).coerceIn(0..100)
        set(value) = change { putInt("sceneStrength", value.coerceIn(0..100)) }
    var scenePaused by setting("scenePaused", false)
    var sceneThroughKeys by setting("sceneThroughKeys", true)
    /** A newly picked photo lies behind the keys, also when one did before. */
    fun photo() = change { putInt("ground", Ground.Photo.ordinal); putLong("photo", System.currentTimeMillis()) }
    val photoStamp get()=saved.getLong("photo",0L)
    /** Optional local photo readability. Leaves the selected photo and fade intact. */
    var photoContrast by setting("photoContrast", false)
    /** How much of the theme's colour lies over the photo, in percent. */
    var veil: Int
        get() = saved.getInt("veil", 45).coerceIn(VEILS)
        set(value) = change { putInt("veil", value.coerceIn(VEILS)) }
    var honeycomb by setting("honeycomb", false)
    /** The app above ends in round corners set into the keyboard ([Shoulders]). */
    var shoulders by setting("shoulders", true)
    var editing by setting("editing", false)
    var repeatArrows by setting("repeatArrows", true)
    var editHeight: Int
        get() = saved.getInt("editHeight", 100).coerceIn(100..150)
        set(value) = change { putInt("editHeight", value.coerceIn(100..150)) }
    var editOrder: String
        get() = saved.getString("editOrder", "").orEmpty()
        set(value) = change { putString("editOrder", value) }
    private fun setting(key: String, initial: Boolean) = object : kotlin.properties.ReadWriteProperty<KeyLook, Boolean> {
        override fun getValue(thisRef: KeyLook, property: kotlin.reflect.KProperty<*>) = saved.getBoolean(key, initial)
        override fun setValue(thisRef: KeyLook, property: kotlin.reflect.KProperty<*>, value: Boolean) = change { putBoolean(key, value) }
    }

    /** Several at once, as the keyboard is made anew only once for them. Null leaves one as it is. */
    fun arrange(bar: String?, row: String?, editing: Boolean?) = change {
        bar?.let { putString("tools", it) }; row?.let { putString("editOrder", it) }; editing?.let { putBoolean("editing", it) }
    }

    /** A hidden tool has a minus before it. Empty means the default order. */
    private fun cleanTools(value:String) = value.split(',').filterNot { it == "Walkie" || it == "-Walkie" }.joinToString(",")
    /** Retire the removed tool's old order marker, keeping every other placement and visibility unchanged. */
    fun retireTools():String {
        val before=saved.getString("tools", "").orEmpty();val after=cleanTools(before)
        if(before!=after)saved.edit().putString("tools",after).apply()
        return after
    }
    var tools: String
        get() = retireTools()
        set(value) = change { putString("tools", cleanTools(value)) }

    /** Per-shape and per-finish tuning survives switching between designs. */
    var detail: Int
        get() = saved.getInt("cut.$silhouette", if (silhouette == Silhouette.Capsule) 100 else 50).coerceIn(SHARES)
        set(value) = change { putInt("cut.$silhouette", value.coerceIn(SHARES)) }
    var intensity: Int
        get() = saved.getInt("finish.$depth", if (depth == Depth.Flat) 0 else 50).coerceIn(SHARES)
        set(value) = change { putInt("finish.$depth", value.coerceIn(SHARES)) }
    var gradient: Int
        get() = saved.getInt("gradient", 32).coerceIn(0..65)
        set(value) = change { putInt("gradient", value.coerceIn(0..65)) }

    /** [drawable], which is Hex's, or what stands for it in the chosen [icons]. OpenCode draws no emoji, microphone or
     * backspace; there Hex's own lines, by the same people, fill in. */
    fun icon(drawable: Int, set: Icons = effectiveIcons, phone:Boolean=phoneIcons) = (if(phone)PhoneIcons.get(drawable)else null) ?: when (set) {
        Icons.Google -> SOLID[drawable]
        Icons.Hex -> null
        Icons.OpenCode -> OPEN[drawable]
    } ?: drawable

    /** Secondary H4X controls previously used their own glyphs. Apply only the optional phone override there. */
    fun phoneIcon(drawable: Int) = PhoneIcons.resolve(drawable, phoneIcons)

    /** How large, in dp, to draw a dictation control's [drawable] so that its ink is as large as Gboard's: 11 dp for ✕,
     * 13 for ✓ and Hide keys, 17 for the keyboard and the microphone. The other sets' lines have their own margins. */
    fun voiceIcon(drawable: Int): Float {
        val google = !phoneIcons && effectiveIcons == Icons.Google
        return when (drawable) {
            R.drawable.ic_cancel -> if (google) 18.6f else 19f
            R.drawable.ic_check -> if (google) 19.6f else 19f
            R.drawable.ic_own_collapse -> if (google) 25.2f else 24f
            R.drawable.ic_keyboard -> if (google) 20f else 21f
            else -> 21.3f
        }
    }

    private fun change(put: SharedPreferences.Editor.() -> Unit) {
        saved.edit(action = put)
        Themes.redress(context)
    }

    companion object {
        const val FILE = "own.look"
        const val PHONE_ICONS = "phoneIcons"
        val SIZES = 85..200
        val VEILS = 20..90
        val SHARES = 0..100
        val WEIGHTS = 100..900
        const val REGULAR = 400
        private const val ROUNDEST = 20
        /** [ly.anoma.hex.keyboard.KeyboardMetrics.CORNER] as a share of [ROUNDEST]. */
        const val CORNERS = 35
        private val SOLID = mapOf(
            R.drawable.ic_emoji to R.drawable.ic_solid_emoji, R.drawable.ic_own_edit to R.drawable.ic_solid_edit, R.drawable.ic_own_rewrite to R.drawable.ic_solid_rewrite,
            R.drawable.ic_clipboard to R.drawable.ic_solid_clipboard, R.drawable.ic_own_theme to R.drawable.ic_solid_theme,
            R.drawable.ic_settings to R.drawable.ic_solid_settings, R.drawable.ic_own_hand to R.drawable.ic_solid_hand,
            R.drawable.ic_paste to R.drawable.ic_solid_paste, R.drawable.ic_undo to R.drawable.ic_solid_undo,
            R.drawable.ic_tools to R.drawable.ic_solid_tools, R.drawable.ic_own_show_tools to R.drawable.ic_solid_show_tools,
            R.drawable.ic_own_show_words to R.drawable.ic_solid_show_words, R.drawable.ic_back to R.drawable.ic_solid_back,
            R.drawable.ic_own_globe to R.drawable.ic_solid_globe, R.drawable.ic_delete to R.drawable.ic_solid_delete,
            R.drawable.ic_shift to R.drawable.ic_solid_shift, R.drawable.ic_shift_on to R.drawable.ic_solid_shift_on,
            R.drawable.ic_caps_lock to R.drawable.ic_solid_caps_lock, R.drawable.ic_enter to R.drawable.ic_solid_enter,
            R.drawable.ic_action_search to R.drawable.ic_solid_search, R.drawable.ic_action_go to R.drawable.ic_solid_go,
            R.drawable.ic_action_next to R.drawable.ic_solid_next, R.drawable.ic_action_done to R.drawable.ic_solid_done,
            R.drawable.ic_action_send to R.drawable.ic_solid_send, R.drawable.ic_cancel to R.drawable.ic_solid_cancel,
            R.drawable.ic_check to R.drawable.ic_solid_check, R.drawable.ic_keyboard to R.drawable.ic_solid_keyboard,
            R.drawable.ic_own_collapse to R.drawable.ic_solid_collapse, R.drawable.ic_own_dictate to R.drawable.ic_solid_dictate,
            R.drawable.ic_own_start to R.drawable.ic_solid_start, R.drawable.ic_own_end to R.drawable.ic_solid_end, R.drawable.ic_own_all to R.drawable.ic_solid_all,
            R.drawable.ic_own_up to R.drawable.ic_solid_up, R.drawable.ic_own_down to R.drawable.ic_solid_down, R.drawable.ic_own_left to R.drawable.ic_solid_left,
            R.drawable.ic_own_right to R.drawable.ic_solid_right, R.drawable.ic_own_select to R.drawable.ic_solid_select, R.drawable.ic_copy to R.drawable.ic_solid_copy,
            R.drawable.ic_own_redo to R.drawable.ic_solid_redo, R.drawable.ic_own_link to R.drawable.ic_solid_link, R.drawable.ic_own_mail to R.drawable.ic_solid_mail,
            R.drawable.ic_own_phone to R.drawable.ic_solid_phone)
        private val OPEN = mapOf(
            R.drawable.ic_own_edit to R.drawable.ic_open_edit, R.drawable.ic_own_rewrite to R.drawable.ic_open_rewrite,
            R.drawable.ic_clipboard to R.drawable.ic_open_clipboard, R.drawable.ic_own_theme to R.drawable.ic_open_theme,
            R.drawable.ic_settings to R.drawable.ic_open_settings, R.drawable.ic_own_hand to R.drawable.ic_open_hand,
            R.drawable.ic_own_private to R.drawable.ic_open_private, R.drawable.ic_undo to R.drawable.ic_open_undo,
            R.drawable.ic_own_redo to R.drawable.ic_open_redo, R.drawable.ic_tools to R.drawable.ic_open_tools,
            R.drawable.ic_own_show_tools to R.drawable.ic_open_show_tools, R.drawable.ic_own_show_words to R.drawable.ic_open_show_words,
            R.drawable.ic_back to R.drawable.ic_open_left, R.drawable.ic_own_left to R.drawable.ic_open_left,
            R.drawable.ic_own_right to R.drawable.ic_open_right, R.drawable.ic_own_up to R.drawable.ic_open_up,
            R.drawable.ic_own_down to R.drawable.ic_open_down, R.drawable.ic_own_start to R.drawable.ic_open_start,
            R.drawable.ic_own_end to R.drawable.ic_open_end, R.drawable.ic_cancel to R.drawable.ic_open_cancel,
            R.drawable.ic_check to R.drawable.ic_open_check, R.drawable.ic_copy to R.drawable.ic_open_copy,
            R.drawable.ic_own_globe to R.drawable.ic_open_globe, R.drawable.ic_own_link to R.drawable.ic_open_link,
            R.drawable.ic_own_full_width to R.drawable.ic_open_full_width,
            R.drawable.ic_shift to R.drawable.ic_open_shift, R.drawable.ic_shift_on to R.drawable.ic_open_shift_on,
            R.drawable.ic_caps_lock to R.drawable.ic_open_caps_lock, R.drawable.ic_enter to R.drawable.ic_open_enter,
            R.drawable.ic_action_search to R.drawable.ic_open_search, R.drawable.ic_action_go to R.drawable.ic_open_right,
            R.drawable.ic_action_next to R.drawable.ic_open_end, R.drawable.ic_action_previous to R.drawable.ic_open_start,
            R.drawable.ic_action_done to R.drawable.ic_open_check, R.drawable.ic_action_send to R.drawable.ic_open_up)
    }
}
