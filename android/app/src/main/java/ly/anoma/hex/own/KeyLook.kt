package ly.anoma.hex.own

import android.content.Context
import android.content.SharedPreferences
import androidx.core.content.edit

/** Which side the keys keep to for one thumb. */
internal enum class Hand { Both, Left, Right }

/** How the keys look beyond their colours, in Gboard's terms. As it comes, every value is Hex's own look. */
internal class KeyLook(private val context: Context) {
    private val saved: SharedPreferences = context.getSharedPreferences(FILE, Context.MODE_PRIVATE)

    /** A keycap behind every letter. Without them only Enter, ?123 and the space bar are drawn, as pills. */
    var borders: Boolean
        get() = saved.getBoolean("borders", true)
        set(value) = change { putBoolean("borders", value) }
    /** Enter and ?123 fully round, as in Gboard on newer phones. */
    var round: Boolean
        get() = saved.getBoolean("round", false)
        set(value) = change { putBoolean("round", value) }
    /** The size of the letters in percent. */
    var letters: Int
        get() = saved.getInt("letters", 100).coerceIn(SIZES)
        set(value) = change { putInt("letters", value.coerceIn(SIZES)) }
    /** The phone's own font on the keys in place of Inter. */
    var phoneFont: Boolean
        get() = saved.getBoolean("phoneFont", false)
        set(value) = change { putBoolean("phoneFont", value) }
    var hand: Hand
        get() = Hand.entries[saved.getInt("hand", 0).coerceIn(Hand.entries.indices)]
        set(value) = change { putInt("hand", value.ordinal) }
    /** The emoji key next to the space bar. */
    var emojiKey: Boolean
        get() = saved.getBoolean("emojiKey", true)
        set(value) = change { putBoolean("emojiKey", value) }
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
        saved.edit { putBoolean("borders", true); putBoolean("round", true); putBoolean("phoneFont", true); putInt("letters", 100); remove("ground") }
        Themes.redress(context)
    }
    /** Hex's own shapes and font again. */
    fun hex() {
        saved.edit { remove("borders"); remove("round"); remove("phoneFont"); remove("letters"); remove("ground") }
        Themes.redress(context)
    }
    val isHex get() = borders && !round && !phoneFont && letters == 100 && ground == Ground.Plain
    val isGboard get() = borders && round && phoneFont && letters == 100 && ground == Ground.Plain

    private fun change(put: SharedPreferences.Editor.() -> Unit) {
        saved.edit(action = put)
        Themes.redress(context)
    }

    companion object {
        const val FILE = "own.look"
        val SIZES = 85..200
        val VEILS = 20..90
    }
}
