package ly.anoma.hex.keyboard

import ly.anoma.hex.own.hexColor

import android.content.Context
import android.content.res.ColorStateList
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.drawable.GradientDrawable
import android.util.TypedValue
import android.view.Gravity
import android.view.View
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import ly.anoma.hex.R
import ly.anoma.hex.own.KeyLook
import ly.anoma.hex.own.VoiceFace
import ly.anoma.hex.own.VoiceShape
import ly.anoma.hex.useInter
import kotlin.math.roundToInt

/** Rewrite › Type a change: a line of the keyboard's own in the strip's place, with the keys below typing into it. */
internal class AskBar(context: Context, lines: Int, cancel: () -> Unit, send: () -> Unit) : LinearLayout(context) {
    private val density = resources.displayMetrics.density
    private fun dp(value: Int) = (value * density).roundToInt()
    private val look = KeyLook(context)
    private val ink = context.hexColor(R.color.ink)
    private val hint = context.getString(R.string.rewrite_type_hint)
    private val caret = Paint().apply { color = context.hexColor(R.color.accent) }
    private val field = object : TextView(context) {
        override fun onDraw(canvas: Canvas) {
            super.onDraw(canvas)
            val at = layout ?: return
            val end = if (typed.isEmpty()) 0 else text.length
            val line = at.getLineForOffset(end)
            val x = totalPaddingLeft + at.getPrimaryHorizontal(end)
            canvas.drawRect(x, totalPaddingTop + at.getLineTop(line) + density, x + 1.5f * density, totalPaddingTop + at.getLineBottom(line) - density, caret)
        }
        // The end stays in sight, however much is typed.
        override fun onLayout(changed: Boolean, l: Int, t: Int, r: Int, b: Int) { super.onLayout(changed, l, t, r, b); if (typed.isNotEmpty()) bringPointIntoView(text.length) else scrollTo(0, 0) }
    }
    private var typed = ""
    private val go = key(R.drawable.ic_check, R.string.rewrite_type_send, send)

    init {
        gravity = Gravity.CENTER_VERTICAL
        addView(key(R.drawable.ic_cancel, R.string.own_back, cancel), LayoutParams(dp(50), -1))
        field.apply {
            useInter(450); setTextSize(TypedValue.COMPLEX_UNIT_DIP, 15f); includeFontPadding = false
            maxLines = lines; if (lines == 1) isSingleLine = true
            gravity = Gravity.CENTER_VERTICAL; setPadding(dp(14), dp(4), dp(14), dp(4))
            background = GradientDrawable().apply { cornerRadius = 18f * density; setColor(context.hexColor(R.color.key)) }
            isFocusable = true; accessibilityLiveRegion = View.ACCESSIBILITY_LIVE_REGION_POLITE
        }
        addView(field, LayoutParams(0, -1, 1f).apply { topMargin = dp(5); bottomMargin = dp(5) })
        addView(go, LayoutParams(dp(50), -1))
        show("")
    }

    fun show(text: String) {
        typed = text
        field.text = text.ifEmpty { hint }
        field.setTextColor(context.hexColor(if (text.isEmpty()) R.color.quiet else R.color.ink))
        go.isEnabled = text.isNotBlank(); go.alpha = if (go.isEnabled) 1f else .4f
    }

    private fun key(icon: Int, label: Int, act: () -> Unit) = FrameLayout(context).apply {
        contentDescription = context.getString(label); isFocusable = true
        addView(View(context).apply {
            isDuplicateParentStateEnabled = true
            background = VoiceFace(context, if (icon == R.drawable.ic_check) VoiceShape.Square else VoiceShape.Scallop, context.hexColor(R.color.modifier))
        }, FrameLayout.LayoutParams(dp(38), dp(38), Gravity.CENTER))
        val size = (look.voiceIcon(icon) * density).roundToInt()
        addView(ImageView(context).apply { setImageResource(look.icon(icon)); imageTintList = ColorStateList.valueOf(ink) },
            FrameLayout.LayoutParams(size, size, Gravity.CENTER))
        voiceClick(action = act)
    }

    companion object { const val MOST = 300 }
}
