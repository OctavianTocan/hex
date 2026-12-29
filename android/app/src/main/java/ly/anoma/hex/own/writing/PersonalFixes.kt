package ly.anoma.hex.own

import android.content.Context
import androidx.core.content.edit

/** How often each suggested spelling was accepted, so h4x can ask whether to make that fix by itself.
 * It only counts and remembers a no. A yes goes to [Habits.always], which Space and Undo already follow. Stays on this phone. */
internal object PersonalFixes {
    private const val ASK_AFTER = 3
    private const val MOST = 300
    private const val NO = -1
    private fun saved(context: Context) = context.getSharedPreferences("own.fixes", Context.MODE_PRIVATE)
    private fun key(typed: String, meant: String) = plain(typed) + "\t" + plain(meant)
    fun plain(word: String) = word.lowercase().replace('’', '\'')

    /** One more yes to [meant] for [typed]; true when it is time to ask. */
    @Synchronized fun accepted(context: Context, typed: String, meant: String): Boolean {
        if (!Habits.wanted(context) || ' ' in typed || ' ' in meant) return false
        val prefs = saved(context)
        val key = key(typed, meant)
        val times = prefs.getInt(key, 0)
        if (times == NO) return false
        prefs.edit {
            if (prefs.all.size >= MOST) prefs.all.filterValues { it != NO }.keys.forEach { remove(it) }
            putInt(key, (times + 1).coerceAtMost(ASK_AFTER))
        }
        return times + 1 >= ASK_AFTER
    }
    /** The accepted fix was taken back at once. */
    @Synchronized fun takenBack(context: Context, typed: String, meant: String) {
        val times = saved(context).getInt(key(typed, meant), 0)
        if (times > 0) saved(context).edit { putInt(key(typed, meant), times - 1) }
    }
    fun declined(context: Context, typed: String, meant: String) = saved(context).edit { putInt(key(typed, meant), NO) }
    /** Counting starts over, once the fix is made by itself or was taken off that list. */
    fun settled(context: Context, typed: String, meant: String) = saved(context).edit { remove(key(typed, meant)) }
    fun forget(context: Context) = saved(context).edit { clear() }
}
