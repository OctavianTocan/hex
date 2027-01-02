package ly.anoma.hex.keyboard

import ly.anoma.hex.own.hexColor

import android.animation.ValueAnimator
import android.content.Context
import android.content.res.ColorStateList
import android.graphics.drawable.GradientDrawable
import android.text.TextUtils
import android.util.TypedValue
import android.view.Gravity
import android.view.View
import android.view.animation.PathInterpolator
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.TextView
import ly.anoma.hex.R
import ly.anoma.hex.own.ConcentricPill
import ly.anoma.hex.own.FinishIcon
import ly.anoma.hex.own.KeyLook
import ly.anoma.hex.own.VoiceFace
import ly.anoma.hex.own.VoiceShape
import ly.anoma.hex.speech.SpeechPhase
import ly.anoma.hex.useInter
import kotlin.math.roundToInt

/** The keyboard with its keys hidden: one floating pill. Show keyboard stays on the left. The right key finishes a
 * dictation, held as an instruction for the text, or starts the next one. Holding Show keyboard picks another keyboard. Between them is the light while recording, then Undo or a note. */
internal class VoicePill(context: Context, tap: () -> Unit, private val expand: () -> Unit, undo: () -> Unit, switch: () -> Unit, change: () -> Unit,
                         private val middle: ly.anoma.hex.own.PillMiddle? = null) : FrameLayout(context) {
    private val density = resources.displayMetrics.density
    private fun dp(value: Int) = (value * density).roundToInt()
    private val look = KeyLook(context)
    private val ink = context.hexColor(R.color.ink)
    /** What stands between the keys without a dictation, uncovered by its light. */
    private val rest = object : FrameLayout(context) {
        val veil = ly.anoma.hex.own.Unveil(::invalidate)
        override fun dispatchDraw(canvas: android.graphics.Canvas) = veil.draw(canvas, width.toFloat(), height.toFloat()) { super.dispatchDraw(canvas) }
        // What the light still covers can't be pressed.
        override fun onInterceptTouchEvent(event: android.view.MotionEvent) = veil.active
    }
    private val scope = DotScopeView(context, rest.veil) { settle() }
    // The retiring light stays in this layer, under the keys.
    private val light = FrameLayout(context)
    private val rightFace = VoiceFace(context, VoiceShape.Scallop, context.hexColor(R.color.modifier))
    private val rightIcon = FinishIcon(context)
    private val buddyMic = ly.anoma.hex.own.BuddyMicrophoneView(context)
    private val keyboardKey = key(VoiceFace(context, VoiceShape.Scallop, context.hexColor(R.color.modifier)), ImageView(context).apply { setImageResource(look.icon(R.drawable.ic_keyboard)) },
        R.string.voice_bar_show_keyboard, expand, switch) { true }
    private val rightKey = key(rightFace, rightIcon, R.string.keyboard_hex, tap, change) { phase == SpeechPhase.Opening || phase == SpeechPhase.Listening }
    private val undoChip = TextView(context)
    private val note = TextView(context)
    /** The grip exposes docking and one-handed, screen-reader-accessible movement and width controls. */
    val grip = FrameLayout(context).apply {
        isFocusable = true; contentDescription = context.getString(R.string.pill_move)
        tooltipText = contentDescription
        addView(View(context).apply { importantForAccessibility = IMPORTANT_FOR_ACCESSIBILITY_NO
            background = GradientDrawable().apply { setColor(context.hexColor(R.color.quiet)); cornerRadius = dp(2).toFloat() }
            alpha = .5f
        },LayoutParams(dp(26),dp(3),Gravity.CENTER))
    }
    private var phase = SpeechPhase.Idle
    var leaving = false
        private set
    /** Whether [view] starts or ends a dictation, which Dictation sounds may answer. */
    fun dictates(view: View) = view === rightKey
    /** Only the surface fades, never the existing controls, reading text or microphone state. */
    fun floatingOpacity(percent: Int) { background?.alpha = (255 * percent.coerceIn(FloatingLook.OPACITY) / 100f).roundToInt() }
    private var canUndo = false

    init {
        background = GradientDrawable().apply { setColor(context.hexColor(R.color.sheet)); cornerRadius = ConcentricPill.radius(dp(HEIGHT).toFloat()) }
        clipToOutline = true
        elevation = 3f * density
        scope.corner = ConcentricPill.radius(dp(HEIGHT).toFloat())
        scope.importantForAccessibility = IMPORTANT_FOR_ACCESSIBILITY_NO
        light.addView(scope, LayoutParams(-1, -1))
        addView(light, LayoutParams(-1, -1))
        note.apply {
            useInter(500); setTextColor(context.hexColor(R.color.quiet)); setTextSize(TypedValue.COMPLEX_UNIT_SP, 14f)
            gravity = Gravity.CENTER; includeFontPadding = false; maxLines = 2; ellipsize = TextUtils.TruncateAt.END
            setAutoSizeTextTypeUniformWithConfiguration(11, 14, 1, TypedValue.COMPLEX_UNIT_SP)
        }
        addView(rest, LayoutParams(-1, -1))
        middle?.let { rest.addView(it, LayoutParams(-1, -1).apply { marginStart = dp(SIDE); marginEnd = dp(SIDE) }) }
        rest.addView(note, LayoutParams(-1, -1).apply { marginStart = dp(SIDE); marginEnd = dp(SIDE) })
        undoChip.apply {
            setText(R.string.keyboard_undo); contentDescription = context.getString(R.string.keyboard_undo_dictation)
            useInter(500); setTextColor(ink); setTextSize(TypedValue.COMPLEX_UNIT_DIP, 14f)
            gravity = Gravity.CENTER; includeFontPadding = false; isFocusable = true
            val chip = android.graphics.drawable.InsetDrawable(GradientDrawable().apply {
                setColor(context.hexColor(R.color.modifier)); cornerRadius = (dp(46)-2*dp(5))/2f
            }, 0, dp(5), 0, dp(5))
            background = android.graphics.drawable.RippleDrawable(
                ColorStateList.valueOf(androidx.core.graphics.ColorUtils.setAlphaComponent(ink, (255 * VoiceFace.SOFT).toInt())), chip, null)
            val spacing = ConcentricPill.labeled(dp(46)-2*dp(5), dp(18), dp(12))
            setPaddingRelative(spacing.leading, 0, spacing.trailing, 0); compoundDrawablePadding = dp(6)
            minimumWidth = dp(48)
            setCompoundDrawablesRelative(context.getDrawable(look.icon(R.drawable.ic_undo))?.mutate()?.apply {
                setTint(ink); setBounds(0, 0, dp(18), dp(18))
            }, null, null, null)
            voiceClick(action = undo)
        }
        if (middle == null) rest.addView(undoChip, LayoutParams(LayoutParams.WRAP_CONTENT, dp(46), Gravity.CENTER))
        else {
            // Beside the tools or words there is room for its arrow only.
            undoChip.text = ""; undoChip.compoundDrawablePadding = 0; undoChip.minimumWidth = 0
            val inset = (dp(UNDO)-dp(18))/2
            undoChip.setPaddingRelative(inset, 0, inset, 0)
            rest.addView(undoChip, LayoutParams(dp(UNDO), dp(46), Gravity.CENTER_VERTICAL or Gravity.START).apply { marginStart = dp(SIDE) })
        }
        addView(keyboardKey, LayoutParams(dp(SIDE), -1, Gravity.START))
        rightKey.addView(buddyMic,LayoutParams(dp(38),dp(38),Gravity.CENTER))
        addView(rightKey, LayoutParams(dp(SIDE), -1, Gravity.END))
        addView(grip,LayoutParams(dp(44),dp(12),Gravity.TOP or Gravity.CENTER_HORIZONTAL))
        scope.between(this, keyboardKey.getChildAt(0), rightKey.getChildAt(0))
        accessibilityLiveRegion = View.ACCESSIBILITY_LIVE_REGION_POLITE
        status(SpeechPhase.Idle, "")
    }

    /** Up from the bottom edge, growing, once the keyboard has slid away. The light opens anew with it. */
    fun enter() {
        if (!ValueAnimator.areAnimatorsEnabled()) return
        scaleX = SMALL; scaleY = SMALL; alpha = 0f; translationY = DROP * density
        animate().scaleX(1f).scaleY(1f).alpha(1f).translationY(0f).setDuration(260)
            .setInterpolator(PathInterpolator(.05f, .7f, .1f, 1f)).start()
    }
    /** The same way back, before the keyboard comes. */
    fun leave(then: () -> Unit) {
        if (leaving) return
        if (!isShown || !ValueAnimator.areAnimatorsEnabled()) return then()
        leaving = true
        animate().scaleX(SMALL).scaleY(SMALL).alpha(0f).translationY(DROP * density).setDuration(150)
            .setInterpolator(PathInterpolator(.3f, 0f, .8f, .15f)).withEndAction(then).start()
    }
    override fun dispatchTouchEvent(event: android.view.MotionEvent) = leaving || super.dispatchTouchEvent(event)

    fun status(next: SpeechPhase, message: String) {
        val started = phase == SpeechPhase.Idle && next != SpeechPhase.Idle
        if (next == SpeechPhase.Idle) scope.dismiss(light)
        if (next == SpeechPhase.Idle || started || next == SpeechPhase.Opening) scope.clear()
        phase = next
        val idle = phase == SpeechPhase.Idle
        val processing = phase == SpeechPhase.Transcribing
        scope.visibility = if (idle) GONE else VISIBLE
        if (!idle) {
            scope.run(thinking = processing)
        }
        note.text = if (idle) message else ""
        contentDescription = if (idle) null else message
        rightFace.become(if (idle) VoiceShape.Scallop else VoiceShape.Square, context.hexColor(R.color.modifier),
            if (idle) VoiceFace.SOFT else VoiceFace.STRONG)
        rightIcon.setImageResource(look.icon(if (idle) R.drawable.ic_own_dictate else R.drawable.ic_check))
        val glyph = (look.voiceIcon(if (idle) R.drawable.ic_own_dictate else R.drawable.ic_check) * density).roundToInt()
        if (rightIcon.layoutParams.width != glyph) rightIcon.layoutParams = LayoutParams(glyph, glyph, Gravity.CENTER)
        rightIcon.processing(processing)
        rightKey.isEnabled = !processing
        externalControlsChanged()
        rightKey.contentDescription = context.getString(when {
            idle -> R.string.keyboard_hex
            processing -> R.string.h4x_finishing
            else -> R.string.keyboard_finish_dictation
        })
        settle()
    }

    fun externalControlsChanged(){
        rightKey.visibility=if(phase==SpeechPhase.Idle&&ly.anoma.hex.own.AnywhereLink.keyboardExternalControls)INVISIBLE else VISIBLE
        val eligible=look.buddyMicActive&&(context as? HexKeyboard)?.engine?.companionField()==true
        val decorated=buddyMic.present(phase,eligible&&rightKey.visibility==VISIBLE)
        rightIcon.visibility=if(decorated)INVISIBLE else VISIBLE
    }

    fun undo(offered: Boolean) { canUndo = offered; settle() }
    fun completed() = scope.completed(light)
    fun setLevel(value: Float) {scope.push(value);buddyMic.level(value)}

    /** The light uncovers it as it leaves. A note that needs reading comes before the others. */
    private fun settle() {
        val free = phase == SpeechPhase.Idle
        val quiet = free && note.text.isEmpty()
        middle?.let {
            if (quiet && it.visibility != VISIBLE) it.arrange()
            it.visibility = if (quiet) VISIBLE else GONE
            val start = dp(if (canUndo) SIDE + UNDO + 2 else SIDE)
            (it.layoutParams as LayoutParams).run { if (marginStart != start) { marginStart = start; it.layoutParams = this } }
        }
        note.visibility = if (free && note.text.isNotEmpty()) VISIBLE else GONE
        val undo = free && canUndo && note.text.isEmpty()
        if (undo && undoChip.visibility != VISIBLE && !scope.exiting) { undoChip.alpha = 0f; undoChip.animate().alpha(1f).setDuration(120).start() }
        if (!undo || scope.exiting) { undoChip.animate().cancel(); undoChip.alpha = 1f }
        undoChip.visibility = if (undo) VISIBLE else GONE
    }

    private fun key(face: VoiceFace, icon: ImageView, label: Int, action: () -> Unit, hold: () -> Unit, holds: () -> Boolean) = FrameLayout(context).apply {
        isSoundEffectsEnabled = false; isFocusable = true
        contentDescription = context.getString(label)
        val size = (VoiceFace.FACE * density).roundToInt()
        addView(View(context).apply { isDuplicateParentStateEnabled = true; background = face }, LayoutParams(size, size, Gravity.CENTER))
        icon.imageTintList = ColorStateList.valueOf(ink)
        val glyph = (look.voiceIcon(if (icon === rightIcon) R.drawable.ic_own_dictate else R.drawable.ic_keyboard) * density).roundToInt()
        addView(icon, LayoutParams(glyph, glyph, Gravity.CENTER))
        voiceClick(hold, holds, action)
    }

    companion object {
        const val HEIGHT = 54
        private const val SIDE = 54
        private const val UNDO = 40
        private const val SMALL = .55f
        private const val DROP = 40f
    }
}
