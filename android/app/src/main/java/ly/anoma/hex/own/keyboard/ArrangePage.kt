package ly.anoma.hex.own

import android.animation.ValueAnimator
import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Rect
import android.os.Build
import android.util.TypedValue
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import android.view.accessibility.AccessibilityNodeInfo
import android.widget.TextView
import ly.anoma.hex.R
import ly.anoma.hex.keyboard.ButtonFeel
import ly.anoma.hex.keyboard.HexKeyboard
import ly.anoma.hex.keyboard.MenuSettingsSurface
import ly.anoma.hex.useInter
import kotlin.math.roundToInt

/** The Hex menu's Arrange tools: what stands in the top bar and in the editing row, and in which order, without leaving the
 * keyboard. Settings has the same two lists. Saving makes the keyboard anew, so it happens once, when the page is left. */
internal class ArrangePage(private val context: Context, private val ime: HexKeyboard) {
    private var bar: List<Pair<BarTool, Boolean>>? = null
    private var row: List<Pair<EditTool, Boolean>>? = null
    private var editing: Boolean? = null

    fun fill(surface: MenuSettingsSurface, again: () -> Unit) {
        val look = KeyLook(context)
        surface.note(context.getString(R.string.arrange_how))
        surface.section(R.string.arrange_bar) {
            custom(ArrangeGrid(context,bar ?: BarTool.arranged(context),{ it.icon },{ it.title }) { bar = it })
        }
        surface.section(R.string.own_editing_row) {
            val on = editing ?: look.editing
            toggle(context.getString(R.string.keyboard_menu_show_editing_row),on,default = false,
                note = if (on) null else context.getString(R.string.keyboard_menu_editing_dormant)) {
                editing = !on; again()
            }
            custom(ArrangeGrid(context,row ?: EditTool.order(look),{ it.icon },{ it.title }) { row = it })
        }
    }

    /** Whatever takes the page away keeps what was arranged. Later than now, because the view may be going at this moment. */
    fun leave() {
        val bar = bar; val row = row; val editing = editing
        this.bar = null; this.row = null; this.editing = null
        val look = KeyLook(ime)
        val tools = bar?.takeIf { it != BarTool.arranged(ime) }?.let(BarTool::saved)
        val order = row?.takeIf { it != EditTool.order(look) }?.let(EditTool::saved)
        val on = editing?.takeIf { it != look.editing }
        if (tools != null || order != null || on != null) ime.mainExecutor.execute { look.arrange(tools, order, on) }
    }
}

/** One bar's tools, the shown ones first and the hidden ones under them. A tap moves a tool from one to the other, and a held
 * one goes where the finger takes it. */
