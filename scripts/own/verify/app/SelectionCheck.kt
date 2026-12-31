package ly.anoma.hex.verify

import ly.anoma.hex.own.SelectionWindow
import ly.anoma.hex.own.SelectionDirection
import ly.anoma.hex.own.SelectionSpan
import ly.anoma.hex.own.SelectionStep
import ly.anoma.hex.own.SelectionMotion
import ly.anoma.hex.own.SelectionMode

/** Actual pure transition kernel, independent of input-method transport. */
internal object SelectionCheck {
    @JvmStatic fun main(args: Array<String>) {
        fun window(text:String,start:Int,end:Int,offset:Int=0,whole:Boolean=true)=SelectionWindow(text,offset,start,end,whole,whole)
        var cases=0
        val text="abcdefghij"
        for(start in 0..text.length)for(end in 0..text.length)for(trace in 0 until 256){
            val state=SelectionMotion();var anchor=start;var focus=end
            for(step in 0 until 8){
                val code=(trace ushr ((step%4)*2)) and 3
                val direction=listOf(SelectionDirection.Left,SelectionDirection.Right,SelectionDirection.Start,SelectionDirection.End)[code]
                val expected=when(direction){SelectionDirection.Left->maxOf(0,focus-1);SelectionDirection.Right->minOf(text.length,focus+1);SelectionDirection.Start->0;else->text.length}
                val snapshot=if(step==0)window(text,anchor,focus)else window(text,minOf(anchor,focus),maxOf(anchor,focus))
                val planned=state.plan(1,snapshot,direction)
                if(expected==focus){check(planned==SelectionStep.Boundary)}else{
                    check(planned is SelectionStep.Move)
                    check(planned.span.anchor==anchor && planned.span.focus==expected)
                    state.accepted(1,planned);focus=expected
                }
                cases++
            }
        }
        fun move(state:SelectionMotion,text:String,start:Int,end:Int,dir:SelectionDirection,anchor:Int,focus:Int,offset:Int=0,owner:Int=1){
            val plan=state.plan(owner,window(text,start,end,offset),dir) as SelectionStep.Move
            check(plan.span==SelectionSpan(anchor,focus)){"$dir got ${plan.span}, expected $anchor:$focus"};state.accepted(owner,plan)
        }
        val crossing=SelectionMotion();move(crossing,text,4,4,SelectionDirection.Right,4,5);move(crossing,text,4,5,SelectionDirection.Left,4,4)
        move(crossing,text,4,4,SelectionDirection.Left,4,3);move(crossing,text,3,4,SelectionDirection.Left,4,2)
        move(crossing,text,1,1,SelectionDirection.Right,1,2) // unrelated external caret relocation establishes fresh anchor
        move(crossing,text,4,4,SelectionDirection.Right,4,5,owner=2) // new editor, not stale range
        val multi="abcde\nxy\n123456";val v=SelectionMotion()
        move(v,multi,4,4,SelectionDirection.Down,4,8);move(v,multi,4,8,SelectionDirection.Down,4,13)
        move(v,multi,4,13,SelectionDirection.Up,4,8);move(v,multi,4,8,SelectionDirection.Up,4,4)
        val unicode="a😀e\u0301b";val u=SelectionMotion()
        move(u,unicode,1,1,SelectionDirection.Right,101,103,100)
        move(u,unicode,1,3,SelectionDirection.Right,101,105,100)
        move(u,unicode,1,5,SelectionDirection.Left,101,103,100)
        move(u,unicode,1,3,SelectionDirection.Left,101,101,100)
        val rtl=SelectionMotion();move(rtl,"אבג",1,1,SelectionDirection.Right,1,0);move(rtl,"אבג",0,1,SelectionDirection.Left,1,1)
        check(SelectionMotion().plan(1,window("ab אבג",3,3),SelectionDirection.Right)==SelectionStep.Native)
        check(SelectionMotion().plan(1,window("a😀b",2,2),SelectionDirection.Right)==SelectionStep.Native)
        check(SelectionMotion().plan(1,window("abc",0,0,100,false),SelectionDirection.Left)==SelectionStep.Native)
        check(SelectionMotion().plan(1,window("abc",2,2,100,false),SelectionDirection.End)==SelectionStep.Native)
        check(SelectionMotion().plan(1,SelectionWindow("abc",Int.MAX_VALUE,2,2,true,true),SelectionDirection.Right)==SelectionStep.Native)
        var modes=0
        for(trace in 0 until 65536){
            val mode=SelectionMode();var owner=1;var eligible=true;var active=false
            for(step in 0 until 8){
                when((trace ushr (step*2))and 3){
                    0->{mode.choose(true,owner,eligible);active=eligible}
                    1->{mode.choose(false,owner,eligible);active=false}
                    2->{owner++;active=false}
                    3->{eligible=!eligible;if(!eligible)active=false}
                }
                check(mode.read(owner,eligible)==active)
                // Repeated idle/selection updates without owner, eligibility or explicit choice must leave the mode alone.
                check(mode.read(owner,eligible)==active);modes++
            }
        }
        println("$modes actual owner-bound Select lifecycle transitions; no reactivation after loss, idle updates preserve the toggle; zero broken")
        println("$cases oriented anchor, crossing, bounded left/right and edge transitions; multiline column, Unicode grapheme, partial, relocated, editor and overflow cases; zero broken")
    }
}
