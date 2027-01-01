package ly.anoma.hex.keyboard

import ly.anoma.hex.own.hexColor

import android.content.Context
import android.graphics.drawable.GradientDrawable
import android.text.TextUtils
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import androidx.core.view.ViewCompat
import ly.anoma.hex.R
import ly.anoma.hex.own.VoiceShape
import ly.anoma.hex.speech.SpeechPhase
import ly.anoma.hex.useInter
import kotlin.math.roundToInt

/** Same native surface for the actual IME-owned popup and a synthetic non-recording Settings preview.
 * It cannot read an editor, open a microphone or choose a destination. Only the real popup supplies actions. */
internal class FloatingSurface(context: Context, private val actions: Actions? = null) : FrameLayout(context) {
    data class Actions(val mic: () -> Unit, val cancel: () -> Unit, val finish: () -> Unit, val touch: (View, MotionEvent, Boolean) -> Boolean,
                       val canMove: () -> Boolean, val reset: () -> Unit, val nudge: (Int, Int) -> Unit,
                       val canFinish: () -> Boolean, val finishChange: () -> Unit,
                       val canCollapse: () -> Boolean, val collapse: () -> Unit)
    private fun dp(value: Int) = (value * resources.displayMetrics.density).roundToInt()
    private val scope = DotScopeView(context)
    private var size = -1; private var opacity = -1; private var phase = SpeechPhase.Idle
    private var retireFinishHold: (() -> Unit)? = null
    private val mic = barKey(context, ImageView(context).apply { setImageResource(R.drawable.ic_own_dictate) }, VoiceShape.Scallop) {
        actions?.mic?.invoke()
    }.apply { contentDescription = context.getString(R.string.floating_mic_action); tooltipText = contentDescription }
    private val cancel = barKey(context, ImageView(context).apply { setImageResource(R.drawable.ic_cancel) }, VoiceShape.Round) {
        actions?.cancel?.invoke()
    }.apply { contentDescription = context.getString(R.string.voice_only_back) }
    private val done = barKey(context, ImageView(context).apply { setImageResource(R.drawable.ic_check) }, VoiceShape.Square) {
        actions?.finish?.invoke()
    }.apply { contentDescription = context.getString(R.string.keyboard_finish_dictation) }
    private val label = TextView(context).apply {
        useInter(500); textSize = 12f; includeFontPadding = false; gravity = Gravity.CENTER
        setTextColor(context.hexColor(R.color.ink)); isSingleLine = true; ellipsize = TextUtils.TruncateAt.START
        setPadding(dp(6), 0, dp(6), 0)
        importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_YES
    }
    private val well = FrameLayout(context).apply {
        addView(label, FrameLayout.LayoutParams(-1, dp(18), Gravity.BOTTOM))
    }
    private val active = LinearLayout(context).apply {
        layoutDirection = View.LAYOUT_DIRECTION_LTR; gravity = Gravity.CENTER_VERTICAL
        addView(cancel, LinearLayout.LayoutParams(dp(48), -1))
        addView(well, LinearLayout.LayoutParams(0, -1, 1f))
        addView(done, LinearLayout.LayoutParams(dp(48), -1))
    }
    private val activeSurface = FrameLayout(context).apply {
        background = GradientDrawable().apply { setColor(context.hexColor(R.color.key)); cornerRadius = dp(26).toFloat() }
        clipToOutline = true
        scope.corner = dp(26).toFloat()
        addView(scope, LayoutParams(-1, -1))
        addView(active, LayoutParams(-1, -1))
        scope.between(this, (cancel as ViewGroup).getChildAt(0), (done as ViewGroup).getChildAt(0))
    }
    /** The idle mic is the whole drag body. While recording, its centre is movable without borrowing Cancel or Finish. */
    private fun movable(body: View, micBody: Boolean) {
        val act = actions ?: return
        body.isFocusable = true; body.isClickable = micBody
        body.setOnTouchListener { view, event -> act.touch(view, event, micBody) }
        fun action(id: Int, run: () -> Unit) { ViewCompat.addAccessibilityAction(body, context.getString(id)) { _, _ -> if (!act.canMove()) false else { run(); true } } }
        action(R.string.pill_up) { act.nudge(0, -32) }; action(R.string.pill_down) { act.nudge(0, 32) }
        action(R.string.pill_left) { act.nudge(-32, 0) }; action(R.string.pill_right) { act.nudge(32, 0) }
        action(R.string.floating_reset_position) { act.reset() }
    }
    init {
        layoutDirection = View.LAYOUT_DIRECTION_LTR
        addView(activeSurface, LayoutParams(-1, -1))
        addView(mic, FrameLayout.LayoutParams(-1, -1, Gravity.CENTER))
        movable(mic, true)
        movable(well, false)
        if (actions != null) {
            well.contentDescription = context.getString(R.string.floating_move_action); well.tooltipText = well.contentDescription
            // Retain the native finish-as-change hold and accessible collapse action without another recording strip.
            retireFinishHold = done.voiceClick(hold = actions.finishChange, holds = actions.canFinish, action = actions.finish)
            ViewCompat.addAccessibilityAction(well, context.getString(R.string.own_hide_keys)) { _, _ ->
                if (!actions.canCollapse()) false else { actions.collapse(); true }
            }
        } else {
            importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS
            for (key in listOf(mic, cancel, done)) { key.setOnTouchListener(null); key.setOnClickListener(null); key.isClickable = false; key.isFocusable = false }
        }
        status(SpeechPhase.Idle, animate = false)
    }

