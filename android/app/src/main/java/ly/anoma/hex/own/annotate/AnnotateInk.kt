package ly.anoma.hex.own

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import android.graphics.Rect
import android.inputmethodservice.InputMethodService
import android.os.SystemClock
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import android.view.ViewGroup.LayoutParams.MATCH_PARENT
import android.view.WindowManager
import kotlin.math.abs
import kotlin.math.roundToInt
import org.json.JSONArray
import org.json.JSONObject

/** What is drawn while the pen is out, in places on the whole screen. More than one [AnnotateSheet] can show it. [clock] gives the
 * annotation's own time. */
internal class AnnotateInk(private val screen: Rect, private val density: Float, private val clock: () -> Long, private val told: AnnotatePen.Told) {
    /** The desktop's ink: its colour, and about its width in the pictures. */
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.rgb(255, 59, 48); style = Paint.Style.STROKE; strokeWidth = 4 * density; strokeCap = Paint.Cap.ROUND; strokeJoin = Paint.Join.ROUND
    }
    val sheets = LinkedHashSet<View>()
    private val drawn = ArrayList<Path>()
    private var path: Path? = null
    private var points = JSONArray()
    private var began = 0L
    private var x = 0f
    private var y = 0f

    fun undo() { if (drawn.isEmpty()) return; drawn.removeAt(drawn.lastIndex); show(); told.undo() }
    fun draw(canvas: Canvas) { for (one in drawn) canvas.drawPath(one, paint); path?.let { canvas.drawPath(it, paint) } }
    private fun show() = sheets.forEach { it.invalidate() }

    fun touch(event: MotionEvent) {
        // Only the first finger draws.
        val finger = event.findPointerIndex(0)
        // From a place on the sheet to one on the screen.
        val left = event.rawX - event.x; val top = event.rawY - event.y
        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                points = JSONArray(); began = time(event.eventTime)
                x = event.rawX; y = event.rawY
                path = Path().apply { moveTo(x, y); lineTo(x + .1f, y) }
                put(event.eventTime)
                told.drawing(true)
            }
            MotionEvent.ACTION_MOVE -> if (path != null && finger >= 0) {
                for (i in 0 until event.historySize) to(event.getHistoricalX(finger, i) + left, event.getHistoricalY(finger, i) + top, event.getHistoricalEventTime(i))
                to(event.getX(finger) + left, event.getY(finger) + top, event.eventTime)
            }
            MotionEvent.ACTION_UP -> path?.let { done ->
                if (finger >= 0) to(event.getX(finger) + left, event.getY(finger) + top, event.eventTime)
                drawn += done; path = null
                told.stroke(JSONObject().put("t0", began).put("t1", maxOf(began, time(event.eventTime))).put("fw", (screen.width() / density).roundToInt())
                    .put("fh", (screen.height() / density).roundToInt()).put("pts", points))
            }
            MotionEvent.ACTION_CANCEL -> { path = null; told.drawing(false) }
        }
        show()
    }
    private fun to(nextX: Float, nextY: Float, at: Long) {
        if (abs(nextX - x) < 1 && abs(nextY - y) < 1) return
        path?.quadTo(x, y, (x + nextX) / 2, (y + nextY) / 2)
        x = nextX; y = nextY
        put(at)
    }
    /** Two places in ten thousandths of the screen, and the time since the stroke began. */
    private fun put(at: Long) {
        fun part(of: Float, all: Int) = (of / all.coerceAtLeast(1) * 10_000).roundToInt().coerceIn(0, 10_000)
        points.put(part(x, screen.width())).put(part(y, screen.height())).put((time(at) - began).coerceAtLeast(0))
    }
    /** Touches come with the time since the phone started, without its sleep. */
    private fun time(at: Long) = (clock() - (SystemClock.uptimeMillis() - at)).coerceAtLeast(0)
}

/** A sheet to draw on, wherever it lies on the screen. It is there only with [ink]. */
internal class AnnotateSheet(context: Context) : View(context) {
    private val at = IntArray(2)
    var ink: AnnotateInk? = null
        set(now) {
            field?.let { it.sheets -= this }
            field = now
            now?.let { it.sheets += this }
            visibility = if (now == null) GONE else VISIBLE
            invalidate()
        }
    init { visibility = GONE; importantForAccessibility = IMPORTANT_FOR_ACCESSIBILITY_NO }
    /** As large as the window is without it. */
    override fun onMeasure(wide: Int, high: Int) = setMeasuredDimension(resolveSize(0, wide), resolveSize(0, high))
    override fun onDraw(canvas: Canvas) {
        getLocationOnScreen(at)
        canvas.translate(-at[0].toFloat(), -at[1].toFloat())
        ink?.draw(canvas)
    }
    @SuppressLint("ClickableViewAccessibility")
    override fun onTouchEvent(event: MotionEvent): Boolean { ink?.touch(event); return true }
}

/** The keyboard's part in an annotation. Android keeps every keyboard above what lies over the apps, so this one carries a sheet of
 * its own while the pen is out, and says how much room it takes, so that the pill stays in sight. */
internal class AnnotateKeyboard(private val service: InputMethodService, private val secret: () -> Boolean) {
    private val window get() = service.window?.window
    private var sheet: AnnotateSheet? = null
    private var hidden = false
    private val changed: () -> Unit = { look() }
    init { AnnotateLink.heard += changed }

    /** Also for a new field: what is typed as a password is kept out of the pictures, which show the keys as they are pressed. */
    fun look() {
        val over = window?.decorView as? ViewGroup ?: return
        val hide = secret() && AnnotateLink.live?.writing == false
        if (hide != hidden) { hidden = hide; window?.setFlags(if (hide) WindowManager.LayoutParams.FLAG_SECURE else 0, WindowManager.LayoutParams.FLAG_SECURE) }
        val ink = AnnotateLink.ink
        if (ink === sheet?.ink) return
        (sheet ?: AnnotateSheet(service).also { sheet = it; over.addView(it, MATCH_PARENT, MATCH_PARENT) }).ink = ink
    }
    /** [top] is where the keyboard begins in its window, which stands at the bottom of the screen. */
    fun covers(top: Int) = AnnotateLink.covers(((window?.decorView?.height ?: 0) - top).coerceAtLeast(0))
    fun leave() = AnnotateLink.covers(0)
    fun close() { AnnotateLink.heard -= changed; sheet?.ink = null; leave() }
}
