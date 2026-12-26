package ly.anoma.hex.keyboard

import android.graphics.RectF
import android.os.Build
import android.text.TextUtils
import android.util.TypedValue
import android.view.Gravity
import android.view.View
import android.view.inputmethod.CursorAnchorInfo
import android.view.inputmethod.InputConnection
import android.widget.PopupWindow
import android.widget.TextView
import ly.anoma.hex.own.Moves
import ly.anoma.hex.R

/** An IME-owned, touch-through window. Composing text would be real editor content, even after focus loss. */
internal class DraftPreview(private val ime: HexKeyboard, private val host: View) {
    companion object {
        // Only a resource ID. No text, coordinates or app identity are kept after dismissal.
        var lastStatus = 0
            private set
    }
    private val label = TextView(host.context).apply {
        isSingleLine = false
        includeFontPadding = false
        gravity = Gravity.TOP or Gravity.LEFT
        importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
        setTextColor(0xff808080.toInt())
    }
    private val window = PopupWindow(label).apply {
        isFocusable = false
        isTouchable = false
        setIsLaidOutInScreen(true)
        animationStyle = 0
    }
    private var connection: InputConnection? = null
    val watching get() = connection != null
    private var paintedAt = 0L
    val visiblePrediction get() = !speech && window.isShowing && label.isShown && draft.isNotBlank() &&
        connection === ime.currentInputConnection && android.os.SystemClock.uptimeMillis() - paintedAt >= 150
    private var speech = false
    private var anchor = -1
    fun moved(start: Int, end: Int) {
        if (speech && watching && (start != end || start != anchor)) clear()
    }
    private var draft = ""
    private var fallback: (() -> Unit)? = null
    private val timeout = Runnable { unavailable() }

    fun show(text: String, dictating: Boolean, otherwise: () -> Unit = {}) {
        if (Build.VERSION.SDK_INT < 33 || !host.isShown || !ime.engine.atEnd()) {
            clear(); otherwise(); return
        }
        val ic = ime.currentInputConnection ?: run { clear(); return otherwise() }
        if (window.isShowing && (speech != dictating || !dictating && draft != text ||
            anchor != ime.engine.selectionStart || connection !== ic)) window.dismiss()
        anchor = ime.engine.selectionStart
        speech = dictating
        draft = text
        label.alpha = Moves.of(host.context).run { if (dictating) liveOpacity else cursorOpacity } / 100f
        label.ellipsize = TextUtils.TruncateAt.END
        fallback = otherwise
        connection = ic
        val accepted = runCatching {
            ic.requestCursorUpdates(InputConnection.CURSOR_UPDATE_IMMEDIATE or InputConnection.CURSOR_UPDATE_MONITOR,
                InputConnection.CURSOR_UPDATE_FILTER_INSERTION_MARKER or InputConnection.CURSOR_UPDATE_FILTER_EDITOR_BOUNDS) ||
                ic.requestCursorUpdates(InputConnection.CURSOR_UPDATE_IMMEDIATE or InputConnection.CURSOR_UPDATE_MONITOR)
        }.getOrDefault(false)
        if (!accepted) unavailable() else {
            host.removeCallbacks(timeout); host.postDelayed(timeout, 400)
        }
    }

