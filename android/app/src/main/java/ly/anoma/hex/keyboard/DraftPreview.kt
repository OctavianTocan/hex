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
        isSingleLine = true
        includeFontPadding = false
        gravity = Gravity.CENTER_VERTICAL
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
    private var speech = false
    private var fallback: (() -> Unit)? = null
    private val timeout = Runnable { unavailable() }

    fun show(text: String, dictating: Boolean, otherwise: () -> Unit = {}) {
        if (Build.VERSION.SDK_INT < 33 || !host.isShown || !ime.engine.atEnd()) {
            clear(); otherwise(); return
        }
        val ic = ime.currentInputConnection ?: run { clear(); return otherwise() }
        speech = dictating
        label.text = text
        label.alpha = Moves.of(host.context).cursorOpacity / 100f
        label.ellipsize = if (speech) TextUtils.TruncateAt.START else TextUtils.TruncateAt.END
        fallback = otherwise
        connection = ic
        val accepted = runCatching {
            ic.requestCursorUpdates(InputConnection.CURSOR_UPDATE_IMMEDIATE or InputConnection.CURSOR_UPDATE_MONITOR,
                InputConnection.CURSOR_UPDATE_FILTER_INSERTION_MARKER or InputConnection.CURSOR_UPDATE_FILTER_EDITOR_BOUNDS) ||
                ic.requestCursorUpdates(InputConnection.CURSOR_UPDATE_IMMEDIATE or InputConnection.CURSOR_UPDATE_MONITOR)
        }.getOrDefault(false)
        if (!accepted) unavailable() else if (!window.isShowing) {
            host.removeCallbacks(timeout); host.postDelayed(timeout, 400)
        }
    }

    fun position(info: CursorAnchorInfo?) {
        val ic = connection ?: return
        if (Build.VERSION.SDK_INT < 33 || info == null || !host.isShown || ime.currentInputConnection !== ic ||
            info.selectionStart < 0 || info.selectionStart != info.selectionEnd || info.selectionStart != ime.engine.selectionStart ||
            info.insertionMarkerFlags and CursorAnchorInfo.FLAG_HAS_VISIBLE_REGION == 0 ||
            info.insertionMarkerFlags and CursorAnchorInfo.FLAG_IS_RTL != 0 || !ime.engine.atEnd()) return unavailable()
        val bounds = info.editorBoundsInfo?.editorBounds?.let { RectF(it) } ?: return unavailable(R.string.own_preview_bounds)
        val xy = floatArrayOf(info.insertionMarkerHorizontal, info.insertionMarkerTop,
            info.insertionMarkerHorizontal, info.insertionMarkerBottom)
        val matrix = info.matrix
        if (!matrix.mapRect(bounds)) return unavailable()
        matrix.mapPoints(xy)
        val d = host.resources.displayMetrics.density
        val x = xy[0] + 3 * d
        val y = xy[1]
        val h = xy[3] - y
        val width = minOf(bounds.right - x - 6 * d, 320 * d)
        // The text baseline reported by some editors is rounded to a physical pixel.
        bounds.inset(-1f, -1f)
        val location = IntArray(2)
        host.getLocationOnScreen(location)
        if (!xy.all { it.isFinite() } || !width.isFinite() || !bounds.contains(x, y, x + width, xy[3]) ||
            x < 0 || y < 0 || x + width > host.resources.displayMetrics.widthPixels || xy[3] > location[1] ||
            width < 48 * d || h !in 10*d..48*d) return unavailable(R.string.own_preview_width)
        host.removeCallbacks(timeout)
        label.setTextSize(TypedValue.COMPLEX_UNIT_PX, h * .76f)
        try {
            if (window.isShowing) window.update(x.toInt(), y.toInt(), width.toInt(), h.toInt())
            else {
                window.width = width.toInt(); window.height = h.toInt()
                window.showAtLocation(host, Gravity.TOP or Gravity.LEFT, x.toInt(), y.toInt())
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
        connection = null; fallback = null
        if (ic != null) runCatching { ic.requestCursorUpdates(0) }
        if (window.isShowing) window.dismiss()
        label.text = ""
    }
}
