package ly.anoma.hex.keyboard

import android.graphics.Color
import android.graphics.Rect
import android.graphics.drawable.ColorDrawable
import android.graphics.drawable.GradientDrawable
import android.text.TextUtils
import android.view.Gravity
import android.view.View
import android.view.WindowInsets
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.PopupWindow
import android.widget.TextView
import ly.anoma.hex.R
import ly.anoma.hex.own.Moves
import ly.anoma.hex.own.VoiceShape
import ly.anoma.hex.speech.SpeechPhase
import ly.anoma.hex.useInter
import kotlin.math.roundToInt

/** An optional, IME-token-attached dictation control, above the composer while h4x is visible.
 * It uses the same capture and editor transaction as the Hex key: never another recorder, a global overlay,
 * an accessibility service, another app's window token, or a send action. A rejected popup leaves the strip usable. */
internal class FloatingDictation(private val host: KeyboardView, private val ime: HexKeyboard, private val available: () -> Boolean) {
    private val context = host.context
    private val moves = Moves.of(context)
    private fun dp(value: Int) = (value * context.resources.displayMetrics.density).roundToInt()
    private val scope = DotScopeView(context)
    private val where = IntArray(2)
    private val lastBox = Rect()
    private var phase = SpeechPhase.Idle
    private var session = -1
    private var connection: android.view.inputmethod.InputConnection? = null
    private val mic = barKey(context, ImageView(context).apply { setImageResource(R.drawable.ic_own_dictate) }, VoiceShape.Scallop) {
        if (owns() && phase == SpeechPhase.Idle) ime.beginSpeech()
    }.apply { contentDescription = context.getString(R.string.floating_dictation) }
    private val cancel = barKey(context, ImageView(context).apply { setImageResource(R.drawable.ic_cancel) }, VoiceShape.Round) {
        if (owns() && phase != SpeechPhase.Idle) ime.cancelSpeech()
    }.apply { contentDescription = context.getString(R.string.voice_only_back) }
    private val done = barKey(context, ImageView(context).apply { setImageResource(R.drawable.ic_check) }, VoiceShape.Square) {
        if (owns() && phase in setOf(SpeechPhase.Opening, SpeechPhase.Listening)) ime.finishSpeech()
    }.apply { contentDescription = context.getString(R.string.keyboard_finish_dictation) }
    private val label = TextView(context).apply {
        useInter(500); textSize = 12f; includeFontPadding = false; gravity = Gravity.CENTER
        setTextColor(context.getColor(R.color.ink)); isSingleLine = true; ellipsize = TextUtils.TruncateAt.START
        setPadding(dp(6), 0, dp(6), 0)
        importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_YES
    }
    private val well = FrameLayout(context).apply {
        background = GradientDrawable().apply { setColor(context.getColor(R.color.key)); cornerRadius = dp(24).toFloat() }
        clipToOutline = true
        addView(scope, FrameLayout.LayoutParams(-1, -1))
        addView(label, FrameLayout.LayoutParams(-1, dp(18), Gravity.BOTTOM))
    }
    private val active = LinearLayout(context).apply {
        gravity = Gravity.CENTER_VERTICAL
        addView(cancel, LinearLayout.LayoutParams(dp(48), -1))
        addView(well, LinearLayout.LayoutParams(0, dp(44), 1f))
        addView(done, LinearLayout.LayoutParams(dp(48), -1))
    }
    private val content = FrameLayout(context).apply {
        addView(active, FrameLayout.LayoutParams(-1, -1))
        addView(mic, FrameLayout.LayoutParams(dp(48), dp(48), Gravity.CENTER))
    }
    private val popup = PopupWindow(content, dp(48), dp(52), false).apply {
        setBackgroundDrawable(ColorDrawable(Color.TRANSPARENT))
        isTouchable = true; isOutsideTouchable = false; isTouchModal = false
        inputMethodMode = PopupWindow.INPUT_METHOD_NOT_NEEDED
        setIsLaidOutInScreen(true); setIsClippedToScreen(true)
        animationStyle = 0
    }
    private val place = Runnable { position() }
    private var rejected = -1
    private fun allowed() = moves.floatingVoice && available() && host.isAttachedToWindow && host.isShown &&
        ime.isInputViewShown && !ime.isFullscreenMode && ime.currentInputConnection != null && ime.engine.mayReadAloud && !ime.engine.exerciseField
    private fun owns() = allowed() && session == ime.editorSession && connection != null && connection === ime.currentInputConnection

