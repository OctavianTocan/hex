package ly.anoma.hex.own

import android.graphics.Canvas
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.RectF
import android.os.Build
import android.view.Gravity
import android.view.inputmethod.CursorAnchorInfo
import ly.anoma.hex.keyboard.CursorUpdates
import android.view.View
import android.widget.PopupWindow
import ly.anoma.hex.keyboard.HexKeyboard
import kotlin.math.abs
import kotlin.math.roundToInt

/** A touch-through mark at bounds the editor actually returned. Never reinsert the message or take
 * over its composing region. Each new edit invalidates all callbacks for the old draft. */
internal class GrammarMarks(private val ime: HexKeyboard, private val host: View, private val updates: CursorUpdates) {
    private val dp = host.resources.displayMetrics.density
    private var revision = 0
    private val marks = mutableListOf<PopupWindow>()
    private var recheck: Runnable? = null
    private var position = 0
    private var refresh: Runnable? = null
    private var anchor: ((CursorAnchorInfo) -> Unit)? = null

    fun cursor(info: CursorAnchorInfo?) {
        val receive = anchor ?: return
        if (info == null) clear() else runCatching { receive(info) }.onFailure { clear() }
    }

    fun clear() {
        revision++
        anchor = null
        recheck?.let(host::removeCallbacks)
        recheck = null
        refresh?.let(host::removeCallbacks)
        refresh = null
        updates.stop(this)
        marks.forEach { runCatching { it.dismiss() } }
        marks.clear()
    }

    fun show(offset: Int, issues: List<Grammar.Issue>, drawn: () -> Unit = {}, matches: () -> Boolean) {
        clear()
        if (Build.VERSION.SDK_INT < 34 || issues.isEmpty() || !GrammarSettings.prefs(ime).getBoolean("underlines", true)) return
        val input = ime.currentInputConnection ?: return
        val ranges = issues.map { offset + it.start until offset + it.end }.filter { it.count() in 1..96 }
        if (ranges.isEmpty()) return
        val id = revision
        var firstDraw=false
        val visibleDraw={if(id==revision&&!firstDraw){firstDraw=true;drawn()}}
        fun valid() = id == revision && host.isShown && ime.isInputViewShown && ime.engine.grammarAllowed && ime.currentInputConnection === input
        var last: CursorAnchorInfo? = null
        anchor = receive@{ cursor ->
            if (!valid() || cursor.selectionStart != ime.engine.selectionStart ||
                cursor.selectionEnd != ime.engine.selectionEnd) return@receive clear()
            if (last == cursor) return@receive
            val moving = last != null
            last = cursor
            // Drop old screen coordinates on the very first scroll event. A late reply for
            // the same text but an earlier viewport must never put the marks back there.
            val at = ++position
            refresh?.let(host::removeCallbacks)
            display(emptyList(),visibleDraw)
            val origin = IntArray(2)
            host.getLocationOnScreen(origin)
            val screen = RectF(0f, 0f, host.resources.displayMetrics.widthPixels.toFloat(), (origin[1] + host.paddingTop).toFloat())
            val editor = cursor.editorBoundsInfo?.editorBounds?.let { RectF(it) }
            val transform = cursor.matrix
            if (editor != null && (!transform.mapRect(editor) || !screen.intersect(editor))) return@receive
            val visible = cursor.visibleLineBounds.mapNotNull { line ->
                RectF(line).takeIf { transform.mapRect(it) && it.intersect(screen) }
            }
            if (screen.isEmpty || cursor.visibleLineBounds.isNotEmpty() && visible.isEmpty()) return@receive
            fun current() = id == revision && position == at
            fun draw(bounds: (Int) -> RectF?) {
                if (!current()) return
                if (!valid() || !matches()) return clear()
                val lines = mutableListOf<RectF>()
                for (range in ranges) {
                    var previous: RectF? = null
                    for (index in range) {
                        val box = bounds(index) ?: continue
                        if (box.isEmpty || !screen.contains(box) || box.height() !in 7*dp..96*dp ||
                            visible.isNotEmpty() && visible.none { it.contains(box.centerX(), box.centerY()) }) continue
                        if (previous != null && abs(previous.bottom - box.bottom) < dp * 2 &&
                            previous.right >= box.left - 2*dp && box.right >= previous.left - 2*dp) previous.union(box)
                        else { previous = box; lines.add(box) }
                    }
                }
                display(lines.take(8),visibleDraw)
            }
            fun fromCursor() = draw { i ->
                if (cursor.getCharacterBoundsFlags(i) and CursorAnchorInfo.FLAG_HAS_VISIBLE_REGION == 0) null
                else cursor.getCharacterBounds(i)?.let { RectF(it).takeIf(transform::mapRect) }
            }
            val request = Runnable {
                if (!current()) return@Runnable
                if (!valid()) return@Runnable clear()
                if (editor == null) return@Runnable fromCursor()
                runCatching {
                    input.requestTextBoundsInfo(screen, host.context.mainExecutor) { result ->
                        if (!current()) return@requestTextBoundsInfo
                        runCatching {
                            val info = result.textBoundsInfo
                            if (info == null) fromCursor() else {
                                val matrix = Matrix().also { info.getMatrix(it) }
                                draw { index ->
                                    if (index !in info.startIndex until info.endIndex) null
                                    else RectF().apply { info.getCharacterBounds(index, this) }.takeIf(matrix::mapRect)
                                }
                            }
                        }.onFailure { clear() }
                    }
                }.onFailure { fromCursor() }
            }
            // Bounds requests cross processes. Coalesce successive scroll frames into one read.
            refresh = request
            if (moving) host.postDelayed(request, 40L) else request.run()
        }
        // A pause to read or scroll should not expire an otherwise valid underline.
        // Also retire overlays when the editor replaces its text without moving the caret.
        recheck = object : Runnable {
            override fun run() {
                if (id != revision) return
                if (!valid() || !matches()) return clear()
                host.postDelayed(this, 5000)
            }
        }.also { host.postDelayed(it, 5000) }
        if (!updates.watch(this, input)) clear()
    }

    private fun display(lines: List<RectF>, drawn: () -> Unit) {
        while (marks.size > lines.size) marks.removeAt(marks.lastIndex).dismiss()
        for ((i, line) in lines.withIndex()) {
            val x = line.left.roundToInt()
            val y = (line.bottom - 3 * dp).roundToInt()
            val w = line.width().roundToInt().coerceAtLeast(1)
            val h = (3 * dp).roundToInt().coerceAtLeast(2)
            if (i < marks.size) marks[i].update(x, y, w, h)
            else {
                val view = object : View(host.context) {
                    private val pen = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                        color = 0xffed7053.toInt(); strokeWidth = dp * 1.65f; strokeCap = Paint.Cap.ROUND
                    }
                    override fun onDraw(canvas: Canvas) {
                        var at = dp
                        while (at < width) {
                            canvas.drawLine(at, height/2f, minOf(at + 2.4f*dp, width.toFloat()), height/2f, pen)
                            at += 4.9f*dp
                        }
                        if(isShown&&width>dp&&height>0&&!canvas.clipBounds.isEmpty)drawn()
                    }
                }.apply { importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO }
                val window = PopupWindow(view, w, h, false).apply {
                    isTouchable = false; setIsLaidOutInScreen(true); animationStyle = 0
                }
                window.showAtLocation(host, Gravity.TOP or Gravity.LEFT, x, y)
                marks.add(window)
            }
        }
    }
}
