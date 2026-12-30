package ly.anoma.probe

import android.annotation.SuppressLint
import android.content.Context
import android.content.Intent
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import android.inputmethodservice.InputMethodService
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup.LayoutParams.MATCH_PARENT
import android.view.ViewGroup.LayoutParams.WRAP_CONTENT
import android.view.inputmethod.InputMethodManager
import android.widget.Button
import android.widget.FrameLayout
import android.widget.LinearLayout

/** A bar of buttons at the bottom of a window as tall as the screen. Above the bar it is empty: the app below shows and gets its
 * touches, until the pen is on. */
class ProbeKeyboard : InputMethodService() {
    private var pen = false
    private lateinit var bar: LinearLayout
    private lateinit var ink: Ink
    private val at = IntArray(2)

    override fun onCreateInputView(): View {
        ink = Ink(this) { strokes, box -> Report.add("ink: stroke $strokes, box $box") }
        bar = LinearLayout(this).apply {
            setBackgroundColor(Color.DKGRAY); gravity = Gravity.CENTER
            fun key(name: String, act: (Button) -> Unit) = addView(Button(context).apply { text = name; setOnClickListener { act(this) } }, LinearLayout.LayoutParams(0, WRAP_CONTENT, 1f))
            key("Pen off") { pen = !pen; it.text = if (pen) "Pen ON" else "Pen off"; Report.add("pen ${if (pen) "on" else "off"}"); it.requestLayout() }
            key("Clear") { ink.clear() }
            key("Capture") { startActivity(Intent(context, ProbeActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
            key("Switch") { getSystemService(InputMethodManager::class.java).showInputMethodPicker() }
        }
        return FrameLayout(this).apply {
            addView(ink, FrameLayout.LayoutParams(MATCH_PARENT, MATCH_PARENT))
            addView(bar, FrameLayout.LayoutParams(MATCH_PARENT, resources.displayMetrics.density.times(220).toInt(), Gravity.BOTTOM))
        }
    }
    override fun setInputView(view: View) {
        super.setInputView(view)
        // The window is as tall as the screen; only its touchable part says what belongs to the keyboard.
        window.window?.setLayout(MATCH_PARENT, MATCH_PARENT)
        var up: View? = view
        while (up != null) { up.layoutParams = up.layoutParams?.apply { height = MATCH_PARENT }; up = up.parent as? View }
        view.post {
            val screen = getSystemService(android.view.WindowManager::class.java).maximumWindowMetrics.bounds
            ink.getLocationOnScreen(at)
            Report.add("ink layer ${ink.width}x${ink.height} at ${at[0]},${at[1]} on a ${screen.width()}x${screen.height()} screen")
        }
    }
    override fun onEvaluateFullscreenMode() = false
    override fun onComputeInsets(out: Insets) {
        super.onComputeInsets(out)
        if (!::bar.isInitialized || bar.height == 0) return
        bar.getLocationInWindow(at)
        out.contentTopInsets = at[1]; out.visibleTopInsets = at[1]
        out.touchableInsets = Insets.TOUCHABLE_INSETS_REGION
        out.touchableRegion.set(0, if (pen) 0 else at[1], bar.width, at[1] + bar.height)
    }

    @SuppressLint("ViewConstructor")
    private class Ink(context: Context, private val done: (Int, String) -> Unit) : View(context) {
        private val path = Path()
        private var strokes = 0
        private var l = 0f; private var t = 0f; private var r = 0f; private var b = 0f
        private val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = 0xFFFF3B30.toInt(); style = Paint.Style.STROKE; strokeWidth = 5 * resources.displayMetrics.density; strokeCap = Paint.Cap.ROUND; strokeJoin = Paint.Join.ROUND }
        fun clear() { path.reset(); strokes = 0; invalidate() }
        override fun onDraw(canvas: Canvas) = canvas.drawPath(path, paint)
        @SuppressLint("ClickableViewAccessibility")
        override fun onTouchEvent(e: MotionEvent): Boolean {
            when (e.actionMasked) {
                MotionEvent.ACTION_DOWN -> { path.moveTo(e.x, e.y); l = e.x; r = e.x; t = e.y; b = e.y }
                MotionEvent.ACTION_MOVE -> { path.lineTo(e.x, e.y); l = minOf(l, e.x); r = maxOf(r, e.x); t = minOf(t, e.y); b = maxOf(b, e.y) }
                // The numbers of Annotate's format: shares of the screen.
                MotionEvent.ACTION_UP -> done(++strokes, "%.2f–%.2f, %.2f–%.2f".format(l / width, r / width, t / height, b / height))
            }
            invalidate()
            return true
        }
    }
}
