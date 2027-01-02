package ly.anoma.hex.own

import android.annotation.SuppressLint
import android.content.res.ColorStateList
import android.graphics.Canvas
import android.graphics.Rect
import android.text.TextUtils
import android.util.TypedValue
import android.view.Gravity
import android.view.View
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import ly.anoma.hex.R
import ly.anoma.hex.keyboard.HexKeyboard
import ly.anoma.hex.keyboard.KeyboardEngine
import ly.anoma.hex.keyboard.KeyboardPage
import ly.anoma.hex.keyboard.KeyboardSurface
import ly.anoma.hex.typing.Suggestion
import ly.anoma.hex.useInter
import kotlin.math.roundToInt

/** Between the small voice bar's two buttons while nobody dictates: the top bar's tools, word suggestions, or both, as the top
 * bar has them. With both, suggestions come first and a button at their start changes to the tools and back. */
@SuppressLint("ViewConstructor")
internal class PillMiddle(private val ime: HexKeyboard, private val tools: Boolean, private val words: Boolean,
                          use: (BarTool) -> Unit) : LinearLayout(ime), KeyboardSurface {
    private val density = resources.displayMetrics.density
    private fun dp(n: Int) = (n * density).roundToInt()
    private val look = KeyLook(ime)
    private val ink = ime.hexColor(R.color.ink)
    private val offered = arrayOfNulls<KeyboardEngine.SlotAction>(Suggestion.SLOTS)
    private var pinned = false
    private fun icon(drawable: Int, title: Int, act: () -> Unit) = FrameLayout(ime).apply {
        contentDescription = ime.getString(title); tooltipText = contentDescription; isFocusable = true
        background = android.graphics.drawable.RippleDrawable(ColorStateList.valueOf(androidx.core.graphics.ColorUtils.setAlphaComponent(ink, 52)), null,
            android.graphics.drawable.GradientDrawable().apply { setColor(ink); cornerRadius = 14 * density })
        addView(ImageView(ime).apply { setImageResource(look.icon(drawable)); imageTintList = ColorStateList.valueOf(ink) },
            FrameLayout.LayoutParams(dp(BAR_ICON), dp(BAR_ICON), Gravity.CENTER))
        setOnClickListener { act() }
    }
    private val row = BarRow(ime, BarTool.entries.associateWith { tool -> icon(tool.icon, tool.title) { use(tool) } }, edge = 4f)
    private val swap = icon(R.drawable.ic_own_show_tools, R.string.keyboard_tools_show) { pinned = !pinned; arrange() }
    private val slots = List(Suggestion.SLOTS) { at ->
        object:TextView(ime){
            private val impressionBounds=Rect()
            override fun onDraw(canvas:Canvas){
                super.onDraw(canvas)
                val action=offered[at]
                if(action?.pendingImpression==true&&isShown&&alpha>0f&&windowVisibility==VISIBLE&&width>0&&height>0&&
                    getGlobalVisibleRect(impressionBounds)&&!impressionBounds.isEmpty&&!canvas.clipBounds.isEmpty)action.drawn()
            }
        }.apply {
            gravity = Gravity.CENTER; maxLines = 1; ellipsize = TextUtils.TruncateAt.END; includeFontPadding = false
            useInter(if (at == 1) 700 else 450); setTextColor(ink); setTextSize(TypedValue.COMPLEX_UNIT_DIP, 16f)
            setPadding(dp(6), 0, dp(6), 0); isFocusable = true
            setOnClickListener { offered[at]?.takeIf { it.valid() }?.pick?.invoke() }
        }
    }

    init {
        gravity = Gravity.CENTER_VERTICAL
        addView(swap, LayoutParams(dp(38), -1))
        slots.forEach { addView(it, LayoutParams(0, -1, 1f)) }
        addView(row, LayoutParams(0, -1, 1f))
        arrange()
    }

    /** The clipboard, the field or the private mode may have changed what the tools can do. */
    fun arrange() {
        val worded = words && offered.any { it != null } && !(tools && pinned)
        swap.visibility = if (tools && words && offered.any { it != null }) VISIBLE else GONE
        swap.contentDescription = ime.getString(if (worded) R.string.keyboard_tools_show else R.string.keyboard_tools_hide)
        swap.tooltipText = swap.contentDescription
        (swap.getChildAt(0) as ImageView).setImageResource(look.icon(if (worded) R.drawable.ic_own_show_tools else R.drawable.ic_own_show_words))
        swap.isSelected = !worded
        slots.forEachIndexed { i, slot -> slot.visibility = if (worded && offered[i] != null) VISIBLE else GONE }
        row.visibility = if (tools && !worded) VISIBLE else GONE
        if (row.visibility == VISIBLE) row.show(BarTool.now(ime, compact = false))
    }

    override fun showPage(page: KeyboardPage) = Unit
    override fun undoDictation(shown: Boolean) = Unit // The bar has its own ([KeyboardEngine.undoOffered]).
    override fun toolsChanged() = arrange()
    override fun shown(slots: List<Suggestion?>, typed: String) {
        val before = offered.map { it?.text }
        for (i in offered.indices) {
            val one = slots.getOrNull(i)?.takeIf { it.text.isNotEmpty() }
            offered[i] = one?.let { ime.engine.bindSuggestion(it.text, i + 1,it) }
            this.slots[i].text = one?.text.orEmpty()
            this.slots[i].contentDescription = one?.let {
                ime.getString(if (it.kind == Suggestion.Kind.Typed) R.string.keyboard_keep else R.string.keyboard_suggest, it.text)
            }
        }
        if (before != offered.map { it?.text }) pinned = false
        arrange()
    }
}
