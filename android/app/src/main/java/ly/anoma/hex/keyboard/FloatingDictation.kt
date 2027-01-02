package ly.anoma.hex.keyboard

import androidx.core.view.WindowInsetsCompat
import ly.anoma.hex.R
import ly.anoma.hex.safeDisplay
import ly.anoma.hex.safeInsets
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

/** An optional, IME-token-attached dictation control, movable across the safe display while h4x is visible.
 * It uses the same capture and editor transaction as the Hex key: never another recorder, a global overlay,
 * an accessibility service, another app's window token, or a send action. A rejected popup leaves the strip usable. */
internal class FloatingDictation(private val host: KeyboardView, private val ime: HexKeyboard, private val presentationChanged: (FloatingPresentation) -> Unit, private val global: () -> Boolean = {false}, private val available: () -> Boolean) {
    private val context = host.context
    private val moves = Moves.of(context)
    private val anywhere=ly.anoma.hex.own.AnywhereLook(context)
    private fun savedPosition()=if(global())FloatingPosition(anywhere.anchor(),true)else moves.floatingPosition
    private fun savePosition(value:FloatingPosition){if(global())anywhere.anchor(value.anchor)else moves.floatingPosition=value}
    private fun dp(value: Int) = (value * context.resources.displayMetrics.density).roundToInt()
    private val where = IntArray(2)
    private val lastBox = Rect()
    private var area: PillPlacement.Area? = null
    private var actualBox: PillPlacement.Box? = null
    private val drag = FloatingDrag()
    private val voiceHold=FloatingVoiceHold()
    private val voiceWait=maxOf(350L,ViewConfiguration.getLongPressTimeout().toLong().takeIf{it>500L}?:350L)
    private var dragOrigin = FloatingAnchor.DEFAULT
    private val slop = ViewConfiguration.get(context).scaledTouchSlop
    private val wait = FloatingLook.holdWait(ViewConfiguration.getLongPressTimeout().toLong())
    private var pressed: View? = null
    private val hold = Runnable {
        if(owns()){
            if(voiceHold.active){if(voiceHold.due(SystemClock.uptimeMillis(),voiceWait))startHeldSpeech()}
            else if(drag.hold(SystemClock.uptimeMillis(),wait))acknowledgeHold()
        }
    }
    private var presentation = FloatingPresentation.Hidden
    private fun report(next: FloatingPresentation) {
        if (next != presentation) { presentation = next; presentationChanged(next) }
    }
    private fun reportPlaced() {
        report(when {
            !popup.isShowing || !content.isAttachedToWindow || !owns() -> FloatingPresentation.Hidden
            phase == SpeechPhase.Idle -> FloatingPresentation.Idle
            else -> FloatingPresentation.Recording
        })
    }
    private var phase = SpeechPhase.Idle
    private var session = -1
    private var connection: android.view.inputmethod.InputConnection? = null
    private val content = FloatingSurface(context, FloatingSurface.Actions(
        mic = { if (owns() && phase == SpeechPhase.Idle) ime.beginSpeech() },
        cancel = { if (owns() && phase != SpeechPhase.Idle) ime.cancelSpeech() },
        finish = { if (canFinish()) ime.finishSpeech() },
        touch = ::moveBody, canMove = ::owns, reset = ::resetPosition, nudge = ::nudge,
        canFinish = ::canFinish, finishChange = { if (canFinish()) ime.finishAsChange() },
        canCollapse = ::canCollapse, collapse = { if (canCollapse()) ime.collapseKeys(stays = true) },
        retainMic={moves.floatingStartGesture!=ly.anoma.hex.own.FloatingStartGesture.Move},
    ), buddyAllowed={ime.engine.companionField()})
    private val popup = PopupWindow(content, dp(48), dp(52), false).apply {
        setBackgroundDrawable(ColorDrawable(Color.TRANSPARENT))
        isTouchable = true; isOutsideTouchable = false; isTouchModal = false
        inputMethodMode = PopupWindow.INPUT_METHOD_NOT_NEEDED
        setIsLaidOutInScreen(true); setIsClippedToScreen(true)
        // The themed enter/exit Transitions are separate from animationStyle. A dismissed window must be gone
        // before a new owner or size is shown; otherwise two microphone faces cross-fade during an editor switch.
        animationStyle = 0; enterTransition = null; exitTransition = null
        setOnDismissListener { report(FloatingPresentation.Hidden); cancelGesture() }
    }
    init {
        content.addOnAttachStateChangeListener(object : View.OnAttachStateChangeListener {
            override fun onViewAttachedToWindow(v: View) { reportPlaced() }
            override fun onViewDetachedFromWindow(v: View) { report(FloatingPresentation.Hidden) }
        })
    }
    private val place = Runnable { position() }
    private var rejected = -1
    private fun allowed() = (moves.floatingVoice||global()) && available() && host.isAttachedToWindow && host.isShown &&
        ime.isInputViewShown && !ime.isFullscreenMode && ime.currentInputConnection != null && ime.engine.mayReadAloud && !ime.engine.exerciseField
    private fun owns() = allowed() && session == ime.editorSession && connection != null && connection === ime.currentInputConnection
    private fun canFinish() = owns() && phase in setOf(SpeechPhase.Opening, SpeechPhase.Listening)
    private fun canCollapse() = owns() && phase != SpeechPhase.Idle && !host.compact && !ime.instructing

