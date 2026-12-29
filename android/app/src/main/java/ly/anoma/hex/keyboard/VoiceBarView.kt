package ly.anoma.hex.keyboard

import android.content.Context
import android.content.res.ColorStateList
import android.graphics.drawable.GradientDrawable
import android.text.TextUtils
import android.view.Gravity
import android.view.View
import android.view.WindowInsets
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import ly.anoma.hex.R
import ly.anoma.hex.own.Backdrop
import ly.anoma.hex.speech.SpeechPhase
import ly.anoma.hex.useInter
import kotlin.math.roundToInt

/** Labs › Keyboard › Voice-only mode: the whole keyboard while its voice subtype is current. The well,
 * waveform and round keys are the strip's, so dictating from another keyboard's voice key looks the same:
 * the status and level while it records, ✓ to finish (or to start again), ✕ to go back without it.
 * [collapsed]: Labs › Keyboard › Voice bar from the Hex menu's bar in the full keyboard's place instead. It waits
 * idle with the Hex mark to start, and its first key is Show keyboard, which brings the keys back in the same field. */
internal class VoiceBarView(context: Context, private val tap: () -> Unit, private val cancel: () -> Unit,
                            private val expand: () -> Unit = {}, val collapsed: Boolean = false) : LinearLayout(context) {
    private val density = resources.displayMetrics.density
    private val look = ly.anoma.hex.own.KeyLook(context)
    private fun dp(value: Int) = (value * density).roundToInt()
    private fun px(value: Float) = (value * density).roundToInt()
    private val ink = context.getColor(R.color.ink)
    private val pill = px(KeyboardMetrics.PILL)
    private val scope = DotScopeView(context)
    private val statusText = TextView(context)
    private val well = FrameLayout(context)
    private val row = LinearLayout(context)
    private val check = ly.anoma.hex.own.FinishIcon(context)
    private val cancelIcon = icon(R.drawable.ic_cancel)
    private val keyboardKey = FrameLayout(context).apply {
        isSoundEffectsEnabled = false
        isFocusable = true
        contentDescription = context.getString(R.string.voice_bar_show_keyboard)
        addView(icon(R.drawable.ic_keyboard), FrameLayout.LayoutParams(dp(20), dp(20), Gravity.CENTER))
        voiceClick { expand() }
    }
    private val cancelKey = FrameLayout(context).apply {
        isSoundEffectsEnabled = false
        contentDescription = context.getString(if (collapsed) R.string.voice_bar_show_keyboard else R.string.voice_only_back)
        isFocusable = true
        addView(View(context).apply { isDuplicateParentStateEnabled = true; background = pressable(R.color.modifier) },
            FrameLayout.LayoutParams(pill, pill, Gravity.CENTER))
        addView(cancelIcon,
            FrameLayout.LayoutParams(dp(19), dp(19), Gravity.CENTER))
        voiceClick { cancel() }
    }
    private val doneKey = FrameLayout(context).apply {
        isSoundEffectsEnabled = false
        contentDescription = context.getString(R.string.keyboard_finish_dictation); isFocusable = true
        addView(View(context).apply { isDuplicateParentStateEnabled = true; background = pressable(R.color.key) },
            FrameLayout.LayoutParams(pill, pill, Gravity.CENTER))
        check.setImageResource(look.icon(R.drawable.ic_check)); check.imageTintList = ColorStateList.valueOf(ink)
        addView(check, FrameLayout.LayoutParams(dp(19), dp(19), Gravity.CENTER))
        voiceClick { tap() }
    }

    init {
        orientation = HORIZONTAL
        layoutDirection = View.LAYOUT_DIRECTION_LTR
        gravity = Gravity.CENTER_VERTICAL
        background = Backdrop.of(context)
        setPadding(dp(8), dp(5), dp(8), dp(5))
        // The system's back and switcher buttons and gesture handle sit at the bottom of the IME window.
        setOnApplyWindowInsetsListener { _, insets ->
            val bars = insets.getInsets(WindowInsets.Type.systemBars() or WindowInsets.Type.displayCutout())
            setPadding(dp(8) + bars.left, dp(5), dp(8) + bars.right, dp(5) + bars.bottom)
            insets
        }
        statusText.apply {
            useInter(500); setTextColor(context.getColor(R.color.quiet)); textSize = 14f
            maxLines = 1; ellipsize = TextUtils.TruncateAt.END; includeFontPadding = false
            gravity = Gravity.CENTER_VERTICAL; setPadding(dp(12), 0, dp(6), 0)
            accessibilityLiveRegion = View.ACCESSIBILITY_LIVE_REGION_POLITE
        }
        scope.importantForAccessibility = IMPORTANT_FOR_ACCESSIBILITY_YES
        scope.contentDescription = context.getString(R.string.keyboard_recording)
        well.background = shape(R.color.sheet, pill / 2f)
        well.clipToOutline = true
        row.addView(statusText, LayoutParams(LayoutParams.WRAP_CONTENT, LayoutParams.MATCH_PARENT))
        well.addView(row, FrameLayout.LayoutParams(-1, -1))
        addView(cancelKey, LayoutParams(dp(48), dp(48)))
        addView(keyboardKey, LayoutParams(dp(44), dp(48)))
        addView(well, LayoutParams(0, pill, 1f).apply { marginStart = dp(8); marginEnd = dp(8) })
        addView(doneKey, LayoutParams(dp(48), dp(48)))
        status(SpeechPhase.Idle, context.getString(if (collapsed) R.string.voice_bar_hint else R.string.voice_only_hint))
    }

    private fun placeScope() {
        // Radiance lights the entire pill behind the label. Other scenes sit beside it.
        val target = if (scope.fillsWell) well else row
        if (scope.parent === target) return
        (scope.parent as? android.view.ViewGroup)?.removeView(scope)
        if (scope.fillsWell) well.addView(scope, 0, FrameLayout.LayoutParams(-1, -1))
        else row.addView(scope, LayoutParams(0, LayoutParams.MATCH_PARENT, 1f).apply { marginEnd = dp(8) })
    }

    /** [message] in the well, with the level only while recording.
     * ✓ waits only while transcribing: idle it starts a dictation, so a blocked or failed start can retry. */
    private var transcript = ""
    fun heard(words: String) {
        transcript = words.takeLast(160).replace('\n',' ')
        statusText.ellipsize = TextUtils.TruncateAt.START
        statusText.maxWidth = (width * .38f).toInt().coerceAtLeast(dp(48))
        statusText.text = transcript
    }

    fun status(phase: SpeechPhase, message: String) {
        if (phase == SpeechPhase.Idle || phase == SpeechPhase.Opening) {
            transcript = ""
            statusText.maxWidth = Int.MAX_VALUE
            statusText.ellipsize = TextUtils.TruncateAt.END
        }
        val back = collapsed && phase == SpeechPhase.Idle
        keyboardKey.visibility = if (collapsed && !back) VISIBLE else GONE
        cancelIcon.setImageResource(look.icon(if (back) R.drawable.ic_keyboard else R.drawable.ic_cancel))
        cancelKey.contentDescription = context.getString(when {
            back -> R.string.voice_bar_show_keyboard
            phase != SpeechPhase.Idle || collapsed -> R.string.keyboard_cancel_dictation
            else -> R.string.voice_only_back
        })
        doneKey.isEnabled = phase != SpeechPhase.Transcribing
        statusText.text = if (phase == SpeechPhase.Transcribing) transcript else message
        scope.contentDescription = message
        scope.accessibilityLiveRegion = View.ACCESSIBILITY_LIVE_REGION_POLITE
        statusText.contentDescription = message
        val recording = phase == SpeechPhase.Opening || phase == SpeechPhase.Listening
        if (phase == SpeechPhase.Idle) scope.dismiss(this)
        scope.visibility = if (phase != SpeechPhase.Idle) VISIBLE else GONE
        if (phase == SpeechPhase.Idle || phase == SpeechPhase.Opening) scope.clear()
        if (phase != SpeechPhase.Idle) {
            placeScope()
            scope.run(thinking = phase == SpeechPhase.Transcribing)
        }
        check.processing(phase == SpeechPhase.Transcribing)
        // The collapsed bar starts nothing by itself: idle, its key is the Hex key that starts a dictation.
        check.setImageResource(if (collapsed && phase == SpeechPhase.Idle) R.drawable.hex_mark else look.icon(R.drawable.ic_check))
        doneKey.contentDescription = context.getString(when {
            recording -> R.string.keyboard_finish_dictation
            phase == SpeechPhase.Transcribing -> R.string.h4x_finishing
            else -> R.string.keyboard_hex
        })
    }

    fun completed() = scope.completed(this)
    fun setLevel(value: Float) = scope.push(value)

    private fun icon(res: Int) = ImageView(context).apply { setImageResource(look.icon(res)); imageTintList = ColorStateList.valueOf(ink) }
    private fun shape(fill: Int, radius: Float) = GradientDrawable().apply { setColor(context.getColor(fill)); cornerRadius = radius }
    private fun pressable(fill: Int) = android.graphics.drawable.StateListDrawable().apply {
        addState(intArrayOf(android.R.attr.state_pressed), GradientDrawable().apply { shape = GradientDrawable.OVAL; setColor(context.getColor(R.color.pressed)) })
        addState(intArrayOf(), GradientDrawable().apply { shape = GradientDrawable.OVAL; setColor(context.getColor(fill)) })
    }
}

/** Dispatch release before a queued decoder callback. Keep slide-off, TalkBack and keyboard clicks. */
internal fun View.voiceClick(action: () -> Unit) {
    setOnClickListener { action() }
    val slop = android.view.ViewConfiguration.get(context).scaledTouchSlop
    setOnTouchListener { view, event ->
        when (event.actionMasked) {
            android.view.MotionEvent.ACTION_DOWN -> view.isPressed = view.isEnabled
            android.view.MotionEvent.ACTION_MOVE -> if (event.x < -slop || event.y < -slop ||
                event.x > view.width + slop || event.y > view.height + slop) view.isPressed = false
            android.view.MotionEvent.ACTION_UP -> {
                val hit = view.isPressed && view.isEnabled
                view.isPressed = false
                if (hit) view.performClick()
            }
            android.view.MotionEvent.ACTION_CANCEL -> view.isPressed = false
        }
        true
    }
}
