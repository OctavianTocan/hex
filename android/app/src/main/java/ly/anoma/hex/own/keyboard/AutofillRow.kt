package ly.anoma.hex.own

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Rect
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.view.ViewTreeObserver
import android.widget.HorizontalScrollView
import android.widget.LinearLayout
import android.widget.inline.InlineContentView
import ly.anoma.hex.keyboard.InlineAutofill
import kotlin.math.roundToInt

/** A password manager's chips between the top bar's two buttons: the logins scroll, and what Android pins stands still
 * after them. Another process draws the chips on top of the keyboard's window, so no parent cuts them off. This row
 * tells each one how much of it may show. It never reads what they say. */
@SuppressLint("ViewConstructor")
internal class AutofillRow(context: Context) : LinearLayout(context) {
    private fun dp(n: Float) = (n * resources.displayMetrics.density).roundToInt()
    private val gap = dp(InlineAutofill.GAP)
    private val chips = line()
    private val pinned = line()
    private val scroll = HorizontalScrollView(context).apply {
        isHorizontalScrollBarEnabled = false
        // The stretch at the end would move the row without its chips.
        overScrollMode = OVER_SCROLL_NEVER
        addView(chips, LayoutParams(LayoutParams.WRAP_CONTENT, -1))
    }
    private val bounds = Rect()
    private val cut = ViewTreeObserver.OnDrawListener { if (isShown) { clip(chips, scroll); clip(pinned, this) } }
    val filled get() = chips.childCount > 0 || pinned.childCount > 0

    init {
        gravity = Gravity.CENTER_VERTICAL
        isBaselineAligned = false
        setPadding(gap, 0, gap, 0)
        addView(scroll, LayoutParams(0, -1, 1f))
        addView(pinned, LayoutParams(LayoutParams.WRAP_CONTENT, -1))
    }
    private fun line() = LinearLayout(context).apply { gravity = Gravity.CENTER_VERTICAL; isBaselineAligned = false }

    /** [room] is this row's width in pixels, also before it is first laid out. */
    fun show(logins: List<View>, fixed: List<View>, room: Int) {
        val stay = InlineAutofill.fixed(fixed.map(::wide), logins.isNotEmpty(), room - 2 * gap, resources.displayMetrics.density)
        // What finds no place at the edge follows the logins, where it can still be reached.
        val moving = logins + fixed.drop(stay)
        if (moving.isEmpty()) scroll.scrollTo(0, 0)
        fill(chips, moving, 0)
        fill(pinned, fixed.take(stay), if (moving.isEmpty()) 0 else gap)
    }
    private fun wide(chip: View) = chip.layoutParams?.width?.takeIf { it > 0 } ?: dp(InlineAutofill.MIN_WIDTH)

    /** A chip keeps the size Android made it: InlineContentView measures nothing of its own. */
    private fun fill(line: LinearLayout, views: List<View>, before: Int) {
        // A chip that stays keeps its surface, so it doesn't blink when the next one arrives.
        if (views.size == line.childCount && views.indices.all { line.getChildAt(it) === views[it] }) {
            views.firstOrNull()?.let { (it.layoutParams as LayoutParams).marginStart = before; it.requestLayout() }
            return
        }
        for (i in line.childCount - 1 downTo 0) if (line.getChildAt(i) !in views) line.removeViewAt(i)
        views.forEachIndexed { i, view ->
            if (view.parent !== line) {
                val size: ViewGroup.LayoutParams = view.layoutParams ?: ViewGroup.LayoutParams(dp(InlineAutofill.MIN_WIDTH), dp(InlineAutofill.CHIP))
                (view.parent as? ViewGroup)?.removeView(view)
                line.addView(view, i, LayoutParams(size.width, size.height))
            }
            (view.layoutParams as LayoutParams).marginStart = if (i == 0) before else gap
        }
        line.requestLayout()
    }

    private fun clip(line: LinearLayout, within: View) {
        if (within.width <= 0 || within.height <= 0) return
        for (i in 0 until line.childCount) {
            val chip = line.getChildAt(i) as? InlineContentView ?: continue
            bounds.set(within.scrollX, 0, within.scrollX + within.width, within.height)
            (within as ViewGroup).offsetRectIntoDescendantCoords(chip, bounds)
            if (chip.clipBounds != bounds) chip.clipBounds = Rect(bounds)
        }
    }

    override fun onAttachedToWindow() { super.onAttachedToWindow(); viewTreeObserver.addOnDrawListener(cut) }
    override fun onDetachedFromWindow() { viewTreeObserver.removeOnDrawListener(cut); super.onDetachedFromWindow() }
}
