package ly.anoma.hex.own

import android.os.Build
import android.view.inputmethod.InputConnection

/** Explicit end-of-field navigation only. InputConnection's Boolean may only mean
 * dispatch; some hosts do not implement ExtractedText but expose a bounded
 * absolute surrounding window. No text is changed, retained or sent anywhere. */
internal object EditorEndNavigation {
    enum class Outcome { Confirmed, Dispatched, Native, Lost }
    private const val LIMIT = 8192

    /** The same editor/session must own every IPC, including the eventual native
     * fallback. A 1-character non-empty suffix means the cursor is NOT at the
     * end; a null answer is unknown, not failure (don't replay a dispatched move). */
    fun move(input:InputConnection,snapshot:SelectionWindow?,collapsed:Boolean,owns:()->Boolean):Outcome {
        fun readAfter(length:Int):CharSequence? = runCatching{input.getTextAfterCursor(length,0)}.getOrNull()
        fun tryEnd(target:Int,selectionWasCollapsed:Boolean=true,restoreIfPartial:Int?=null):Outcome {
            if(!owns())return Outcome.Lost
            val accepted=runCatching{input.setSelection(target,target)}.getOrDefault(false)
            if(!owns())return Outcome.Lost
            if(!accepted)return Outcome.Native
            val after=readAfter(1)
            if(!owns())return Outcome.Lost
            if(after==null)return Outcome.Dispatched
            if(after.isEmpty())return if(selectionWasCollapsed)Outcome.Confirmed else Outcome.Dispatched
            // A capped host returned a prefix of the suffix, not its end. Put
            // the caret back only if a fresh absolute report proves it is
            // still exactly the provisional move; never overwrite another move.
            if(restoreIfPartial!=null&&Build.VERSION.SDK_INT>=31){
                val now=runCatching{input.getSurroundingText(0,0,0)}.getOrNull()
                if(!owns())return Outcome.Lost
                if(now!=null&&now.offset>=0&&now.selectionStart>=0&&now.selectionStart==now.selectionEnd&&
                    now.offset<=Int.MAX_VALUE-now.selectionEnd&&now.offset+now.selectionEnd==target){
                    runCatching{input.setSelection(restoreIfPartial,restoreIfPartial)}
                    if(!owns())return Outcome.Lost
                }
            }
            return Outcome.Native
        }
        if(!owns())return Outcome.Lost
        val known=snapshot?.takeIf{it.valid}
        var attempted:Int?=null
        if(known?.completeEnd==true){
            // Preserve explicit collapse of an ordinary selection. A selection's
            // end can already be at the field end before it collapses, so the
            // bounded fallback is only for a collapsed caret.
            val target=known.offset+known.text.length
            attempted=target
            val result=tryEnd(target,known.start==known.end)
            if(result!=Outcome.Native||!collapsed||known.start!=known.end)return result
        }
        if(!owns())return Outcome.Lost
        if(!collapsed)return Outcome.Native
        if(Build.VERSION.SDK_INT>=31){
            // Do not assume a short response reaches the end. Modern hosts may
            // cap the returned suffix, and the default interface can return an
            // unknown offset (-1). No absolute offset means no guessed move.
            val local=runCatching{input.getSurroundingText(0,LIMIT+1,0)}.getOrNull()
            if(!owns())return Outcome.Lost
            if(local!=null){
                val text=local.text;val start=local.selectionStart;val end=local.selectionEnd;val offset=local.offset
                if(offset>=0&&start==end&&end in 0..text.length&&text.length<=LIMIT&&offset<=Int.MAX_VALUE-text.length){
                    val remaining=text.length-end
                    val target=offset+text.length
                    // A clipped UTF-16 high surrogate is not a valid boundary.
                    if(remaining>0&&text.lastOrNull()?.isHighSurrogate()!=true&&target!=attempted)return tryEnd(target,restoreIfPartial=offset+end)
                    if(remaining==0){
                        val after=readAfter(1)
                        if(!owns())return Outcome.Lost
                        if(after?.isEmpty()==true)return Outcome.Confirmed
                    }
                }
            }
        }
        // A valid but partial extracted snapshot gives a real absolute selection
        // on API29/30 or a modern editor with no absolute surrounding window.
        // Never reuse it after attempting a direct move, when it may be stale.
        if(attempted==null&&known!=null&&known.start==known.end){
            val start=known.offset+known.end
            val after=readAfter(LIMIT+1)
            if(!owns())return Outcome.Lost
            if(after!=null){
                if(after.isEmpty())return Outcome.Confirmed
                if(after.length<=LIMIT&&after.lastOrNull()?.isHighSurrogate()!=true&&start<=Int.MAX_VALUE-after.length)
                    return tryEnd(start+after.length)
            }
        }
        return Outcome.Native
    }
}