    fun position(info: CursorAnchorInfo?) {
        val ic = connection ?: return
        if (Build.VERSION.SDK_INT < 33 || info == null || !host.isShown || ime.currentInputConnection !== ic ||
            info.selectionStart < 0 || info.selectionStart != info.selectionEnd || info.selectionStart != anchor || info.selectionStart != ime.engine.selectionStart ||
            info.insertionMarkerFlags and CursorAnchorInfo.FLAG_HAS_VISIBLE_REGION == 0 ||
            info.insertionMarkerFlags and CursorAnchorInfo.FLAG_IS_RTL != 0 || !ime.engine.atEnd()) return unavailable()
        val bounds = info.editorBoundsInfo?.editorBounds?.let { RectF(it) } ?: return unavailable(R.string.own_preview_bounds)
        val xy = floatArrayOf(info.insertionMarkerHorizontal, info.insertionMarkerTop,
            info.insertionMarkerHorizontal, info.insertionMarkerBottom,
            info.insertionMarkerHorizontal, info.insertionMarkerBaseline.takeIf { it.isFinite() } ?: info.insertionMarkerTop)
        val matrix = info.matrix
        if (!matrix.mapRect(bounds)) return unavailable()
        matrix.mapPoints(xy)
        val d = host.resources.displayMetrics.density
        val cursor = xy[0]
        val top = xy[1]
        val height = xy[3] - top
        val location = IntArray(2)
        host.getLocationOnScreen(location)
        if (draft.isBlank() || !xy.all { it.isFinite() } || !bounds.contains(cursor, top) || top < 0 || xy[3] > location[1] ||
            height !in 10*d..64*d || !bounds.right.isFinite() || !bounds.bottom.isFinite()) return unavailable()
        // The app owns the editor. Reuse its baseline, line height and remaining visible lines.
        // Never insert provisional text to force a third-party editor to resize.
        val baseline = xy[5]
        label.setTextSize(TypedValue.COMPLEX_UNIT_PX, 100f)
        val metrics = label.paint.fontMetrics
        // The marker includes any extra line spacing the host app uses. Let the baseline cap
        // the font size and leave the rest as leading, rather than stretching each glyph.
        val hasBaseline = baseline > top + height * .5f && baseline < xy[3]
        val size = minOf(height / (metrics.descent - metrics.ascent),
            if (hasBaseline) (baseline - top) / -metrics.ascent else Float.MAX_VALUE)
        label.setTextSize(TypedValue.COMPLEX_UNIT_PX, 100f * size)
        val y = if (hasBaseline) baseline + label.paint.ascent() else top
        val font = label.paint.fontMetrics
        val extra = (height - (font.descent - font.ascent)).coerceAtLeast(0f)
        label.setLineSpacing(extra, 1f)
        val left = maxOf(0f, minOf(cursor, bounds.left + 6 * d))
        val right = minOf(bounds.right - 4 * d, host.resources.displayMetrics.widthPixels.toFloat())
        val bottom = minOf(bounds.bottom, location[1].toFloat())
        if (!left.isFinite() || right - left < 24*d || y < 0 || cursor < left || cursor > right || xy[3] > bottom + d)
            return unavailable(R.string.own_preview_width)
        var indent = (cursor - left).toInt()
        var lineTop = y
        var rows = ((bottom - top + d) / height).toInt().coerceIn(1, 6)
        if (right - cursor < maxOf(12*d, label.paint.measureText(draft.takeWhile { !it.isWhitespace() }))) {
            if (rows < 2) return unavailable(R.string.own_preview_width)
            rows--; lineTop += height; indent = 0
        }
        val width = (right - left).toInt()
        val content = android.text.SpannableString(draft.replace('\n', ' ')).apply {
            setSpan(android.text.style.LeadingMarginSpan.Standard(indent, 0), 0, length, android.text.Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
        }
        val layout = android.text.StaticLayout.Builder.obtain(content, 0, content.length, label.paint, width)
            .setIncludePad(false).setLineSpacing(extra, 1f)
            .setBreakStrategy(android.text.Layout.BREAK_STRATEGY_SIMPLE).build()
        if (layout.lineCount > rows && (!speech || !Moves.of(host.context).slimVoice))
            return unavailable(R.string.own_preview_width)
        label.breakStrategy = android.text.Layout.BREAK_STRATEGY_SIMPLE
        label.maxLines = rows
        label.text = content
        val box = minOf(layout.height + 1, (bottom - lineTop + d).toInt(), kotlin.math.ceil(rows * height).toInt())
        if (box <= 0) return unavailable(R.string.own_preview_width)
        host.removeCallbacks(timeout)
        try {
            if (window.isShowing) window.update(left.toInt(), lineTop.toInt(), width, box)
            else {
                window.width = width; window.height = box
                paintedAt = android.os.SystemClock.uptimeMillis()
                window.showAtLocation(host, Gravity.TOP or Gravity.LEFT, left.toInt(), lineTop.toInt())
            }
            lastStatus = R.string.own_preview_success
        } catch (_: RuntimeException) { unavailable(R.string.own_preview_window) }
    }

    private fun unavailable(reason: Int = R.string.own_preview_blocked) {
        lastStatus = reason
        val action = fallback
        clear()
        action?.invoke()
    }

    fun clear() {
        host.removeCallbacks(timeout)
        val ic = connection
        connection = null; fallback = null; anchor = -1
        if (ic != null) runCatching { ic.requestCursorUpdates(0) }
        if (window.isShowing) window.dismiss()
        draft = ""
        label.text = ""
    }
}