    fun status(next: SpeechPhase, animate: Boolean = true) {
        val switched = (phase == SpeechPhase.Idle) != (next == SpeechPhase.Idle)
        if (switched || next == SpeechPhase.Transcribing) retireFinishHold?.invoke()
        val opening = phase == SpeechPhase.Idle && next != SpeechPhase.Idle || next == SpeechPhase.Opening
        if (opening || next == SpeechPhase.Idle) { scope.clear(); label.text = ""; scope.alpha = 1f }
        phase = next
        val idle = next == SpeechPhase.Idle
        mic.visibility = if (idle) View.VISIBLE else View.GONE
        activeSurface.visibility = if (idle) View.GONE else View.VISIBLE
        if (switched && animate && android.animation.ValueAnimator.areAnimatorsEnabled()) {
            val target = if (idle) mic else activeSurface
            target.animate().cancel(); target.alpha = .45f; target.animate().alpha(1f).setDuration(150).start()
        }
        done.isEnabled = next != SpeechPhase.Transcribing
        done.alpha = if (done.isEnabled) 1f else .4f
        done.contentDescription = context.getString(if (done.isEnabled) R.string.keyboard_finish_dictation else R.string.h4x_finishing)
        if (!idle) {
            scope.run(thinking = next == SpeechPhase.Transcribing)
            if (next == SpeechPhase.Transcribing) label.setText(R.string.h4x_finishing)
        }
    }

    fun heard(words: String) {
        label.text = words.takeLast(120).dropWhile { it.isLowSurrogate() }.replace('\n', ' ')
        scope.alpha = if (label.text.isEmpty()) 1f else if (scope.isRadiance) .65f else .4f
    }
    fun level(value: Float) = scope.push(value)
    /** A settings-only sample of the actual view; it has no action callbacks and cannot start a capture. */
    fun preview(recording: Boolean, sample: String) {
        check(actions == null)
        clear()
        if (recording) { status(SpeechPhase.Listening, animate = false); heard(sample); scope.push(.48f) }
    }
    fun clear() {
        retireFinishHold?.invoke(); cancel.isPressed = false
        status(SpeechPhase.Idle, animate = false); mic.animate().cancel(); activeSurface.animate().cancel()
        mic.alpha = 1f; activeSurface.alpha = 1f
    }
    override fun onDetachedFromWindow() { clear(); super.onDetachedFromWindow() }
    fun setLook(selected: Int, chosenOpacity: Int) {
        if (selected != size) {
            size = selected
            fun scale(n: Int) = dp(FloatingLook.scale(n, selected))
            // The body covers the entire idle face. Recording's fixed 48dp touch targets and
            // full-height middle rail are deliberately independent of idle mic size.
            val face = mic as ViewGroup
            face.getChildAt(0).layoutParams = FrameLayout.LayoutParams(scale(38), scale(38), Gravity.CENTER)
            face.getChildAt(1).layoutParams = FrameLayout.LayoutParams(scale(20), scale(20), Gravity.CENTER)
        }
        if (chosenOpacity != opacity) {
            opacity = chosenOpacity
            val alpha = opacity / 100f
            // Fade only the colored surfaces. The microphone, cancel/check glyphs and transcript remain opaque.
            for (key in listOf(mic, cancel, done)) (key as ViewGroup).getChildAt(0).alpha = alpha
            activeSurface.background.alpha = (255 * alpha).roundToInt()
        }
    }
}