    /** The normal strip remains authoritative. Its recording phase drives this control, not the other way round. */
    fun status(next: SpeechPhase) {
        if (!allowed()) { dismiss(); return }
        val switched = (phase == SpeechPhase.Idle) != (next == SpeechPhase.Idle)
        val opening = phase == SpeechPhase.Idle && next != SpeechPhase.Idle || next == SpeechPhase.Opening
        if (opening || next == SpeechPhase.Idle) { scope.clear(); label.text = "" }
        phase = next
        val idle = next == SpeechPhase.Idle
        mic.visibility = if (idle) View.VISIBLE else View.GONE
        active.visibility = if (idle) View.GONE else View.VISIBLE
        if (switched && android.animation.ValueAnimator.areAnimatorsEnabled()) {
            val target = if (idle) mic else active
            target.animate().cancel(); target.alpha = .45f; target.animate().alpha(1f).setDuration(150).start()
        }
        done.isEnabled = next != SpeechPhase.Transcribing
        done.alpha = if (done.isEnabled) 1f else .4f
        done.contentDescription = context.getString(if (done.isEnabled) R.string.keyboard_finish_dictation else R.string.h4x_finishing)
        if (!idle) {
            scope.run(thinking = next == SpeechPhase.Transcribing)
            if (next == SpeechPhase.Transcribing) label.setText(R.string.h4x_finishing)
        }
        arrange()
    }

    fun heard(words: String) {
        if (!owns() || phase != SpeechPhase.Listening || !popup.isShowing || !moves.liveWords) return
        label.text = words.takeLast(120).dropWhile { it.isLowSurrogate() }.replace('\n', ' ')
    }
    fun suppressWords() { label.text = "" }
    fun level(value: Float) { if (popup.isShowing && owns()) scope.push(value) }

    /** A layout, rotation or field change may shift the composer. The popup uses only its own tiny rectangle; everything
     * else remains touchable by the app. No full-size transparent input catcher is ever created. */
    fun arrange() { host.removeCallbacks(place); if (allowed()) host.post(place) else dismiss() }
    private fun position() {
        if (!allowed() || rejected == ime.editorSession) return dismiss()
        if (!owns() && popup.isShowing) dismiss()
        val bounds = ime.getSystemService(android.view.WindowManager::class.java)?.maximumWindowMetrics?.bounds ?: return
        host.getLocationOnScreen(where)
        val topInset = host.rootWindowInsets?.getInsetsIgnoringVisibility(WindowInsets.Type.systemBars() or WindowInsets.Type.displayCutout())?.top ?: 0
        val left = maxOf(bounds.left, where[0]) + dp(8)
        val right = minOf(bounds.right, where[0] + host.width) - dp(8)
        val width = minOf(dp(if (phase == SpeechPhase.Idle) 48 else 240), right - left)
        val height = dp(52)
        // Above the keyboard and usual one-line composer; don't block a compact/split keyboard or place over status bars.
        val top = bounds.top + topInset + dp(4)
        val y = where[1] - height - dp(52)
        if (width < dp(if (phase == SpeechPhase.Idle) 48 else 144) || y < top) return dismiss()
        val x = right - width
        session = ime.editorSession; connection = ime.currentInputConnection
        val placed = runCatching {
            if (popup.isShowing) {
                if (lastBox.left != x || lastBox.top != y || lastBox.width() != width || lastBox.height() != height) popup.update(x, y, width, height)
            }
            else {
                popup.width = width; popup.height = height
                popup.showAtLocation(host, Gravity.TOP or Gravity.LEFT, x, y)
            }
        }.isSuccess
        if (!placed) { rejected = session; dismiss() }
        else lastBox.set(x, y, x + width, y + height)
    }

    /** @cc: no content or interactive window survives a field/window exit. Pending positioning is cancelled too. */
    fun dismiss() {
        host.removeCallbacks(place)
        runCatching { popup.dismiss() }
        scope.clear(); label.text = ""; phase = SpeechPhase.Idle; lastBox.setEmpty()
        session = -1; connection = null
    }
}
