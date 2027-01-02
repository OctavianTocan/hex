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

/** Only words deliberately selected through suggestion feedback. No exposure counts or editor
 * context are persisted; the old hard-blocked set remains independent. */
internal object LessOften {
    private const val KEY="lessOften"
    private const val LIMIT=256
    @Volatile private var known:Set<String>?=null
    fun all(context:Context):Set<String> = known?:typingSettings(context).getStringSet(KEY,null).orEmpty().toSet().also{known=it}
    fun reread(){known=null}
    @Synchronized fun change(context:Context,word:String,on:Boolean):Boolean{
        val key=ly.anoma.hex.keyboard.SuggestionFeedback.key(word)
        if(!ly.anoma.hex.keyboard.SuggestionFeedback.valid(key))return false
        val old=all(context)
        if(on&&key !in old&&old.size>=LIMIT)return false
        val next=if(on)old+key else old-key
        if(next!=old){known=next;typingSettings(context).edit{putStringSet(KEY,next)}}
        return true
    }
}
