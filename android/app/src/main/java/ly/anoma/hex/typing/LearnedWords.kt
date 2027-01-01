package ly.anoma.hex.typing

import android.content.ContentResolver
import android.content.ContentValues
import android.content.Context
import android.provider.UserDictionary
import java.util.Locale

/** Labs › Keyboard › Learn new words (#3020): which spelling you kept as typed joins Android's personal dictionary. */
internal object LearnedWords {
    /** Whether a kept word may be learned here: the lab on, in a field Hex may learn from that reads words with a model
     * of its own (never a password, URL, `TYPE_NULL` or incognito field, nor a stand-in's keys). */
    fun allowed(lab: Boolean, secure: Boolean, exact: Boolean, keyEvents: Boolean, learns: Boolean, standIn: Boolean) =
        lab && !secure && !exact && !keyEvents && learns && !standIn

    /** The spelling to add for [typed], a word you kept the way you typed it after [before] (the text before it), or
     * null: only 2 to [TypingWord.MAX_LENGTH] letters and apostrophes (what the personal dictionary is read back as),
     * never a spelling [knows] already has (the model's words, your own and imported ones), and without a capital that
     * only the sentence's start gave it ("Tailscale" first in a sentence is kept as "tailscale"). Every lowercase letter
     * must be in the typing model's alphabet ([spells]), as the personal dictionary is read back only in it: English's
     * has no accents, and German's, Spanish's, Bokmål's and Portuguese's no apostrophe. It starts and ends with a letter
     * ("users'" is a possessive, not a word), and a spelling on the never-suggest list ([blocked], given the lowercase
     * spelling) is never learned: the personal dictionary would make Hex offer it. */
    enum class Reason { ELIGIBLE, SHAPE, ALPHABET, BLOCKED, KNOWN }
    data class Decision(val spelling:String?,val reason:Reason)
    fun inspect(typed:String,before:String,spells:(Char)->Boolean,knows:(String)->Boolean,blocked:(String)->Boolean={false}):Decision {
        val word=typed.replace('\u2019','\'')
        if(word.length !in 2..TypingWord.MAX_LENGTH||word.any{!it.isLetter()&&it!='\''}||!word.first().isLetter()||!word.last().isLetter())return Decision(null,Reason.SHAPE)
        val lower=word.lowercase()
        if(lower.any{!spells(it)})return Decision(null,Reason.ALPHABET)
        if(blocked(lower))return Decision(null,Reason.BLOCKED)
        if(knows(word))return Decision(null,Reason.KNOWN)
        var onlyStart=word.first().isUpperCase()
        if(onlyStart)for(i in 1 until word.length)if(word[i].isUpperCase()){onlyStart=false;break}
        if(onlyStart)onlyStart=TypingWord.startsSentence(before)
        return Decision(if(onlyStart)word.replaceFirstChar{it.lowercaseChar()}else word,Reason.ELIGIBLE)
    }
    fun candidate(typed: String,before:String,spells:(Char)->Boolean,knows:(String)->Boolean,blocked:(String)->Boolean={false}):String? =
        inspect(typed,before,spells,knows,blocked).spelling
}

/** Labs › Keyboard › Learn new words: the spelling an undone autocorrection put back, waiting to be kept. It counts as
 * kept only once that same word ends unchanged (space or a closing mark) with the text before the cursor exactly as
 * the undo left it ([anchor]); any delete, letter or other edit [drop]s it, so holding Delete never teaches a typo. */
internal class PendingKeep {
    /** The word, its typing model's language and the text before it. */
    data class Kept(val word: String, val language: String, val before: String)
    private var kept: Kept? = null
    private var anchor = ""

    /** An autocorrection of [original] was undone, putting back [word] after [before]; [anchor] is the text before the
     * cursor right after it. Of two words a missed space joined, neither is a word the person kept. */
    fun undone(original: String, word: String, language: String, before: String, anchor: String) {
        if (' ' in original) { drop(); return }
        kept = Kept(word, language, before)
        this.anchor = anchor
    }
    fun drop() { kept = null; anchor = "" }
    /** The word being typed ([token], read in [languages]) ends with [before] the text before the cursor: the kept word if it
     * is the one the undo put back, unchanged; either way nothing waits any more. */
    fun ended(before: String, token: String?, languages: List<String>): Kept? {
        val k = kept
        val expected = anchor
        // Neither the word nor its editor anchor remains after resolution or cancellation.
        drop()
        return k?.takeIf { before == expected && token == it.word && it.language in languages }
    }
    fun ended(before: String, token: String?, language: String?) = ended(before, token, listOfNotNull(language))
}

/** Writes and removes Labs › Keyboard › Learn new words' entries in Android's personal dictionary, which the current
 * input method may change without a permission. The keyboard's content observer reads the change back. Any failure
 * leaves the dictionary as it was. Call off the main thread. */
internal object PersonalDictionary {
    private const val FREQUENCY = 250

    enum class Write { SAVED, ALREADY_PRESENT, UNAVAILABLE }

    /** The platform convenience addWord() returns Unit even if nothing was written. Verify the provider's actual
     * result before saying a word was learned; a denied or unreadable dictionary is not an empty dictionary. */
    fun write(context:Context,word:String,language:String):Write {
        val resolver=context.contentResolver
        val locale=Locale.forLanguageTag(language).toString()
        fun present():Boolean?=resolver.query(UserDictionary.Words.CONTENT_URI,arrayOf(UserDictionary.Words.WORD),
            "${UserDictionary.Words.WORD}=? AND ${UserDictionary.Words.LOCALE}=? AND ${UserDictionary.Words.SHORTCUT} IS NULL",
            arrayOf(word,locale),null)?.use{it.moveToFirst()}
        return try {
            when(present()){
                true->Write.ALREADY_PRESENT
                null->Write.UNAVAILABLE
                false->{
                    val entry=ContentValues().apply{put(UserDictionary.Words.WORD,word);put(UserDictionary.Words.LOCALE,locale)
                        put(UserDictionary.Words.FREQUENCY,FREQUENCY);putNull(UserDictionary.Words.SHORTCUT)}
                    if(resolver.insert(UserDictionary.Words.CONTENT_URI,entry)!=null&&present()==true)Write.SAVED else Write.UNAVAILABLE
                }
            }
        }catch(_:RuntimeException){Write.UNAVAILABLE}
    }
    fun add(context: Context, word: String, language: String): Boolean = write(context,word,language)!=Write.UNAVAILABLE

    /** Removes the entry [add] made for [word] and [language]. */
    fun remove(resolver: ContentResolver, word: String, language: String) {
        try {
            resolver.delete(UserDictionary.Words.CONTENT_URI,
                "${UserDictionary.Words.WORD}=? AND ${UserDictionary.Words.LOCALE}=?",
                arrayOf(word, Locale.forLanguageTag(language).toString()))
        } catch (_: RuntimeException) {}
    }
}
