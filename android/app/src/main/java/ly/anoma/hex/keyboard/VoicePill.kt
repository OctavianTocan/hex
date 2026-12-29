package ly.anoma.hex.keyboard

import android.animation.ValueAnimator
import android.content.Context
import android.content.res.ColorStateList
import android.graphics.drawable.GradientDrawable
import android.text.TextUtils
import android.util.TypedValue
import android.view.Gravity
import android.view.View
import android.view.animation.DecelerateInterpolator
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.TextView
import ly.anoma.hex.R
import ly.anoma.hex.own.FinishIcon
import ly.anoma.hex.own.KeyLook
import ly.anoma.hex.own.VoiceFace
import ly.anoma.hex.own.VoiceShape
import ly.anoma.hex.speech.SpeechPhase
import ly.anoma.hex.useInter
import kotlin.math.roundToInt

/** The keyboard with its keys hidden: one floating pill. Show keyboard stays on the left. The right key finishes a
 * dictation or starts the next one. Between them is the light while recording, then Undo or a note. */
internal class VoicePill(context: Context, tap: () -> Unit, private val expand: () -> Unit, undo: () -> Unit) : FrameLayout(context) {
    private val density = resources.displayMetrics.density
    private fun dp(value: Int) = (value * density).roundToInt()
    private val look = KeyLook(context)
    private val ink = context.getColor(R.color.ink)
    private val scope = DotScopeView(context) { settle() }
    // The retiring light stays in this layer, under the keys.
    private val light = FrameLayout(context)
    private val rightFace = VoiceFace(context, VoiceShape.Scallop, context.getColor(R.color.modifier))
    private val rightIcon = FinishIcon(context)
    private val keyboardKey = key(VoiceFace(context, VoiceShape.Scallop, context.getColor(R.color.modifier)), ImageView(context).apply { setImageResource(look.icon(R.drawable.ic_keyboard)) },
        R.string.voice_bar_show_keyboard, expand)
    private val rightKey = key(rightFace, rightIcon, R.string.keyboard_hex, tap)
    private val undoChip = TextView(context)
    private val note = TextView(context)
    private var phase = SpeechPhase.Idle
    private var carried = false
    private var canUndo = false

    init {
        background = GradientDrawable().apply { setColor(context.getColor(R.color.sheet)); cornerRadius = HEIGHT / 2f * density }
        clipToOutline = true
        elevation = 3f * density
        scope.corner = HEIGHT / 2f * density
        scope.importantForAccessibility = IMPORTANT_FOR_ACCESSIBILITY_NO
        light.addView(scope, LayoutParams(-1, -1))
        addView(light, LayoutParams(-1, -1))
        note.apply {
            useInter(500); setTextColor(context.getColor(R.color.quiet)); setTextSize(TypedValue.COMPLEX_UNIT_SP, 14f)
            gravity = Gravity.CENTER; includeFontPadding = false; maxLines = 2; ellipsize = TextUtils.TruncateAt.END
            setAutoSizeTextTypeUniformWithConfiguration(11, 14, 1, TypedValue.COMPLEX_UNIT_SP)
        }
        addView(note, LayoutParams(-1, -1).apply { marginStart = dp(SIDE); marginEnd = dp(SIDE) })
        undoChip.apply {
            setText(R.string.own_tool_undo); contentDescription = context.getString(R.string.keyboard_undo_dictation)
            useInter(500); setTextColor(ink); setTextSize(TypedValue.COMPLEX_UNIT_DIP, 14f)
            gravity = Gravity.CENTER; includeFontPadding = false; isFocusable = true
            val chip = android.graphics.drawable.InsetDrawable(GradientDrawable().apply {
                setColor(context.getColor(R.color.modifier)); cornerRadius = 18f * density
            }, 0, dp(5), 0, dp(5))
            background = android.graphics.drawable.RippleDrawable(
                ColorStateList.valueOf(androidx.core.graphics.ColorUtils.setAlphaComponent(ink, (255 * VoiceFace.SOFT).toInt())), chip, null)
            setPadding(dp(14), 0, dp(16), 0); compoundDrawablePadding = dp(6)
            setCompoundDrawablesRelative(context.getDrawable(look.icon(R.drawable.ic_undo))?.mutate()?.apply {
                setTint(ink); setBounds(0, 0, dp(18), dp(18))
            }, null, null, null)
            voiceClick(undo)
        }
        addView(undoChip, LayoutParams(LayoutParams.WRAP_CONTENT, dp(46), Gravity.CENTER))
        addView(keyboardKey, LayoutParams(dp(SIDE), -1, Gravity.START))
        addView(rightKey, LayoutParams(dp(SIDE), -1, Gravity.END))
        accessibilityLiveRegion = View.ACCESSIBILITY_LIVE_REGION_POLITE
        status(SpeechPhase.Idle, "")
    }

