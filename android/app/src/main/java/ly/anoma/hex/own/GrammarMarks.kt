package ly.anoma.hex.own

import android.graphics.Canvas
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.RectF
import android.os.Build
import android.view.Gravity
import android.view.inputmethod.CursorAnchorInfo
import android.view.inputmethod.InputConnection
import android.view.View
import android.widget.PopupWindow
import ly.anoma.hex.keyboard.HexKeyboard
import kotlin.math.abs
import kotlin.math.roundToInt

/** A touch-through mark at bounds the editor actually returned. Never reinsert the message or take
 * over its composing region. Each new edit invalidates all callbacks for the old draft. */
internal class GrammarMarks(private val ime: HexKeyboard, private val host: View, private val watchingCursor: () -> Boolean) {
    private val dp = host.resources.displayMetrics.density
    private var revision = 0
    private val marks = mutableListOf<PopupWindow>()
    private val expire = Runnable { clear() }
    private var follow: Runnable? = null
    private var anchor: ((CursorAnchorInfo) -> Unit)? = null

    fun cursor(info: CursorAnchorInfo?) {
        val receive = anchor ?: return
        anchor = null
        if (info != null) runCatching { receive(info) }.onFailure { clear() }
    }

    fun clear() {
        revision++
        anchor = null
        host.removeCallbacks(expire)
        follow?.let(host::removeCallbacks)
        follow = null
        marks.forEach { runCatching { it.dismiss() } }
        marks.clear()
    }

    fun show(offset: Int, issues: List<Grammar.Issue>, matches: () -> Boolean) {
        clear()
        if (Build.VERSION.SDK_INT < 34 || issues.isEmpty() || !GrammarSettings.prefs(ime).getBoolean("underlines", true)) return
        val input = ime.currentInputConnection ?: return
        val ranges = issues.take(8).map { offset + it.start until offset + it.end }.filter { it.count() in 1..96 }
        if (ranges.isEmpty()) return
        val id = revision
        fun valid() = id == revision && host.isShown && ime.isInputViewShown && ime.engine.grammarAllowed && ime.currentInputConnection === input
        val request = Runnable {
            if (id != revision) return@Runnable
            if (!valid()) return@Runnable clear()
            val origin = IntArray(2)
            host.getLocationOnScreen(origin)
            val screen = RectF(0f, 0f, host.resources.displayMetrics.widthPixels.toFloat(), origin[1].toFloat())
            if (screen.isEmpty) return@Runnable clear()
            // The screen alone includes lines scrolled out of a small editor. Ask for the field's
            // actual viewport first. Do not steal the insertion marker monitor from the draft preview.
            anchor = receive@{ cursor ->
                if (!valid() || cursor.selectionStart != ime.engine.selectionStart ||
                    cursor.selectionEnd != ime.engine.selectionEnd) return@receive clear()
                val editor = cursor.editorBoundsInfo?.editorBounds?.let { RectF(it) }
                if (editor != null) {
                    if (!cursor.matrix.mapRect(editor)) return@receive clear()
                    editor.inset(-1f, -1f)
                    if (!screen.intersect(editor)) return@receive clear()
                }
                // A composition can supply individual visible glyphs even without text bounds.
                fun cursorFallback() {
                    if (!valid() || !matches()) return clear()
                    val info = cursor
                    val rects = ranges.mapNotNull { range ->
                        var rect: RectF? = null
                        for (i in range) {
                            if (info.getCharacterBoundsFlags(i) and CursorAnchorInfo.FLAG_HAS_VISIBLE_REGION == 0)
                                return@mapNotNull null
                            val box = info.getCharacterBounds(i) ?: return@mapNotNull null
                            if (!info.matrix.mapRect(box) || !screen.contains(box) || box.isEmpty ||
                                box.height() !in 7*dp..96*dp) return@mapNotNull null
                            if (rect == null) rect = box
                            else if (abs(rect.bottom - box.bottom) < dp * 2) rect.union(box)
                            else return@mapNotNull null
                        }
                        rect
                    }
                    display(rects)
                    if (rects.isNotEmpty()) follow?.let { host.postDelayed(it, 550) }
                }
                if (editor == null) return@receive cursorFallback()
                runCatching {
                    input.requestTextBoundsInfo(screen, host.context.mainExecutor) { result ->
                        if (id != revision) return@requestTextBoundsInfo
                        val info = result.textBoundsInfo
                        if (!valid()) return@requestTextBoundsInfo clear()
                        if (info == null) return@requestTextBoundsInfo cursorFallback()
                        if (!matches()) return@requestTextBoundsInfo clear()
                        runCatching {
                            val matrix = Matrix().also { info.getMatrix(it) }
                            val lines = mutableListOf<RectF>()
                            for (range in ranges) {
                                if (range.first < info.startIndex || range.last >= info.endIndex) continue
                                var line: RectF? = null
                                for (index in range) {
                                    val box = RectF()
                                    info.getCharacterBounds(index, box)
                                    if (!matrix.mapRect(box) || !screen.contains(box) || box.isEmpty || box.height() !in 7*dp..96*dp) continue
                                    val previous = line
                                    if (previous != null && abs(previous.bottom - box.bottom) < dp * 2 &&
                                        previous.right >= box.left - 2*dp && box.right >= previous.left - 2*dp) previous.union(box)
                                    else { line = box; lines.add(box) }
                                }
                            }
                            display(lines.take(8))
                            if (lines.isNotEmpty()) follow?.let { host.postDelayed(it, 550) }
                        }.onFailure { clear() }
                    }
                }.onFailure { cursorFallback() }
            }
            val mode = InputConnection.CURSOR_UPDATE_IMMEDIATE or
                (if (watchingCursor()) InputConnection.CURSOR_UPDATE_MONITOR else 0)
            val filter = InputConnection.CURSOR_UPDATE_FILTER_EDITOR_BOUNDS or
                InputConnection.CURSOR_UPDATE_FILTER_CHARACTER_BOUNDS or InputConnection.CURSOR_UPDATE_FILTER_INSERTION_MARKER
            if (!runCatching { input.requestCursorUpdates(mode, filter) }.getOrDefault(false)) clear()
        }
        follow = request
        host.postDelayed(expire, 10000)
        request.run()
    }

    private fun display(lines: List<RectF>) {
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