    /** The normal strip remains authoritative. Its recording phase drives this control, not the other way round. */
    fun status(next: SpeechPhase) {
        if (!allowed()) { dismiss(); return }
        val switched = (phase == SpeechPhase.Idle) != (next == SpeechPhase.Idle)
        val changed = next != phase
        phase = next
        if(switched&&!(phase==SpeechPhase.Idle&&next!=SpeechPhase.Idle&&voiceHold.inFlight))cancelGesture()
        if(next==SpeechPhase.Transcribing&&voiceHold.inFlight)cancelGesture()
        if (changed) content.status(next)
        if(voiceHold.inFlight&&next!=SpeechPhase.Idle&&next!=SpeechPhase.Transcribing)heldFeedback()
        // Change an already owned face and its actual geometry on this event.
        // On first placement keep the keyboard fallback until the popup is attached.
        if (popup.isShowing && owns()) position() else arrange()
    }

    fun heard(words: String) {
        if (!owns() || phase != SpeechPhase.Listening || !popup.isShowing || !moves.liveWords) return
        content.heard(words)
    }
    fun suppressWords() = content.heard("")
    fun level(value: Float) { if (popup.isShowing && owns()) content.level(value) }
    fun buddyKey(){if(phase==SpeechPhase.Idle&&popup.isShowing&&owns())content.buddyKey()}

