package ly.anoma.hex.own

import android.app.SearchManager
import android.content.Intent
import android.widget.Toast
import ly.anoma.hex.R
import ly.anoma.hex.keyboard.HexKeyboard

/** Optional, explicit handoff to Android's chosen search app. No background query,
 * history, telemetry, automatic provider, clipboard, or adjacent editor reads. */
internal object SelectedWordLookup {
    private const val LIMIT = 80
    private val lexical = Regex("[\\p{L}\\p{M}]+(?:['’\\-·][\\p{L}\\p{M}]+)*")
    fun word(value:CharSequence?):String? {
        if(value==null||value.length !in 1..LIMIT)return null
        val clean=value.toString().trim()
        return clean.takeIf{it.any(Char::isLetter)&&lexical.matches(it)}
    }
    fun available(ime:HexKeyboard):Boolean {
        if(!ime.engine.selectedWordLookupField())return false
        val start=ime.engine.selectionStart;val end=ime.engine.selectionEnd
        return start>=0&&end>=0&&kotlin.math.abs(start.toLong()-end.toLong()) in 1L..LIMIT.toLong()&&ime.acceptsPaste(ime.editorSession)
    }
    fun open(ime:HexKeyboard){
        if(!available(ime))return
        val owner=ime.editorSession;val start=ime.engine.selectionStart;val end=ime.engine.selectionEnd
        val connection=ime.currentInputConnection?:return
        val value=runCatching{connection.getSelectedText(0)?.takeIf{it.length.toLong()==kotlin.math.abs(start.toLong()-end.toLong())}?.let(::word)}.getOrNull()
        if(!available(ime)||!ime.acceptsPaste(owner)||ime.currentInputConnection!==connection||start!=ime.engine.selectionStart||end!=ime.engine.selectionEnd)return
        if(value==null){Toast.makeText(ime,R.string.own_lookup_one_word,Toast.LENGTH_SHORT).show();return}
        val intent=Intent(Intent.ACTION_WEB_SEARCH).putExtra(SearchManager.QUERY,"define: $value")
        // Explicit chooser action: the person picks which installed search app
        // receives the selected word. Never silently substitute a cloud provider.
        try{ime.startActivity(Intent.createChooser(intent,ime.getString(R.string.own_edit_lookup)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))}
        catch(_:android.content.ActivityNotFoundException){Toast.makeText(ime,R.string.own_lookup_unavailable,Toast.LENGTH_SHORT).show()}
        catch(_:SecurityException){Toast.makeText(ime,R.string.own_lookup_unavailable,Toast.LENGTH_SHORT).show()}
    }
}
