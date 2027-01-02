package ly.anoma.hex.own

import android.content.Context
import androidx.core.content.edit

private fun typingSettings(context: Context) = context.getSharedPreferences("own.typing", Context.MODE_PRIVATE)

/** Private typing, as Google's keyboard has it: while it is on nothing typed, copied or said is learned or kept. */
internal object PrivateTyping {
    private const val KEY = "private"
    fun on(context: Context) = typingSettings(context).getBoolean(KEY, false)
    fun turn(context: Context, on: Boolean) {
        Pictures.excludeThrough(System.currentTimeMillis())
        if (on) {SaidLately.forget();ly.anoma.hex.speech.SpeechOutcomeMetrics.privacyChanged()}
        typingSettings(context).edit { putBoolean(KEY, on) }
    }
}

/** The words that were held in the top bar and taken out: never suggested again, nor put in as a correction. */
internal object Unwanted {
    private const val KEY = "unwanted"
    @Volatile private var known: Set<String>? = null
    fun all(context: Context): Set<String> = known ?: typingSettings(context).getStringSet(KEY, null).orEmpty().toSet().also { known = it }
    /** A backup put others in their place. */
    fun reread() { known = null }
    fun change(context: Context, word: String, unwanted: Boolean) {
        val plain = word.lowercase().replace('’', '\'')
        val next = if (unwanted) all(context) + plain else all(context) - plain
        known = next
        typingSettings(context).edit { putStringSet(KEY, next) }
    }
}
