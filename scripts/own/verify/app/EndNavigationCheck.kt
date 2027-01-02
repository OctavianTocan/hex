package ly.anoma.hex.verify

import android.os.Build
import android.view.inputmethod.InputConnection
import android.view.inputmethod.SurroundingText
import ly.anoma.hex.own.EditorEndNavigation
import ly.anoma.hex.own.SelectionWindow

/** Actual production helper + synthetic InputConnection/editor. No real app or content. */
internal object EndNavigationCheck {
    private class Limited(val field:Field):InputConnection by field {
        var cap=Int.MAX_VALUE;var ignoreSet=false;var rejectSet=false;var noAfter=false;var noSurround=false;var unknownOffset=false
        var onSet:()->Unit={};var onSurround:()->Unit={};var requests=0;var largest=0;var moves=0
        override fun getTextAfterCursor(n:Int,flags:Int):CharSequence? {
            requests++;largest=maxOf(largest,n)
            return if(noAfter)null else field.right.take(minOf(n,cap))
        }
        override fun getSurroundingText(beforeLength:Int,afterLength:Int,flags:Int):SurroundingText? {
            requests++;largest=maxOf(largest,afterLength);onSurround()
            if(noSurround)return null
            val a=minOf(field.from,field.to);val b=maxOf(field.from,field.to)
            val start=maxOf(0,a-beforeLength);val end=(b+minOf(afterLength,cap)).coerceAtMost(field.text.length)
            return SurroundingText(field.text.substring(start,end),field.from-start,field.to-start,if(unknownOffset)-1 else start)
        }
        override fun setSelection(start:Int,end:Int):Boolean {moves++;onSet();if(rejectSet)return false;if(ignoreSet)return true;return field.setSelection(start,end)}
    }
    @JvmStatic fun main(args:Array<String>){
        val all="first line\nsecond 😀 line\nthird line"
        fun fixture(caret:Int=2,start:Int=caret,end:Int=caret,text:String=all)=Limited(Field(text,start,end))
        fun full(f:Field)=SelectionWindow(f.text,0,f.from,f.to,true,true)
        fun verify(host:Limited,expected:EditorEndNavigation.Outcome,snapshot:SelectionWindow?=null,collapsed:Boolean=true,owns:()->Boolean={true}){
            val content=host.field.text;val writes=host.field.writes
            val result=EditorEndNavigation.move(host,snapshot,collapsed,owns)
            check(result==expected){"expected $expected, got $result"}
            check(host.field.text==content&&host.field.writes==writes){"edited content during navigation"}
            check(host.largest<=8193){"unbounded suffix request"}
            if(expected==EditorEndNavigation.Outcome.Confirmed)check(host.field.from==content.length&&host.field.to==content.length)
        }
        val confirmed=EditorEndNavigation.Outcome.Confirmed; val native=EditorEndNavigation.Outcome.Native
        val dispatched=EditorEndNavigation.Outcome.Dispatched; val lost=EditorEndNavigation.Outcome.Lost
        Build.VERSION.SDK_INT=33
        fixture().let{verify(it,confirmed,full(it.field));check(it.moves==1)} // normal full editor
        fixture().let{verify(it,confirmed);check(it.moves==1)} // no extracted text, modern absolute window
        fixture(caret=0,text="").let{verify(it,confirmed);check(it.moves==0)}
        fixture(caret=all.length).let{verify(it,confirmed);check(it.moves==0)}
        fixture(start=2,end=8).let{verify(it,dispatched,full(it.field),false);check(it.field.from==all.length&&it.field.to==all.length)}
        fixture().let{it.ignoreSet=true;verify(it,native,full(it.field));check(it.moves==1&&it.field.from==2)} // true can mean only dispatch
        fixture().let{it.rejectSet=true;verify(it,native);check(it.moves==1&&it.field.from==2)}
        fixture().let{it.noAfter=true;verify(it,dispatched,full(it.field));check(it.moves==1)} // unknown, never replay
        fixture().let{it.unknownOffset=true;verify(it,native);check(it.moves==0)}
        fixture().let{it.noSurround=true;verify(it,native);check(it.moves==0)}
        fixture(text="x".repeat(9000)).let{verify(it,native);check(it.moves==0)} // bounded long document
        fixture().let{it.cap=5;verify(it,native);check(it.moves==2&&it.field.from==2)} // short answer is not proof, restore witnessed provisional move
        fixture(text="ab😀tail").let{it.cap=1;verify(it,native);check(it.moves==0)} // no half-surrogate cursor
        // A supposedly full extracted line can be truncated by a nonconforming host; actual suffix corrects it.
        fixture().let{verify(it,confirmed,SelectionWindow("first line",0,2,2,true,true));check(it.moves==2)}
        // Current editor changed while the system was answering: no selection call or native fallback.
        fixture().let{var owner=true;it.onSurround={owner=false};verify(it,lost,owns={owner});check(it.moves==0)}
        fixture().let{var owner=true;it.onSet={owner=false};verify(it,lost,full(it.field),owns={owner});check(it.requests==0)}
        fixture().let{verify(it,lost,owns={false});check(it.requests==0&&it.moves==0)}
        Build.VERSION.SDK_INT=29
        fixture().let{verify(it,confirmed,full(it.field));check(it.moves==1)}
        fixture().let{verify(it,confirmed,SelectionWindow("rst",2,0,0,false,false));check(it.moves==1)} // absolute partial extracted selection
        fixture().let{verify(it,native);check(it.moves==0)} // can't guess legacy unknown offset
        println("20 actual end-navigation helper/host-editor scenarios; only setSelection, bounded reads, same owner; no text change; native fallback indicated once")
    }
}
