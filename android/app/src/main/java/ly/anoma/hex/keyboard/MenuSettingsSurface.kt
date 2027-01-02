package ly.anoma.hex.keyboard

import android.content.Context
import android.content.res.ColorStateList
import android.graphics.Color
import android.graphics.drawable.GradientDrawable
import android.graphics.drawable.RippleDrawable
import android.os.Build
import android.util.TypedValue
import android.view.Gravity
import android.view.View
import android.view.accessibility.AccessibilityNodeInfo
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import ly.anoma.hex.R
import ly.anoma.hex.SettingsMetrics
import ly.anoma.hex.own.KeyLook
import ly.anoma.hex.own.PhoneLook
import ly.anoma.hex.useInter
import kotlin.math.roundToInt

/**
 * Settings decisions inside the input window, not a second preferences store.
 * Match the app settings' quiet headings, grouped 18dp surfaces, inset rules,
 * trailing values and 44x26 switches. The IME's effective palette wins, and
 * the screen can wrap translated values and large text without truncating them.
 */
internal class MenuSettingsSurface(private val context: Context, private val body: LinearLayout) {
    private val density = context.resources.displayMetrics.density
    private fun dp(value: Int) = (value*density).roundToInt()
    private fun color(id: Int) = PhoneLook.keyboardColor(context,id)
    private fun text(id: Int) = context.getString(id)

    private fun label(value: String, size: Float, weight: Int, tint: Int = R.color.ink) =
        TextView(context).apply {
            text = value
            setTextSize(TypedValue.COMPLEX_UNIT_SP,size)
            includeFontPadding = false
            useInter(weight)
            setTextColor(color(tint))
            importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
        }

    private fun rounded(id: Int, radius: Int) = GradientDrawable().apply {
        setColor(color(id)); cornerRadius = dp(radius).toFloat()
    }

    fun note(value: String) {
        body.addView(label(value,13f,450,R.color.quiet).apply {
            setPadding(dp(SettingsMetrics.INSET),dp(4),dp(SettingsMetrics.INSET),dp(8))
            importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_YES
        },LinearLayout.LayoutParams(-1,-2))
    }

    fun section(title: Int, content: Group.() -> Unit) {
        body.addView(label(text(title),15f,500,R.color.quiet).apply {
            setPadding(dp(SettingsMetrics.INSET),dp(10),dp(SettingsMetrics.INSET),dp(5))
            importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_YES
            isAccessibilityHeading = true
        },LinearLayout.LayoutParams(-1,-2))
        card(content)
    }

