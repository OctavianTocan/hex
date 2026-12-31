package ly.anoma.hex.own

import android.annotation.SuppressLint
import android.content.ComponentCallbacks
import android.content.Context
import android.content.res.ColorStateList
import android.content.res.Configuration
import android.graphics.Color
import android.graphics.PixelFormat
import android.graphics.Rect
import android.graphics.drawable.GradientDrawable
import android.graphics.drawable.RippleDrawable
import android.hardware.display.DisplayManager
import android.view.Display
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.ViewConfiguration
import android.view.WindowManager
import android.view.WindowManager.LayoutParams
import android.widget.ImageView
import android.widget.LinearLayout
import kotlin.math.abs
import kotlin.math.roundToInt
import ly.anoma.hex.R
import org.json.JSONObject

/** What lies over the other apps while something is annotated: a small pill, which can be pulled anywhere, and under it a sheet to draw
 * on. The sheet is there only while the pen is out, so otherwise every touch reaches the app below. */
internal class AnnotatePen(service: Context, private val clock: () -> Long, private val told: Told) {
    interface Told {
        fun pen(t: Long)
        /** Whether a finger is on the sheet. */
        fun drawing(now: Boolean)
        fun stroke(one: JSONObject)
        fun undo()
        fun turned()
        fun stop()
    }

    private val context = service.createDisplayContext(service.getSystemService(DisplayManager::class.java).getDisplay(Display.DEFAULT_DISPLAY))
        .createWindowContext(LayoutParams.TYPE_APPLICATION_OVERLAY, null)
    private val windows = context.getSystemService(WindowManager::class.java)
    private val density = context.resources.displayMetrics.density
    val dpi get() = context.resources.configuration.densityDpi
    val screen: Rect get() = windows.maximumWindowMetrics.bounds

    private val sheet = AnnotateSheet(context)
    private var turned = Rect()
    private val pen = button(R.drawable.ic_own_annotate, R.string.annotate_pen) { out(sheet.ink == null) }
    private val undo = button(R.drawable.ic_undo, R.string.own_tool_undo) { sheet.ink?.undo() }.apply { visibility = View.GONE }
    private val stop = button(R.drawable.ic_own_stop, R.string.annotate_stop) { told.stop() }.apply { imageTintList = ColorStateList.valueOf(RED) }
    private val pill = Pill(context).apply {
        orientation = LinearLayout.VERTICAL
        background = GradientDrawable().apply { setColor(DARK); cornerRadius = 24 * density; setStroke(density.roundToInt(), LINE) }
        for (one in listOf(pen, undo, stop)) addView(one, (48 * density).roundToInt(), (48 * density).roundToInt())
    }
    private val place = LayoutParams(LayoutParams.WRAP_CONTENT, LayoutParams.WRAP_CONTENT, LayoutParams.TYPE_APPLICATION_OVERLAY,
        LayoutParams.FLAG_NOT_FOCUSABLE or LayoutParams.FLAG_LAYOUT_IN_SCREEN, PixelFormat.TRANSLUCENT).apply {
        gravity = Gravity.TOP or Gravity.LEFT
        title = "h4x annotate"
    }
    private val turns = object : ComponentCallbacks {
        override fun onConfigurationChanged(now: Configuration) {
            if (screen == turned) return
            turned = screen
            // What was drawn would lie elsewhere now.
            if (sheet.ink != null) out(false)
            move(0, 0); told.turned()
        }
        @Deprecated("Android asks for it") override fun onLowMemory() = Unit
    }

    /** The keyboard came, went or grew. It may be in the middle of its layout. */
    private val room: () -> Unit = { pill.post { move(0, 0) } }

    fun open() {
        windows.addView(sheet, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT, LayoutParams.TYPE_APPLICATION_OVERLAY,
            LayoutParams.FLAG_NOT_FOCUSABLE or LayoutParams.FLAG_LAYOUT_IN_SCREEN or LayoutParams.FLAG_LAYOUT_NO_LIMITS, PixelFormat.TRANSLUCENT).apply {
            layoutInDisplayCutoutMode = LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_ALWAYS
            setFitInsetsTypes(0)
            title = "h4x annotate sheet"
        })
        turned = screen
        place.x = turned.width() - (56 * density).roundToInt(); place.y = turned.height() / 4
        windows.addView(pill, place)
        context.registerComponentCallbacks(turns)
        AnnotateLink.heard += room
    }
    fun close() {
        AnnotateLink.heard -= room
        context.unregisterComponentCallbacks(turns)
        AnnotateLink.draws(null)
        for (view in listOf(pill, sheet)) runCatching { windows.removeViewImmediate(view) }
    }

    /** Putting the pen away takes the drawing off the screen; it stays in the pictures. */
    private fun out(now: Boolean) {
        if (now) told.pen(clock())
        sheet.ink = if (now) AnnotateInk(screen, density, clock, told) else null
        AnnotateLink.draws(sheet.ink)
        undo.visibility = if (now) View.VISIBLE else View.GONE
        pen.imageTintList = ColorStateList.valueOf(if (now) RED else Color.WHITE)
        pen.isSelected = now
        pen.contentDescription = context.getString(if (now) R.string.annotate_pen_away else R.string.annotate_pen)
        move(0, 0)
    }
    private fun move(x: Int, y: Int) {
        val all = screen
        place.x = (place.x + x).coerceIn(0, (all.width() - pill.width).coerceAtLeast(0))
        place.y = (place.y + y).coerceIn(0, (all.height() - AnnotateLink.covered - pill.height).coerceAtLeast(0))
        if (pill.isAttachedToWindow) windows.updateViewLayout(pill, place)
    }

    private fun button(icon: Int, name: Int, act: () -> Unit) = ImageView(context).apply {
        setImageResource(icon)
        imageTintList = ColorStateList.valueOf(Color.WHITE)
        scaleType = ImageView.ScaleType.CENTER
        contentDescription = context.getString(name)
        background = RippleDrawable(ColorStateList.valueOf(LINE), null, GradientDrawable().apply { setColor(Color.WHITE); cornerRadius = 24 * density })
        setOnClickListener { act() }
    }

    /** Its buttons take taps; a finger that moves takes the whole pill along. */
    private inner class Pill(context: Context) : LinearLayout(context) {
        private val slop = ViewConfiguration.get(context).scaledTouchSlop
        private var x0 = 0f
        private var y0 = 0f
        override fun onInterceptTouchEvent(event: MotionEvent): Boolean {
            if (event.actionMasked == MotionEvent.ACTION_DOWN) { x0 = event.rawX; y0 = event.rawY }
            return event.actionMasked == MotionEvent.ACTION_MOVE && (abs(event.rawX - x0) > slop || abs(event.rawY - y0) > slop)
        }
        @SuppressLint("ClickableViewAccessibility")
        override fun onTouchEvent(event: MotionEvent): Boolean {
            if (event.actionMasked == MotionEvent.ACTION_MOVE) {
                move((event.rawX - x0).roundToInt(), (event.rawY - y0).roundToInt())
                x0 = event.rawX; y0 = event.rawY
            }
            return true
        }
    }

    private companion object {
        val RED = Color.rgb(255, 92, 84)
        val DARK = Color.rgb(28, 29, 34)
        val LINE = Color.argb(70, 255, 255, 255)
    }
}
