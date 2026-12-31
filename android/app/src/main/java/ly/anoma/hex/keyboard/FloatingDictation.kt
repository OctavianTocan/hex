package ly.anoma.hex.keyboard

import android.graphics.Color
import android.graphics.Rect
import android.graphics.drawable.ColorDrawable
import android.view.Gravity
import android.view.MotionEvent
import android.view.ViewConfiguration
import android.view.WindowManager
import android.view.WindowInsets
import android.widget.PopupWindow
import ly.anoma.hex.own.Moves
import ly.anoma.hex.speech.SpeechPhase
import kotlin.math.roundToInt

/** An optional, IME-token-attached dictation control, above the composer while h4x is visible.
 * It uses the same capture and editor transaction as the Hex key: never another recorder, a global overlay,
 * an accessibility service, another app's window token, or a send action. A rejected popup leaves the strip usable. */
internal class FloatingDictation(private val host: KeyboardView, private val ime: HexKeyboard, private val available: () -> Boolean) {
    private val context = host.context
    private val moves = Moves.of(context)
    private fun dp(value: Int) = (value * context.resources.displayMetrics.density).roundToInt()
    private val where = IntArray(2)
    private val lastBox = Rect()
    private var area: PillPlacement.Area? = null
    private var actualBox: PillPlacement.Box? = null
    private val drag = FloatingDrag()
    private val slop = ViewConfiguration.get(context).scaledTouchSlop
    private var phase = SpeechPhase.Idle
    private var session = -1
    private var connection: android.view.inputmethod.InputConnection? = null
    private val content = FloatingSurface(context, FloatingSurface.Actions(
        mic = { if (owns() && phase == SpeechPhase.Idle) ime.beginSpeech() },
        cancel = { if (owns() && phase != SpeechPhase.Idle) ime.cancelSpeech() },
        finish = { if (owns() && phase in setOf(SpeechPhase.Opening, SpeechPhase.Listening)) ime.finishSpeech() },
        touch = ::moveHandle, canMove = ::owns, reset = ::resetPosition, nudge = ::nudge,
    ))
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
        phase = next
        if (switched) drag.cancel()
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
    /** Only the actual handle owns a drag. A microphone tap still belongs to the existing speech action. */
    private fun moveHandle(event: MotionEvent): Boolean {
        if (!owns()) { drag.cancel(); return false }
        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN -> drag.down(actualBox, event.rawX, event.rawY)
            MotionEvent.ACTION_POINTER_DOWN -> { drag.interrupt(); position() }
            MotionEvent.ACTION_MOVE -> {
                if (drag.move(area, event.rawX, event.rawY, slop, moves.floatingAnchor)) ButtonFeel.hold(context)
                if (drag.draft != null) position()
            }
            MotionEvent.ACTION_UP -> when (val release = drag.up()) {
                is FloatingDrag.Release.Save -> if (owns()) { moves.floatingAnchor = release.anchor; position() }
                FloatingDrag.Release.Reset -> content.resetHandle()
                FloatingDrag.Release.None -> Unit
            }
            MotionEvent.ACTION_CANCEL -> { drag.cancel(); position() }
        }
        return true
    }
    private fun resetPosition() { drag.cancel(); moves.floatingAnchor = FloatingAnchor.DEFAULT; position() }
    private fun nudge(x: Int, y: Int) {
        val a = area ?: return; val b = actualBox ?: return
        moves.floatingAnchor = FloatingAnchor.from(a, b, b.x + dp(x).toFloat(), b.y + dp(y).toFloat(), moves.floatingAnchor)
        position()
    }
    private fun position() {
        if (!allowed() || rejected == ime.editorSession) return dismiss()
        if (!owns() && popup.isShowing) dismiss()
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
        val side = FloatingLook.scale(48, size)
        val height = dp(FloatingLook.scale(52, size))
        val idle = phase == SpeechPhase.Idle
        val wanted = dp(side + if (idle) side else FloatingLook.width(moves.floatingWidth, side))
        val minimum = dp(if (idle) side * 2 else side * 3 + 48)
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
        else { area = available; actualBox = placedBox; lastBox.set(placedBox.x, placedBox.y, placedBox.x + placedBox.w, placedBox.y + placedBox.h) }
    }

    /** @cc: no content or interactive window survives a field/window exit. Pending positioning is cancelled too. */
    fun dismiss() {
        host.removeCallbacks(place)
        runCatching { popup.dismiss() }
        content.clear(); phase = SpeechPhase.Idle; lastBox.setEmpty(); area = null; actualBox = null; drag.cancel()
        session = -1; connection = null
    }
}