    fun card(content: Group.() -> Unit) {
        val surface = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            background = rounded(R.color.sheet,SettingsMetrics.CARD_RADIUS)
            clipToOutline = true
        }
        Group(surface).content()
        body.addView(surface,LinearLayout.LayoutParams(-1,-2).apply {
            marginStart = dp(8); marginEnd = dp(8); bottomMargin = dp(6)
        })
    }

    internal inner class Group(private val surface: LinearLayout) {
        private fun add(view: View, separate: Boolean = true) {
            if (separate && surface.childCount > 0) surface.addView(View(context).apply {
                setBackgroundColor(color(R.color.rule))
                importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
            },LinearLayout.LayoutParams(-1,dp(1)).apply { marginStart = dp(SettingsMetrics.INSET); marginEnd = dp(SettingsMetrics.INSET) })
            surface.addView(view,LinearLayout.LayoutParams(-1,-2))
        }

        fun custom(view: View) = add(view,separate = false)

        fun entry(title: String, value: String = "", note: String? = null,
                  icon: Int? = null, navigate: Boolean = true, action: () -> Unit) {
            val trailing = when {
                navigate && value.isNotBlank() -> "$value  ${text(R.string.keyboard_menu_arrow)}"
                navigate -> text(R.string.keyboard_menu_arrow)
                else -> value
            }
            add(decision(title,trailing,note,icon,click = action,stackValue = value.isNotEmpty()))
        }

        fun toggle(title: String, checked: Boolean, default: Boolean, enabled: Boolean = true,
                   note: String? = null, action: () -> Unit) {
            val factory = text(if (default) R.string.keyboard_on else R.string.keyboard_off)
            val state = if (checked == default) text(R.string.choice_default)
                else context.getString(R.string.choice_factory,factory)
            val detail = listOfNotNull(note,state).joinToString(" · ")
            add(decision(title,"",detail,checked = checked,enabled = enabled,click = action))
        }

        fun choice(title: String, selected: Boolean, note: String? = null, action: () -> Unit) =
            add(decision(title,"",note,selected = selected,click = action))
    }

    private fun decision(title: String, trailing: String, note: String?, icon: Int? = null,
                         checked: Boolean? = null, selected: Boolean? = null,
                         enabled: Boolean = true, click: () -> Unit, stackValue: Boolean = false): View {
        val line = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER_VERTICAL
            minimumHeight = dp(if (checked != null) SettingsMetrics.SWITCH_ROW else 48)
            setPadding(dp(SettingsMetrics.INSET),dp(9),dp(SettingsMetrics.INSET),dp(9))
            isEnabled = enabled
            isFocusable = enabled
            importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_YES
            contentDescription = listOfNotNull(title,trailing.trimEnd(' ','›').takeIf { it.isNotBlank() },note).joinToString(", ")
            if (enabled) {
                val mask = GradientDrawable().apply { setColor(Color.WHITE) }
                background = RippleDrawable(ColorStateList.valueOf(
                    (color(R.color.ink) and 0x00ffffff) or 0x17000000),null,mask)
                setOnClickListener { click() }
            }
            accessibilityDelegate = object : View.AccessibilityDelegate() {
                override fun onInitializeAccessibilityNodeInfo(host: View, info: AccessibilityNodeInfo) {
                    super.onInitializeAccessibilityNodeInfo(host,info)
                    info.className = when {
                        checked != null -> "android.widget.Switch"
                        selected != null -> "android.widget.RadioButton"
                        else -> "android.widget.Button"
                    }
                    if (checked != null || selected != null) {
                        info.isCheckable = true
                        info.isChecked = (checked ?: selected) == true
                    }
                    info.isEnabled = enabled
                }
            }
            if (Build.VERSION.SDK_INT >= 30 && checked != null) stateDescription =
                text(if (checked) R.string.keyboard_on else R.string.keyboard_off)
        }
        val header = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        if (icon != null) header.addView(ImageView(context).apply {
            setImageResource(KeyLook(context).icon(icon))
            imageTintList = ColorStateList.valueOf(color(R.color.ink))
            importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
        },LinearLayout.LayoutParams(dp(22),dp(22)).apply { marginEnd = dp(12) })
        val titleView = label(title,16f,if (selected == true) 600 else 500)
        val right = when {
            checked != null -> toggleFace(checked)
            selected != null -> FrameLayout(context).apply {
                importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
                if (selected) addView(ImageView(context).apply {
                    setImageResource(KeyLook(context).icon(R.drawable.ic_check))
                    imageTintList = ColorStateList.valueOf(color(R.color.accent))
                },FrameLayout.LayoutParams(dp(21),dp(21),Gravity.CENTER))
            }
            trailing.isNotBlank() -> label(trailing,14f,450,R.color.quiet).apply { gravity = Gravity.END }
            else -> null
        }
        // Value groups get their own measured width. On a narrow one-handed
        // keyboard or large font, stack the value below rather than eliding it.
        val values = ValuePair(context,titleView,right,stackValue && right is TextView,dp(10))
        header.addView(values,LinearLayout.LayoutParams(0,-2,1f))
        line.addView(header,LinearLayout.LayoutParams(-1,-2))
        if (note != null) line.addView(label(note,13f,450,R.color.quiet).apply {
            setPadding(0,dp(4),0,0)
        },LinearLayout.LayoutParams(-1,-2))
        if (!enabled) header.alpha = .55f // explanation below remains legible
        return line
    }

    private fun toggleFace(on: Boolean) = FrameLayout(context).apply {
        background = rounded(if (on) R.color.accent else R.color.modifier,SettingsMetrics.SWITCH_HEIGHT/2)
        importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
        setPadding(dp(SettingsMetrics.SWITCH_PADDING),dp(SettingsMetrics.SWITCH_PADDING),dp(SettingsMetrics.SWITCH_PADDING),dp(SettingsMetrics.SWITCH_PADDING))
        addView(View(context).apply {
            background = rounded(if (on) R.color.accent_ink else R.color.key,SettingsMetrics.SWITCH_THUMB/2)
        },FrameLayout.LayoutParams(dp(SettingsMetrics.SWITCH_THUMB),dp(SettingsMetrics.SWITCH_THUMB),Gravity.CENTER_VERTICAL or (if (on) Gravity.END else Gravity.START)))
    }.also { it.layoutParams = LinearLayout.LayoutParams(dp(SettingsMetrics.SWITCH_WIDTH),dp(SettingsMetrics.SWITCH_HEIGHT)) }

    private class ValuePair(context: Context, private val title: TextView, private val trailing: View?,
                            private val canStack: Boolean, private val gap: Int) : LinearLayout(context) {
        private var stacked: Boolean? = null
        init {
            gravity = Gravity.CENTER_VERTICAL
            importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
            addView(title)
            if (trailing != null) addView(trailing)
        }
        override fun onMeasure(widthMeasureSpec: Int,heightMeasureSpec: Int) {
            val available = MeasureSpec.getSize(widthMeasureSpec)
            val stack = canStack && trailing is TextView && available > 0 &&
                title.paint.measureText(title.text.toString()) + trailing.paint.measureText(trailing.text.toString()) + gap > available
            if (stacked != stack) {
                stacked = stack
                orientation = if (stack) VERTICAL else HORIZONTAL
                title.layoutParams = if (stack) LayoutParams(-1,-2) else LayoutParams(0,-2,1f)
                trailing?.let { view ->
                    val old = view.layoutParams
                    val fixed = view !is TextView
                    val width = if (stack) -1 else if (fixed) old.width.takeIf { it>0 } ?: gap*3 else -2
                    val height = if (fixed) old.height.takeIf { it>0 } ?: gap*3 else -2
                    view.layoutParams = LayoutParams(width,height).apply {
                        if (stack) topMargin = gap/2 else marginStart = gap
                    }
                }
            }
            super.onMeasure(widthMeasureSpec,heightMeasureSpec)
        }
    }
}
