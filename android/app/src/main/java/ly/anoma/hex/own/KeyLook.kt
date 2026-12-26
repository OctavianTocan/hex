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
    var font: KeyFont
        get() = saved.getString("font", null).let { name -> KeyFont.entries.firstOrNull { it.name == name } } ?: earlierFont
        set(value) = change { putString("font", value.name) }
    /** What the switch before the choice of fonts said. With Gboard's look it stood for Gboard's font. */
    private val earlierFont get() = when {
        !saved.contains("phoneFont") -> KeyFont.Google
        !saved.getBoolean("phoneFont", false) -> KeyFont.Inter
        round && solid -> KeyFont.Google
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
    /** Bolder icons, most of them filled, as Gboard has. */
    var solid: Boolean
        get() = saved.getBoolean("solid", true)
        set(value) = change { putBoolean("solid", value) }
    /** The language's name on the space bar. A translation is always named there. */
    var spaceName: Boolean
        get() = saved.getBoolean("spaceName", true)
        set(value) = change { putBoolean("spaceName", value) }
    var sideKey: SideKey
        get() = SideKey.entries[saved.getInt("sideKey", SideKey.Comma.ordinal).coerceIn(SideKey.entries.indices)]
        set(value) = change { putInt("sideKey", value.ordinal) }
    /** New screenshots and copied pictures in the top bar, ready to paste. */
    var pictures: Boolean
        get() = saved.getBoolean("pictures", true)
        set(value) = change { putBoolean("pictures", value) }
    var ground: Ground
        get() = Ground.entries[saved.getInt("ground", 0).coerceIn(Ground.entries.indices)]
        set(value) = change { putInt("ground", value.ordinal) }
    /** A newly picked photo lies behind the keys, also when one did before. */
    fun photo() = change { putInt("ground", Ground.Photo.ordinal); putLong("photo", System.currentTimeMillis()) }
    /** How much of the theme's colour lies over the photo, in percent. */
    var veil: Int
        get() = saved.getInt("veil", 45).coerceIn(VEILS)
        set(value) = change { putInt("veil", value.coerceIn(VEILS)) }
    /** The top bar's tools in their order, a hidden one with a minus before it. Empty is as they come. */
    var tools: String
        get() = saved.getString("tools", "").orEmpty()
        set(value) = change { putString("tools", value) }

    /** Everything that makes the keys look like Gboard's, in one step. */
    fun gboard() {
        saved.edit { for (one in SHAPES) remove(one) }
        Themes.redress(context)
    }
    /** Hex's own shapes and font again. */
    fun hex() {
        saved.edit {
            for (one in SHAPES) remove(one)
            putBoolean("round", false); putBoolean("solid", false); putString("font", KeyFont.Inter.name)
            putInt("sideKey", SideKey.Emoji.ordinal)
        }
        Themes.redress(context)
    }
    private val usual get() = borders && letters == 100 && corners == CORNERS && ground == Ground.Plain
    val isHex get() = usual && !round && font == KeyFont.Inter && !solid && sideKey == SideKey.Emoji
    val isGboard get() = usual && round && font == KeyFont.Google && solid && sideKey == SideKey.Comma

    /** [drawable], or the bolder one that stands for it with [solid]. */
    fun icon(drawable: Int) = if (solid) SOLID[drawable] ?: drawable else drawable

    private fun change(put: SharedPreferences.Editor.() -> Unit) {
        saved.edit(action = put)
        Themes.redress(context)
    }

    companion object {
        const val FILE = "own.look"
        val SIZES = 85..200
        val VEILS = 20..90
        val SHARES = 0..100
        private const val ROUNDEST = 20
        /** [ly.anoma.hex.keyboard.KeyboardMetrics.CORNER] as a share of [ROUNDEST]. */
        private const val CORNERS = 35
        private val SHAPES = listOf("borders", "round", "phoneFont", "font", "solid", "spaceName", "sideKey", "letters", "corners", "ground")
        private val SOLID = mapOf(
            R.drawable.ic_emoji to R.drawable.ic_solid_emoji, R.drawable.ic_own_edit to R.drawable.ic_solid_edit, R.drawable.ic_own_rewrite to R.drawable.ic_solid_rewrite,
            R.drawable.ic_clipboard to R.drawable.ic_solid_clipboard, R.drawable.ic_own_theme to R.drawable.ic_solid_theme,
            R.drawable.ic_settings to R.drawable.ic_solid_settings, R.drawable.ic_own_hand to R.drawable.ic_solid_hand,
            R.drawable.ic_paste to R.drawable.ic_solid_paste, R.drawable.ic_undo to R.drawable.ic_solid_undo,
            R.drawable.ic_tools to R.drawable.ic_solid_tools, R.drawable.ic_back to R.drawable.ic_solid_back,
            R.drawable.ic_own_globe to R.drawable.ic_solid_globe, R.drawable.ic_delete to R.drawable.ic_solid_delete,
            R.drawable.ic_shift to R.drawable.ic_solid_shift, R.drawable.ic_shift_on to R.drawable.ic_solid_shift_on,
            R.drawable.ic_caps_lock to R.drawable.ic_solid_caps_lock, R.drawable.ic_enter to R.drawable.ic_solid_enter,
            R.drawable.ic_action_search to R.drawable.ic_solid_search, R.drawable.ic_action_go to R.drawable.ic_solid_go,
            R.drawable.ic_action_next to R.drawable.ic_solid_next, R.drawable.ic_action_done to R.drawable.ic_solid_done,
            R.drawable.ic_action_send to R.drawable.ic_solid_send)
    }
}
