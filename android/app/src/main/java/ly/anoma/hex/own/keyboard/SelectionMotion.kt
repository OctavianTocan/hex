package ly.anoma.hex.own

import java.text.Bidi
import java.text.BreakIterator
import java.util.Locale

/** A bounded snapshot of the editor's extracted text. Offsets are UTF-16 as on InputConnection. Text is used only
 * during a user-requested arrow press; the mode keeps addresses and a preferred line column, never text. */
internal data class SelectionWindow(val text: String, val offset: Int, val start: Int, val end: Int,
                                    val completeStart: Boolean, val completeEnd: Boolean) {
    val valid get() = offset >= 0 && start in 0..text.length && end in 0..text.length &&
        offset <= Int.MAX_VALUE - text.length
}

internal enum class SelectionDirection { Left, Right, Up, Down, Start, End }
internal data class SelectionSpan(val anchor: Int, val focus: Int) {
    fun agrees(start: Int,end: Int) = (anchor == start && focus == end) || (anchor == end && focus == start)
}
internal sealed interface SelectionStep {
    data class Move(val span: SelectionSpan,val column: Int?) : SelectionStep
    data object Boundary : SelectionStep
    data object Native : SelectionStep
}

/** Bind the explicit Select toggle to the current editor lease, even when a host restarts input without rebuilding views. */
internal class SelectionMode {
    private var owner = -1
    private var active = false
    fun read(editor: Int, eligible: Boolean): Boolean {
        if(owner!=editor||!eligible){owner=editor;active=false}
        return active
    }
    fun choose(on: Boolean, editor: Int, eligible: Boolean): Boolean {
        val oldOwner=owner;val oldActive=active
        read(editor,eligible);active=on&&eligible
        return oldOwner!=owner||oldActive!=active
    }
}

/** Selecting is deliberate and reversible: the first endpoint stays the anchor even after crossing/collapsing onto it.
 * An external editor move or new editor invalidates the remembered oriented range. No write other than setSelection. */
internal class SelectionMotion {
    private var owner = -1
    private var current: SelectionSpan? = null
    private var preferredColumn: Int? = null
    fun reset() { owner = -1; current = null; preferredColumn = null }
    fun accepted(editor: Int, plan: SelectionStep.Move) {
        owner = editor; current = plan.span; preferredColumn = plan.column
    }
    fun plan(editor: Int, window: SelectionWindow, direction: SelectionDirection): SelectionStep {
        if (!window.valid) { reset(); return SelectionStep.Native }
        val reportedStart=window.offset+window.start;val reportedEnd=window.offset+window.end
        val prior=current?.takeIf{owner==editor&&it.agrees(reportedStart,reportedEnd)}
        val span=prior?:SelectionSpan(reportedStart,reportedEnd)
        if(prior==null){owner=editor;current=span;preferredColumn=null}
        val focus=span.focus-window.offset
        if(focus !in 0..window.text.length) { reset(); return SelectionStep.Native }
        val text=window.text
        val clusters=BreakIterator.getCharacterInstance(Locale.ROOT).also{it.setText(text)}
        if(!clusters.isBoundary(window.start)||!clusters.isBoundary(window.end))return SelectionStep.Native
        val effective=if(direction==SelectionDirection.Left||direction==SelectionDirection.Right)
            horizontal(text,focus,direction)?:return SelectionStep.Native else direction
        var column:Int?=null
        val target=when(effective) {
            SelectionDirection.Start -> if(window.completeStart) 0 else return SelectionStep.Native
            SelectionDirection.End -> if(window.completeEnd) text.length else return SelectionStep.Native
            SelectionDirection.Left -> if(focus==0) { if(window.completeStart)return SelectionStep.Boundary else return SelectionStep.Native } else clusters.preceding(focus)
            SelectionDirection.Right -> if(focus==text.length) { if(window.completeEnd)return SelectionStep.Boundary else return SelectionStep.Native } else clusters.following(focus)
            SelectionDirection.Up,SelectionDirection.Down -> {
                val lineStart=if(focus==0)0 else text.lastIndexOf('\n',focus-1)+1
                val newline=text.indexOf('\n',focus).let{if(it<0)text.length else it}
                val lineEnd=if(newline>lineStart&&text[newline-1]=='\r')newline-1 else newline
                // A narrow snapshot might not contain the logical line. Leave those moves to the host layout.
                if(lineStart==0&&!window.completeStart || newline==text.length&&!window.completeEnd)return SelectionStep.Native
                column=preferredColumn.takeIf{prior!=null}?:count(clusters,lineStart,focus.coerceAtMost(lineEnd))
                val nextStart:Int;val nextEnd:Int
                if(direction==SelectionDirection.Up){
                    if(lineStart==0)return SelectionStep.Native // The host may have visually wrapped this logical line.
                    val previousNewline=lineStart-1
                    nextStart=if(previousNewline==0)0 else text.lastIndexOf('\n',previousNewline-1)+1
                    if(nextStart==0&&!window.completeStart)return SelectionStep.Native
                    nextEnd=if(previousNewline>nextStart&&text[previousNewline-1]=='\r')previousNewline-1 else previousNewline
                }else{
                    if(newline==text.length)return SelectionStep.Native // Same visual-wrap fallback.
                    nextStart=newline+1
                    val after=text.indexOf('\n',nextStart).let{if(it<0)text.length else it}
                    if(after==text.length&&!window.completeEnd)return SelectionStep.Native
                    nextEnd=if(after>nextStart&&text[after-1]=='\r')after-1 else after
                }
                atColumn(clusters,nextStart,nextEnd,column)
            }
        }
        if(target !in 0..text.length)return SelectionStep.Native
        if(target==focus)return SelectionStep.Boundary
        return SelectionStep.Move(SelectionSpan(span.anchor,window.offset+target),column)
    }
    /** Pure RTL lines reverse physical arrows. Complex bidi runs retain the host's visual navigation rather than guess. */
    private fun horizontal(text: String,focus: Int,direction: SelectionDirection): SelectionDirection? {
        val start=if(focus==0)0 else text.lastIndexOf('\n',focus-1)+1
        val end=text.indexOf('\n',focus).let{if(it<0)text.length else it}
        val line=text.substring(start,end)
        if(!Bidi.requiresBidi(line.toCharArray(),0,line.length))return direction
        val bidi=Bidi(line,Bidi.DIRECTION_DEFAULT_LEFT_TO_RIGHT)
        if(bidi.isMixed)return null
        if(!bidi.isRightToLeft)return direction
        return if(direction==SelectionDirection.Left)SelectionDirection.Right else SelectionDirection.Left
    }
    private fun count(clusters: BreakIterator,start: Int,end: Int): Int {
        var at=start;var count=0
        while(at<end){val next=clusters.following(at);if(next<0||next>end)break;at=next;count++}
        return count
    }
    private fun atColumn(clusters: BreakIterator,start: Int,end: Int,wanted: Int): Int {
        var at=start;var left=wanted
        while(left>0&&at<end){val next=clusters.following(at);if(next<0||next>end)break;at=next;left--}
        return at
    }
}
