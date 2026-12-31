package ly.anoma.hex.keyboard

import android.graphics.Color
import android.graphics.Rect
import android.graphics.drawable.ColorDrawable
import android.view.Gravity
import android.view.MotionEvent
import android.view.ViewConfiguration
import android.view.View
import android.os.SystemClock
import android.view.WindowManager
import android.view.WindowInsets
import android.widget.PopupWindow
import ly.anoma.hex.own.Moves
import ly.anoma.hex.speech.SpeechPhase
import kotlin.math.roundToInt

/** An optional, IME-token-attached dictation control, above the composer while h4x is visible.
 * It uses the same capture and editor transaction as the Hex key: never another recorder, a global overlay,
 * an accessibility service, another app's window token, or a send action. A rejected popup leaves the strip usable. */
internal class FloatingDictation(private val host: KeyboardView, private val ime: HexKeyboard, private val visibilityChanged: (Boolean) -> Unit, private val available: () -> Boolean) {
    private val context = host.context
    private val moves = Moves.of(context)
    private fun dp(value: Int) = (value * context.resources.displayMetrics.density).roundToInt()
    private val where = IntArray(2)
    private val lastBox = Rect()
    private var area: PillPlacement.Area? = null
    private var actualBox: PillPlacement.Box? = null
    private val drag = FloatingDrag()
    private val slop = ViewConfiguration.get(context).scaledTouchSlop
    private val wait = ViewConfiguration.getLongPressTimeout().toLong()
    private var pressed: View? = null
    private val hold = Runnable { if (owns() && drag.hold(SystemClock.uptimeMillis(), wait)) acknowledgeHold() }
    private var visible = false
    private fun report(showing: Boolean) { if (showing != visible) { visible = showing; visibilityChanged(showing) } }
    private var phase = SpeechPhase.Idle
    private var session = -1
    private var connection: android.view.inputmethod.InputConnection? = null
    private val content = FloatingSurface(context, FloatingSurface.Actions(
        mic = { if (owns() && phase == SpeechPhase.Idle) ime.beginSpeech() },
        cancel = { if (owns() && phase != SpeechPhase.Idle) ime.cancelSpeech() },
        finish = { if (owns() && phase in setOf(SpeechPhase.Opening, SpeechPhase.Listening)) ime.finishSpeech() },
        touch = ::moveBody, canMove = ::owns, reset = ::resetPosition, nudge = ::nudge,
    ))
    private val popup = PopupWindow(content, dp(48), dp(52), false).apply {
        setBackgroundDrawable(ColorDrawable(Color.TRANSPARENT))
        isTouchable = true; isOutsideTouchable = false; isTouchModal = false
        inputMethodMode = PopupWindow.INPUT_METHOD_NOT_NEEDED
        setIsLaidOutInScreen(true); setIsClippedToScreen(true)
        // The themed enter/exit Transitions are separate from animationStyle. A dismissed window must be gone
        // before a new owner or size is shown; otherwise two microphone faces cross-fade during an editor switch.
        animationStyle = 0; enterTransition = null; exitTransition = null
        setOnDismissListener { report(false); cancelGesture() }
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
        phase = next
        if (switched) cancelGesture()
        content.status(next)
        arrange()
    }

    fun heard(words: String) {
        if (!owns() || phase != SpeechPhase.Listening || !popup.isShowing || !moves.liveWords) return
        content.heard(words)
    }
    fun suppressWords() = content.heard("")
    fun level(value: Float) { if (popup.isShowing && owns()) content.level(value) }

