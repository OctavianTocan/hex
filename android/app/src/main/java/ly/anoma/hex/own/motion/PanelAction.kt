package ly.anoma.hex.own

import android.content.Context
import android.graphics.drawable.GradientDrawable
import android.graphics.drawable.InsetDrawable
import android.graphics.drawable.StateListDrawable
import android.view.Gravity
import android.widget.Button
import ly.anoma.hex.R
import ly.anoma.hex.useInter
import kotlin.math.roundToInt

/** A compact keyboard key inside a full-height touch target. */
internal fun panelAction(context: Context, label: Int) = Button(context).apply {
    fun dp(value: Int) = (value * resources.displayMetrics.density).roundToInt()
    fun capsule(color: Int) = InsetDrawable(GradientDrawable().apply {
        cornerRadius = dp(18).toFloat()
        setColor(context.hexColor(color))
    }, dp(3), dp(6), dp(3), dp(6))
    backgroundTintList = null
    stateListAnimator = null
    elevation = 0f
    background = StateListDrawable().apply {
        addState(intArrayOf(android.R.attr.state_pressed), capsule(R.color.pressed))
        addState(intArrayOf(android.R.attr.state_focused), capsule(R.color.modifier))
        addState(intArrayOf(), capsule(R.color.key))
    }
    useInter(550)
    setText(label)
    setTextColor(context.hexColor(R.color.ink))
    textSize = 14f
    isAllCaps = false
    setSingleLine()
    gravity = Gravity.CENTER
    includeFontPadding = false
    minimumHeight = dp(48)
    setPadding(dp(19),0,dp(19),0)
}