@SuppressLint("ViewConstructor")
private class ArrangeGrid<T : Any>(context: Context, tools: List<Pair<T, Boolean>>, icon: (T) -> Int, title: (T) -> Int,
                                   private val changed: (List<Pair<T, Boolean>>) -> Unit) : ViewGroup(context) {
    private val density = resources.displayMetrics.density
    private fun dp(n: Int) = (n * density).roundToInt()
    private val shown = tools.filter { it.second }.map { it.first }.toMutableList()
    private val hidden = tools.filter { !it.second }.map { it.first }.toMutableList()
    private val tiles = tools.associate { (tool, _) -> tool to toolTile(context, icon(tool), title(tool),multiline = true) }
    private val divider = TextView(context).apply {
        setText(R.string.arrange_hidden); setTextSize(TypedValue.COMPLEX_UNIT_SP, 13f); useInter(500)
        setTextColor(PhoneLook.color(context,R.color.quiet)); setPadding(dp(8), dp(6), dp(8), dp(2))
    }
    private var tall = dp(78)
    private var across = MAX_ACROSS
    private var held: T? = null
    /** A screen reader asks for a long press without a finger, which nothing could end. */
    private var touching = false
    private var fingerX = 0f
    private var fingerY = 0f
    private var grabX = 0f
    private var grabY = 0f

    init {
        setPadding(dp(8), 0, dp(8), dp(4))
        clipChildren = false
        addView(divider)
        for ((tool, tile) in tiles) {
            addView(tile)
            // The hold is felt by the keyboard's own rules.
            tile.isHapticFeedbackEnabled = false
            tile.setOnClickListener { place(tool, tool !in shown, Int.MAX_VALUE) }
            tile.setOnLongClickListener { if (touching) lift(tool); touching }
            tile.accessibilityDelegate = object : AccessibilityDelegate() {
                override fun onInitializeAccessibilityNodeInfo(host: View, info: AccessibilityNodeInfo) {
                    super.onInitializeAccessibilityNodeInfo(host, info)
                    val list = if (tool in shown) shown else hidden
                    if (list.indexOf(tool) > 0) info.addAction(AccessibilityNodeInfo.AccessibilityAction(R.id.arrange_earlier, context.getString(R.string.arrange_earlier)))
                    if (list.indexOf(tool) < list.lastIndex) info.addAction(AccessibilityNodeInfo.AccessibilityAction(R.id.arrange_later, context.getString(R.string.arrange_later)))
                }
                override fun performAccessibilityAction(host: View, action: Int, args: android.os.Bundle?): Boolean {
                    val by = when (action) { R.id.arrange_earlier -> -1; R.id.arrange_later -> 1; else -> return super.performAccessibilityAction(host, action, args) }
                    val on = tool in shown
                    val list = if (on) shown else hidden
                    val to = list.indexOf(tool) + by
                    if (to !in list.indices) return false
                    place(tool, on, to)
                    return true
                }
            }
        }
        describe()
    }

    private fun describe() {
        for ((tool, tile) in tiles) {
            val on = tool in shown
            if (tool != held) tile.alpha = if (on) 1f else .5f
            if (Build.VERSION.SDK_INT >= 30) tile.stateDescription = context.getString(if (on) R.string.arrange_shown else R.string.arrange_hidden)
        }
    }

    private fun place(tool: T, on: Boolean, at: Int) {
        val list = if (on) shown else hidden
        val from = list.indexOf(tool)
        if (from >= 0 && from == at.coerceAtMost(list.lastIndex)) return
        shown -= tool; hidden -= tool
        list.add(at.coerceIn(0, list.size), tool)
        describe(); requestLayout()
        changed(shown.map { it to true } + hidden.map { it to false })
    }

    private fun lines(count: Int) = maxOf(1, (count + across - 1) / across)
    private val wide get() = (width - paddingLeft - paddingRight) / across
    private val second get() = lines(shown.size) * tall + divider.measuredHeight

    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
        val width = MeasureSpec.getSize(widthMeasureSpec)
        val inner = (width-paddingLeft-paddingRight).coerceAtLeast(0)
        // Measure the actual available keyboard width (not the whole phone)
        // and label height, including Spanish and larger accessibility text.
        val nextAcross = (inner / (dp(82)*resources.configuration.fontScale.coerceAtLeast(1f)))
            .toInt().coerceIn(1,MAX_ACROSS)
        if (held != null && (nextAcross != across || width != this.width)) drop()
        across = nextAcross
        val cell = MeasureSpec.makeMeasureSpec(inner/across,MeasureSpec.EXACTLY)
        divider.measure(MeasureSpec.makeMeasureSpec(inner,MeasureSpec.EXACTLY),MeasureSpec.UNSPECIFIED)
        var nextTall = dp(78)
        for (tile in tiles.values) {
            tile.measure(cell,MeasureSpec.makeMeasureSpec(0,MeasureSpec.UNSPECIFIED))
            nextTall = maxOf(nextTall,tile.measuredHeight)
        }
        if (held != null && nextTall != tall) drop()
        tall = nextTall
        for (tile in tiles.values) tile.measure(cell,MeasureSpec.makeMeasureSpec(tall,MeasureSpec.EXACTLY))
        setMeasuredDimension(width,second+lines(hidden.size)*tall+paddingBottom)
    }

    override fun onLayout(changed: Boolean, l: Int, t: Int, r: Int, b: Int) {
        val top = lines(shown.size) * tall
        divider.layout(paddingLeft, top, width - paddingRight, top + divider.measuredHeight)
        for ((list, from) in listOf(shown to 0, hidden to second)) list.forEachIndexed { i, tool ->
            val tile = tiles.getValue(tool)
            val left = paddingLeft + i % across * wide; val y = from + i / across * tall
            val wasX = tile.left + tile.translationX; val wasY = tile.top + tile.translationY
            val stood = tile.width > 0
            tile.layout(left, y, left + wide, y + tall)
            if (tool == held) follow()
            else if (stood && (wasX != left.toFloat() || wasY != y.toFloat())) settle(tile, wasX - left, wasY - y)
        }
    }

    private fun settle(tile: View, fromX: Float, fromY: Float) {
        tile.animate().cancel()
        if (!ValueAnimator.areAnimatorsEnabled()) { tile.translationX = 0f; tile.translationY = 0f; return }
        tile.translationX = fromX; tile.translationY = fromY
        tile.animate().translationX(0f).translationY(0f).setDuration(160).start()
    }

    private fun lift(tool: T) {
        val tile = tiles.getValue(tool)
        parent.requestDisallowInterceptTouchEvent(true)
        held = tool; grabX = fingerX - tile.left; grabY = fingerY - tile.top
        ButtonFeel.hold(context)
        tile.animate().cancel()
        tile.translationZ = 4 * density; tile.scaleX = 1.1f; tile.scaleY = 1.1f; tile.alpha = 1f
    }

    private fun follow() {
        val tile = tiles.getValue(held ?: return)
        tile.translationX = fingerX - grabX - tile.left; tile.translationY = fingerY - grabY - tile.top
    }

    private fun drag() {
        val tool = held ?: return
        if (wide <= 0 || tall <= 0) return
        // The middle of the tile decides, not the finger, which may hold it by a corner.
        val midX = fingerX - grabX + wide / 2f; val midY = fingerY - grabY + tall / 2f
        val on = midY < second - divider.measuredHeight / 2f
        val line = ((midY - if (on) 0 else second) / tall).toInt().coerceAtLeast(0)
        val at = line * across + ((midX - paddingLeft) / wide).toInt().coerceIn(0, across - 1)
        place(tool, on, at)
        follow()
        val tile = tiles.getValue(tool)
        tile.requestRectangleOnScreen(Rect(0, 0, tile.width, tile.height))
    }

    private fun drop() {
        val tile = tiles.getValue(held ?: return)
        held = null
        tile.translationZ = 0f; tile.scaleX = 1f; tile.scaleY = 1f
        describe()
        settle(tile, tile.translationX, tile.translationY)
    }

    private fun touch(event: MotionEvent) {
        fingerX = event.x; fingerY = event.y
        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN -> touching = true
            MotionEvent.ACTION_MOVE -> drag()
            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> { touching = false; drop() }
        }
    }
    override fun onInterceptTouchEvent(event: MotionEvent): Boolean { val mine = held != null; touch(event); return mine }
    @SuppressLint("ClickableViewAccessibility") // The tiles are what is clicked; this only moves the held one.
    override fun onTouchEvent(event: MotionEvent): Boolean { if (held == null) return false; touch(event); return true }
    override fun onDetachedFromWindow() { super.onDetachedFromWindow(); drop() }

    private companion object { const val MAX_ACROSS = 5 }
}
