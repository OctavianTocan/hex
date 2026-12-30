package ly.anoma.hex.own

import android.content.Context
import android.content.res.ColorStateList
import android.view.Gravity
import android.widget.ImageButton
import android.widget.LinearLayout
import ly.anoma.hex.R
import ly.anoma.hex.keyboard.KeyPaints
import kotlin.math.roundToInt

/** The free side of a keyboard kept to one hand: a key for the full width and one for the other side. */
internal class HandColumn private constructor(context: Context, private val hand: Hand, paints: KeyPaints) : LinearLayout(context) {
    private val wide = (resources.displayMetrics.widthPixels * SHARE).roundToInt()
    val freeLeft = if (hand == Hand.Right) wide else 0
    val freeRight = if (hand == Hand.Left) wide else 0

    init {
        orientation = VERTICAL
        gravity = Gravity.CENTER
        fun key(icon: Int, name: Int, turned: Boolean, next: Hand) = ImageButton(context).apply {
            setImageResource(paints.icon(icon)); imageTintList = ColorStateList.valueOf(paints.quiet)
            if (turned) scaleX = -1f
            setBackgroundResource(android.R.color.transparent)
            contentDescription = context.getString(name)
            setOnClickListener { KeyLook(context).hand = next }
            this@HandColumn.addView(this, LayoutParams(LayoutParams.MATCH_PARENT, (56 * resources.displayMetrics.density).roundToInt()))
        }
        key(R.drawable.ic_own_full_width, R.string.own_hand_both, hand == Hand.Left, Hand.Both)
        key(R.drawable.ic_own_side, R.string.own_hand_other, hand == Hand.Right, if (hand == Hand.Left) Hand.Right else Hand.Left)
    }

    /** Into the space beside the keys, once their own layout is done. */
    fun place(width: Int, top: Int, bottom: Int, insetLeft: Int, insetRight: Int) {
        measure(MeasureSpec.makeMeasureSpec(wide, MeasureSpec.EXACTLY), MeasureSpec.makeMeasureSpec(bottom - top, MeasureSpec.EXACTLY))
        val x = if (hand == Hand.Right) insetLeft else width - insetRight - wide
        layout(x, top, x + wide, bottom)
    }

    companion object {
        const val SHARE = 0.17f
        private const val WIDEST_DP = 600

        /** None for both hands, and none on a screen no thumb reaches across anyway. */
        fun of(context: Context, paints: KeyPaints): HandColumn? {
            val hand = KeyLook(context).hand
            return if (hand == Hand.Both || !reachable(context)) null else HandColumn(context, hand, paints)
        }

        /** Whether a thumb gets across this screen once the keys keep to one side. */
        fun reachable(context: Context) = context.resources.configuration.screenWidthDp < WIDEST_DP
    }
}
