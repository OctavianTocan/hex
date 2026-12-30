package ly.anoma.hex.keyboard

import android.graphics.RectF
import android.graphics.Canvas
import android.os.Build
import android.view.Gravity
import android.view.View
import android.view.inputmethod.CursorAnchorInfo
import android.view.inputmethod.InputConnection
import android.widget.PopupWindow
import kotlin.math.roundToInt

/** The hint never enters the editable buffer, the IME's layout or the input event path. */
internal class SpaceHint(private val host: View, private val updates: CursorUpdates) {
    private val density = host.resources.displayMetrics.density
    private fun px(n: Int) = (n * density).toInt()
    private val pill = SpacePill(host.context)
    private val badge = object : View(host.context) {
        override fun onDraw(canvas: Canvas) = pill.draw(canvas, 0f, 0f)
    }.apply {
        importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
    }
    private val popup = PopupWindow(badge).apply {
        isTouchable = false
        isFocusable = false
        setIsLaidOutInScreen(true)
        animationStyle = 0
    }
    private var connection: InputConnection? = null
    private var begin = -1
    private var last = -1
    private var tint = 0
    fun watch(ic: InputConnection, start: Int, length: Int, color: Int) {
        clear()
        if (Build.VERSION.SDK_INT < 33 || !updates.watch(this, ic)) return
        connection = ic
        tint = color
        begin = start
        last = start + length - 1
    }

    fun anchor(info: CursorAnchorInfo?, ime: HexKeyboard) {
        if (connection == null) return
        if (Build.VERSION.SDK_INT < 33 || connection !== ime.currentInputConnection ||
            !ime.editorPreview.predicting || !host.isShown) return clear()
        if (info == null || info.selectionStart != begin || info.selectionEnd != begin) return hide()
        val end = info.getCharacterBounds(last)?.let { RectF(it) } ?: return hide()
        val box = info.editorBoundsInfo?.editorBounds?.let { RectF(it) } ?: return hide()
        val flags = info.getCharacterBoundsFlags(last)
        if (flags and CursorAnchorInfo.FLAG_HAS_VISIBLE_REGION == 0 ||
            flags and CursorAnchorInfo.FLAG_IS_RTL != 0) return hide()
        val matrix = info.matrix
        if (!matrix.mapRect(end) || !matrix.mapRect(box) || !box.contains(end)) return hide()
        val h = minOf(end.height(), box.height())
        val fontSize = if (Build.VERSION.SDK_INT >= 34) info.textAppearanceInfo?.let {
            matrix.mapRadius(it.textSize).takeIf { size -> size in h * .35f..h * 1.15f }
        } else null
        show(end.right, end.centerY(), box.right, h, fontSize ?: h * .80f, tint)
    }

    fun show(edge: Float, y: Float, limit: Float, height: Float, fontSize: Float, color: Int) {
        if (!host.isShown || !edge.isFinite() || !y.isFinite() || edge < 0) return hide()
        val room = minOf(limit, host.resources.displayMetrics.widthPixels.toFloat()) - edge - px(3)
        if (!pill.fit(room, height, fontSize, color)) return hide()
        val left = edge.roundToInt() + pill.gap
        val top = (y - pill.height * .5f).roundToInt()
        val keyboard = IntArray(2).also(host::getLocationOnScreen)[1] + host.paddingTop
        if (top < 0 || top + pill.height > keyboard) return hide()
        try {
            badge.invalidate()
            if (popup.isShowing) popup.update(left, top, pill.width, pill.height)
            else {
                popup.width = pill.width
                popup.height = pill.height
                popup.showAtLocation(host, Gravity.TOP or Gravity.LEFT, left, top)
            }
        } catch (_: RuntimeException) { hide() }
    }
    private fun hide() { if (popup.isShowing) popup.dismiss() }
    fun clear() { hide(); updates.stop(this); connection = null; begin = -1; last = -1 }
}