    /** A layout, rotation or field change may shift the composer. The popup uses only its own tiny rectangle; everything
     * else remains touchable by the app. No full-size transparent input catcher is ever created. */
    fun arrange() { host.removeCallbacks(place); if (allowed()) host.post(place) else dismiss() }
    /** One body: a short deliberate tap dictates, a hold explicitly arms movement, and pre-hold motion cancels the tap.
     * During a recording only the centre is movable; the two existing controls cannot become a drag. */
    private fun moveBody(view: View, event: MotionEvent, micBody: Boolean): Boolean {
        if (!owns()) { cancelGesture(); return false }
        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                cancelGesture()
                drag.down(actualBox, event.rawX, event.rawY, event.eventTime, micBody && phase == SpeechPhase.Idle)
                pressed = view
                view.drawableHotspotChanged(event.x, event.y); view.isPressed = drag.pressing
                host.postDelayed(hold, wait)
            }
            MotionEvent.ACTION_POINTER_DOWN -> { cancelGesture(); position() }
            MotionEvent.ACTION_MOVE, MotionEvent.ACTION_UP -> {
                if (drag.move(area, event.rawX, event.rawY, event.eventTime, wait, slop, moves.floatingAnchor)) acknowledgeHold()
                if (!drag.pressing) { view.isPressed = false; host.removeCallbacks(hold) }
                if (drag.draft != null) position()
                if (event.actionMasked == MotionEvent.ACTION_UP) {
                    val release = drag.up(event.eventTime, wait)
                    cancelGesture()
                    when (release) {
                        is FloatingDrag.Release.Save -> if (owns()) { moves.floatingAnchor = release.anchor; position() }
                        FloatingDrag.Release.Tap -> if (micBody && owns() && phase == SpeechPhase.Idle) view.performClick()
                        FloatingDrag.Release.None -> Unit
                    }
                }
            }
            MotionEvent.ACTION_CANCEL -> { cancelGesture(); position() }
        }
        return true
    }
    private fun acknowledgeHold() { pressed?.isPressed = false; ButtonFeel.hold(context) }
    private fun cancelGesture() { host.removeCallbacks(hold); pressed?.isPressed = false; pressed = null; drag.cancel() }
    private fun resetPosition() { cancelGesture(); moves.floatingAnchor = FloatingAnchor.DEFAULT; position() }
    private fun nudge(x: Int, y: Int) {
        val a = area ?: return; val b = actualBox ?: return
        cancelGesture()
        moves.floatingAnchor = FloatingAnchor.from(a, b, b.x + dp(x).toFloat(), b.y + dp(y).toFloat(), moves.floatingAnchor)
        position()
    }
    private fun position() {
        if (!allowed() || rejected == ime.editorSession) return dismiss()
        if (!owns() && popup.isShowing) {
            val next = phase
            dismiss(); phase = next; content.status(next, animate = false)
        }
        val metrics = ime.getSystemService(WindowManager::class.java)?.currentWindowMetrics ?: return dismiss()
        val bounds = metrics.bounds
        host.getLocationOnScreen(where)
        val mask = WindowInsets.Type.systemBars() or WindowInsets.Type.displayCutout()
        val bars = metrics.windowInsets.getInsetsIgnoringVisibility(mask)
        val root = host.rootWindowInsets?.getInsetsIgnoringVisibility(mask)
        val left = maxOf(bounds.left + maxOf(bars.left, root?.left ?: 0), where[0]) + dp(8)
        val right = minOf(bounds.right - maxOf(bars.right, root?.right ?: 0), where[0] + host.width) - dp(8)
        val top = bounds.top + maxOf(bars.top, root?.top ?: 0, dp(24)) + dp(4)
        // Stop above the actual keyboard and a usual one-line composer. Never cover keys or gesture/navigation controls.
        val bottom = where[1] - dp(52)
        val available = PillPlacement.Area(left, top, right - left, bottom - top)
        val size = moves.floatingSize
        content.setLook(size, moves.floatingOpacity)
        val height = dp(FloatingLook.scale(52, size))
        val active = phase != SpeechPhase.Idle
        val wanted = dp(FloatingLook.wanted(size, moves.floatingWidth, active))
        val minimum = dp(FloatingLook.minimum(size, active))
        val placedBox = (drag.draft ?: moves.floatingAnchor).fit(available, wanted, height, minimum) ?: return dismiss()
        session = ime.editorSession; connection = ime.currentInputConnection
        val placed = runCatching {
            if (popup.isShowing) {
                if (lastBox.left != placedBox.x || lastBox.top != placedBox.y || lastBox.width() != placedBox.w || lastBox.height() != placedBox.h)
                    popup.update(placedBox.x, placedBox.y, placedBox.w, placedBox.h)
            } else {
                popup.width = placedBox.w; popup.height = placedBox.h
                popup.showAtLocation(host, Gravity.TOP or Gravity.LEFT, placedBox.x, placedBox.y)
            }
        }.isSuccess
        if (!placed) { rejected = session; dismiss() }
        else {
            area = available; actualBox = placedBox; lastBox.set(placedBox.x, placedBox.y, placedBox.x + placedBox.w, placedBox.y + placedBox.h)
            report(popup.isShowing && owns())
        }
    }

    /** @cc: no content or interactive window survives a field/window exit. Pending positioning is cancelled too. */
    fun dismiss() {
        host.removeCallbacks(place); cancelGesture()
        runCatching { popup.dismiss() }; report(false)
        content.clear(); phase = SpeechPhase.Idle; lastBox.setEmpty(); area = null; actualBox = null
        session = -1; connection = null
    }
}