    /** The keys hid under a running dictation. */
    fun adopt(other: DotScopeView) {
        scope.adopt(other); carried = true
        if (!ValueAnimator.areAnimatorsEnabled()) return
        scaleX = .94f; scaleY = .94f
        animate().scaleX(1f).scaleY(1f).setDuration(180).setInterpolator(DecelerateInterpolator()).start()
    }

    fun status(next: SpeechPhase, message: String) {
        val started = phase == SpeechPhase.Idle && next != SpeechPhase.Idle
        if (next == SpeechPhase.Idle) scope.dismiss(light)
        if (next == SpeechPhase.Idle || !carried && (started || next == SpeechPhase.Opening)) scope.clear()
        carried = false
        phase = next
        val idle = phase == SpeechPhase.Idle
        val processing = phase == SpeechPhase.Transcribing
        scope.visibility = if (idle) GONE else VISIBLE
        if (!idle) {
            // Radiance lights the whole pill. The other pictures keep clear of the keys.
            val aside = if (scope.fillsWell) 0 else dp(SIDE)
            scope.layoutParams = LayoutParams(-1, -1).apply { marginStart = aside; marginEnd = aside }
            scope.run(thinking = processing)
        }
        note.text = if (idle) message else ""
        contentDescription = if (idle) null else message
        rightFace.become(if (idle) VoiceShape.Scallop else VoiceShape.Square, context.getColor(R.color.modifier),
            if (idle) VoiceFace.SOFT else VoiceFace.STRONG)
        rightIcon.setImageResource(look.icon(if (idle) R.drawable.ic_mic else R.drawable.ic_check))
        rightIcon.processing(processing)
        rightKey.isEnabled = !processing
        rightKey.contentDescription = context.getString(when {
            idle -> R.string.keyboard_hex
            processing -> R.string.h4x_finishing
            else -> R.string.keyboard_finish_dictation
        })
        settle()
    }

    fun undo(offered: Boolean) { canUndo = offered; settle() }
    fun completed() = scope.completed(light)
    fun setLevel(value: Float) = scope.push(value)

    /** Undo waits for the light to leave. A note that needs reading comes before it. */
    private fun settle() {
        val free = phase == SpeechPhase.Idle && !scope.exiting
        note.visibility = if (free && note.text.isNotEmpty()) VISIBLE else GONE
        undoChip.visibility = if (free && canUndo && note.text.isEmpty()) VISIBLE else GONE
    }

    private fun key(face: VoiceFace, icon: ImageView, label: Int, action: () -> Unit) = FrameLayout(context).apply {
        isSoundEffectsEnabled = false; isFocusable = true
        contentDescription = context.getString(label)
        addView(View(context).apply { isDuplicateParentStateEnabled = true; background = face }, LayoutParams(dp(38), dp(38), Gravity.CENTER))
        icon.imageTintList = ColorStateList.valueOf(ink)
        addView(icon, LayoutParams(dp(21), dp(21), Gravity.CENTER))
        voiceClick(action)
    }

    companion object {
        const val HEIGHT = 54
        private const val SIDE = 56
    }
}