    /** A layout, rotation or field change may shift the composer. The popup uses only its own tiny rectangle; everything
     * else remains touchable by the app. No full-size transparent input catcher is ever created. */
    fun arrange() { host.removeCallbacks(place); if (allowed()) host.post(place) else dismiss() }
    /** One body: a short deliberate tap dictates; a hold or deliberate drag arms movement, and early motion retires the tap.
     * During a recording the whole centre is movable; Cancel, Hide keys and Finish never become a drag. */
    private fun moveBody(view: View, event: MotionEvent, micBody: Boolean): Boolean {
        if (!owns()) { cancelGesture(); return false }
        if(voiceHold.active||micBody&&phase==SpeechPhase.Idle&&moves.floatingStartGesture!=ly.anoma.hex.own.FloatingStartGesture.Move&&event.actionMasked==MotionEvent.ACTION_DOWN)
            return voiceBody(view,event)
        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                cancelGesture()
                dragOrigin = screenAnchor()
                drag.down(actualBox, event.rawX, event.rawY, event.eventTime, micBody && phase == SpeechPhase.Idle)
                pressed = view
                view.drawableHotspotChanged(event.x, event.y); view.isPressed = drag.tapEligible
                host.postDelayed(hold, wait)
            }
            MotionEvent.ACTION_POINTER_DOWN -> { cancelGesture(); position() }
            MotionEvent.ACTION_MOVE, MotionEvent.ACTION_UP -> {
                if (drag.move(area, event.rawX, event.rawY, event.eventTime, wait, slop, dragOrigin)) acknowledgeHold()
                if (!drag.tapEligible) view.isPressed = false
                if (!drag.pressing) host.removeCallbacks(hold)
                if (drag.draft != null) position()
                if (event.actionMasked == MotionEvent.ACTION_UP) {
                    val release = drag.up(event.eventTime, wait)
                    cancelGesture()
                    when (release) {
                        is FloatingDrag.Release.Save -> if (owns()) { savePosition(FloatingPosition(release.anchor, fullScreen = true)); position() }
                        FloatingDrag.Release.Tap -> if (micBody && owns() && phase == SpeechPhase.Idle) view.performClick()
                        FloatingDrag.Release.None -> Unit
                    }
                }
            }
            MotionEvent.ACTION_CANCEL -> { cancelGesture(); position() }
        }
        return true
    }
    private fun startHeldSpeech(){
        // Starting is marked before beginSpeech: its real phase callback may
        // be synchronous while the original root pointer is still held.
        if(!owns()||phase!=SpeechPhase.Idle){voiceHold.started(false);return}
        drag.cancel();acknowledgeHold()
        voiceHold.started(ime.beginSpeech());heldFeedback()
    }
    private fun heldFeedback(){
        if(!voiceHold.inFlight){content.heldCue(null);return}
        val hint=if(voiceHold.armed)R.string.floating_release_cancel else if(voiceHold.style==ly.anoma.hex.own.FloatingStartGesture.SlideCancel)
            if(voiceHold.direction<0)R.string.floating_slide_cancel_left else R.string.floating_slide_cancel_right else R.string.floating_release_finish
        content.heldCue(hint,voiceHold.armed)
    }
    private fun voiceBody(view:View,event:MotionEvent):Boolean {
        val id=event.getPointerId(event.actionIndex)
        when(event.actionMasked){
            MotionEvent.ACTION_DOWN->{
                cancelGesture();dragOrigin=screenAnchor();val current=area?:return true
                voiceHold.down(moves.floatingStartGesture,event.rawX,event.rawY,event.eventTime,id,if(event.rawX-current.x>=dp(64))-1 else 1)
                drag.down(actualBox,event.rawX,event.rawY,event.eventTime,true);pressed=view;view.isPressed=true;host.postDelayed(hold,voiceWait)
            }
            MotionEvent.ACTION_MOVE,MotionEvent.ACTION_UP->{
                val up=event.actionMasked==MotionEvent.ACTION_UP;val before=voiceHold.armed
                if(voiceHold.motion(event.rawX,event.rawY,event.eventTime,id,voiceWait,slop,dp(56),allowStart=!up))startHeldSpeech()
                if(voiceHold.state==FloatingVoiceHold.State.Moving){host.removeCallbacks(hold);view.isPressed=false
                    if(drag.move(area,event.rawX,event.rawY,event.eventTime,wait,slop,dragOrigin))acknowledgeHold()
                    if(drag.draft!=null)position()
                }
                if(before!=voiceHold.armed){ButtonFeel.hold(context);heldFeedback()}
                if(up){
                    val result=voiceHold.release(event.eventTime,id,voiceWait);val moved=if(result==FloatingVoiceHold.Release.Move)drag.up(event.eventTime,wait)else FloatingDrag.Release.None
                    cancelGesture()
                    when(result){
                        FloatingVoiceHold.Release.Tap->if(owns()&&phase==SpeechPhase.Idle)view.performClick()
                        FloatingVoiceHold.Release.Move->if(moved is FloatingDrag.Release.Save&&owns()){savePosition(FloatingPosition(moved.anchor,true));position()}
                        FloatingVoiceHold.Release.Finish->if(canFinish())ime.finishSpeech()
                        FloatingVoiceHold.Release.Cancel->if(canFinish())ime.cancelSpeech()
                        FloatingVoiceHold.Release.None->position()
                    }
                }
            }
            MotionEvent.ACTION_CANCEL,MotionEvent.ACTION_POINTER_DOWN,MotionEvent.ACTION_POINTER_UP->{
                val cancelOwned=voiceHold.inFlight&&canFinish();cancelGesture();if(cancelOwned)ime.cancelSpeech()else position()
            }
        }
        return true
    }
    private fun acknowledgeHold() { pressed?.isPressed = false; ButtonFeel.hold(context) }
    private fun cancelGesture() { host.removeCallbacks(hold); pressed?.isPressed = false;if(pressed!=null)content.retireIdleTouch();pressed = null; drag.cancel();voiceHold.clear();content.heldCue(null) }
    private fun resetPosition() { cancelGesture(); if(global())anywhere.reset()else moves.floatingPosition = FloatingPosition.DEFAULT; position() }
    private fun screenAnchor(): FloatingAnchor {
        val a = area ?: return savedPosition().anchor
        val b = actualBox ?: return savedPosition().anchor
        return FloatingAnchor.from(a, b, b.x.toFloat(), b.y.toFloat(), savedPosition().anchor)
    }
    private fun nudge(x: Int, y: Int) {
        val a = area ?: return; val b = actualBox ?: return
        cancelGesture()
        savePosition(FloatingPosition(FloatingAnchor.from(a, b, b.x + dp(x).toFloat(), b.y + dp(y).toFloat(), screenAnchor()), fullScreen = true))
        position()
    }
    private fun position() {
        if (!allowed() || rejected == ime.editorSession) return dismiss()
        if (!owns() && popup.isShowing) {
            val next = phase
            dismiss(); phase = next; content.status(next, animate = false)
        }
        val mask = WindowInsetsCompat.Type.systemBars() or WindowInsetsCompat.Type.displayCutout() or WindowInsetsCompat.Type.mandatorySystemGestures()
        val metrics = ime.getSystemService(WindowManager::class.java)?.safeDisplay(context, host, mask = mask) ?: return dismiss()
        val bounds = metrics.bounds
        host.getLocationOnScreen(where)
        val bars = metrics.insets
        val root = host.safeInsets(mask)
        val viewport = FloatingViewport.of(PillPlacement.Area(bounds.left, bounds.top, bounds.width(), bounds.height()),
            FloatingInsets(maxOf(bars.left, root?.left ?: 0), maxOf(bars.top, root?.top ?: 0),
                maxOf(bars.right, root?.right ?: 0), maxOf(bars.bottom, root?.bottom ?: 0)),
            PillPlacement.Area(where[0], where[1], host.width, host.height), dp(8), dp(4), dp(24), dp(48))
        // A geometry change retires an unfinished pointer sequence rather than saving a coordinate in a different viewport.
        if (area != null && area != viewport.screen && pressed != null) cancelGesture()
        val size = if(global())anywhere.size else moves.floatingSize
        content.setLook(size, if(global())anywhere.opacity else moves.floatingOpacity)
        val active = phase != SpeechPhase.Idle
        val height = dp(FloatingLook.height(size, active))
        val wanted = dp(FloatingLook.wanted(size, moves.floatingWidth, active))
        val minimum = dp(FloatingLook.minimum(size, active))
        val chosen = drag.draft?.let { FloatingPosition(it, fullScreen = true) } ?: savedPosition()
        val placedBox = viewport.fit(chosen, wanted, height, minimum) ?: return dismiss()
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
            area = viewport.screen; actualBox = placedBox; lastBox.set(placedBox.x, placedBox.y, placedBox.x + placedBox.w, placedBox.y + placedBox.h)
            reportPlaced()
        }
    }

    /** @cc: no content or interactive window survives a field/window exit. Pending positioning is cancelled too. */
    fun dismiss() {
        host.removeCallbacks(place); cancelGesture()
        runCatching { popup.dismiss() }; report(FloatingPresentation.Hidden)
        content.clear(); phase = SpeechPhase.Idle; lastBox.setEmpty(); area = null; actualBox = null
        session = -1; connection = null
    }
}
