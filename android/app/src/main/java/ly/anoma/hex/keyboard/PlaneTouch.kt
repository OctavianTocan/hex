package ly.anoma.hex.keyboard

import ly.anoma.hex.own.hexColor

import android.graphics.Canvas
import android.graphics.Color
import android.view.MotionEvent
import android.view.View
import kotlin.math.roundToInt
import ly.anoma.hex.R
import ly.anoma.hex.speech.LetterCase
import ly.anoma.hex.typing.KeyGrid
import ly.anoma.hex.typing.KeyPoint

/** Shared pointer state for typing, sliding off a modifier and swiping across rows. */
internal class PlaneTouch(private val plane: KeyPlaneView) {
    private companion object {
        /** How far (key pitches) a swipe may go from where it went down and still be a tap that slid (iPhone Hex). */
        const val SLID_TAP_REACH = 1.6
        fun Int.isLight() = (Color.red(this) * 299 + Color.green(this) * 587 + Color.blue(this) * 114) / 1000 > 128
    }
    private val ime get() = plane.ime
    private val context get() = plane.context
    private val feedback get() = plane.feedback
    private var pendingAccents: Runnable? = null
    // SwiftKey layout's held comma: the dictation its hold is about to start, and the key whose hold started one.
    private var pendingTalk: Runnable? = null
    private var talkingKey: KeyCap? = null
    var slidOnto: KeyCap? = null
        private set
    private val onScreen = IntArray(2)
    private val hostAt = IntArray(2)
    // Keyboard › Swipe typing: the letter touch that may become a swipe (the latest finger down on a letter), the
    // swipe it became, and its trail over the keys.
    private var stroke: SwipeStroke? = null
    private var strokeKey: KeyCap? = null
    private var swipe: KeyboardEngine.SwipeContext? = null
    private val trail = SwipeTrail(plane, (plane.ink and 0xFFFFFF) or ((if (plane.ink.isLight()) 0x80 else 0x66) shl 24), context.hexColor(R.color.accent), 6 * plane.metrics.density)
    fun drawTrail(canvas: Canvas) = trail.draw(canvas)
    private val preview = SwipePreview { plane.post(it) }

    // A swipe that came back as a tap is typing its letter: where it went down says nothing of your aim.
    var slidTap = false
        private set
    /** A honeycomb flick has a dominant axis. Diagonal motion remains available to swipe typing. */
    private fun honeyGesture(key: KeyCap, x: Float, y: Float): Int {
        val dx = x / key.width.coerceAtLeast(1)
        val dy = y / key.height.coerceAtLeast(1)
        return when {
            -dy > .42f && -dy > kotlin.math.abs(dx)*1.3f -> 2
            kotlin.math.abs(dx) > .52f && kotlin.math.abs(dx) > kotlin.math.abs(dy)*1.3f -> if (dx < 0) -1 else 1
            else -> 0
        }
    }

    /** Show the key on press and its alternates after the hold delay. On lift, commit the chosen
     * alternate or the key itself. A hold used for dictation consumes the tap. */
    fun typesOnLift(k: KeyCap, preview: () -> String?, holds: () -> List<List<String>>, default: () -> Int = { 0 },
                            swipes: Boolean = false, down: (MotionEvent, Boolean) -> Unit = { _, _ -> }, type: (String?) -> Unit, done: () -> Unit = {},
                            ordered: () -> Boolean = { false }, flicks: () -> Boolean = { false }, talks: () -> Boolean = { false },
                            previewKey: () -> KeyCap = { k }, opens: () -> (() -> Unit)? = { null }) {
        var activePointer = MotionEvent.INVALID_POINTER_ID
        var borrowed: KeyCap? = null
        var borrowedText: String? = null
        var tapConnection: Any? = null
        var downX = 0f
        var downY = 0f
        var owner: Any? = null
        var session = -1L
        var downCaret = -1
        var scrub = false
        var range: HoneyRange? = null
        var count = 0
        fun finish(): Boolean {
            // The key types: its touch is no swipe any more.
            if (strokeKey === k && swipe == null) forgetStroke()
            val option = if (feedback.choosing) feedback.selected() else null
            val pressed = k.isPressed; k.isPressed = false; clearCallout()
            val other = borrowed
            val value = borrowedText
            if (pressed && other != null && option == null && !slidTap) {
                if (other.isAttachedToWindow && k.isAttachedToWindow && tapConnection != null &&
                    tapConnection === ime.currentInputConnection && session == ime.engine.honeySession &&
                    !ime.engine.secure && !plane.searching && !plane.emojiOpen) {
                    // Lent for what stood before the cursor. That changed, so the key itself types.
                    if (downCaret != ime.engine.selectionStart) type(null)
                    else if (value != null) {
                        val row = k.parent as View
                        val rowY = if (row === plane.bottomRow) plane.bottomRow.top-plane.rows.top else row.top
                        val point = KeyPoint((k.left+downX).toDouble(),(rowY+k.top+downY).toDouble())
                        plane.typeFromKey(value,plane.geometry(),point,aimed = false,calibrated = true)
                    } else if (other === plane.spaceKey) {
                        // Keep the physical space bar's gesture and suggestion shortcuts separate.
                        ime.engine.space(deliberate = false)
                        ime.engine.spaced()
                    } else other.performClick()
                }
            } else if (pressed) type(option)
            borrowed = null
            tapConnection = null
            done()
            return pressed && option == null
        }
        fun liftPointer(v: View, e: MotionEvent) {
            when {
                swipes && plane.honey != null && !feedback.choosing && swipe == null &&
                    (scrub || honeyGesture(k, e.getX(e.actionIndex)-downX, e.getY(e.actionIndex)-downY) != 0) -> {
                    val direction = honeyGesture(k,e.getX(e.actionIndex)-downX,e.getY(e.actionIndex)-downY)
                    if (strokeKey === k) forgetStroke()
                    if (plane.roll.up(k)) {
                        v.isPressed = false
                        clearCallout()
                        feedback.flick(k.face,null)
                        if (session == ime.engine.honeySession && owner != null && owner === ime.currentInputConnection && k.isAttachedToWindow) when {
                            scrub -> {
                                val amount = ((downX-e.getX(e.actionIndex))/k.width.coerceAtLeast(1)).roundToInt()
                                range?.let { ime.engine.honeyDelete(it,amount) }
                            }
                            direction == -1 && downCaret == ime.engine.selectionStart -> ime.engine.honeyRange()?.let { ime.engine.honeyDelete(it,1) }
                            direction == 1 -> ime.engine.honeyRestore()
                            direction == 2 -> plane.letters.entries.firstOrNull { it.value === k }?.key?.let { ime.engine.type(LetterCase.upper(it,plane.current?.letterLayout ?: "en").toString()) }
                        }
                        done()
                    }
                    range = null
                    owner = null
                    scrub = false
                }
                talkingKey === k -> { talkingKey = null; v.isPressed = false; ime.finishSpeech(); done() }
                swipes && strokeKey === k && swipe != null -> { plane.roll.up(k); strokeMoved(k, e); finishSwipe(); done() }
                else -> { if (strokeKey === k) forgetStroke(); if (plane.roll.up(k) && finish()) k.typedOnLift() }
            }
        }
        k.setOnTouchListener { v, e ->
            when (e.actionMasked) {
                // A second finger on the same key is a second press: the first types now.
                MotionEvent.ACTION_DOWN, MotionEvent.ACTION_POINTER_DOWN -> {
                    // A second finger on a swiping key: the swipe's word goes in first.
                    if (e.actionMasked == MotionEvent.ACTION_POINTER_DOWN && strokeKey === k && swipe != null) { plane.roll.up(k); finishSwipe() }
                    if (e.actionMasked == MotionEvent.ACTION_POINTER_DOWN && plane.roll.up(k)) finish()
                    val idx = e.actionIndex
                    activePointer = e.getPointerId(idx)
                    downX = e.getX(idx)
                    downY = e.getY(idx)
                    owner = if (swipes && plane.honey != null) ime.currentInputConnection else null
                    session = ime.engine.honeySession
                    scrub = false; range = null; count = 0
                    plane.roll.down(k) {
                        if (scrub) {
                            feedback.flick(k.face,null)
                            range = null
                            owner = null
                            scrub = false
                        }
                        finish()
                    }
                    if (swipes) strokeBegan(k, e)
                    clearCallout(); v.isPressed = true
                    // Physical calibration wins. Only an unresolved tap can
                    // consult word context, exactly once for popup and lift.
                    downCaret = ime.engine.selectionStart
                    borrowed = if (plane.splitTotal == null) plane.targets.borrowedKey(k,downX,downY) else null
                    down(e,borrowed != null)
                    tapConnection = if (borrowed != null) ime.currentInputConnection else null
                    borrowedText = borrowed?.let { cap -> plane.letters.entries.firstOrNull { it.value === cap }?.let { plane.cased(it.key) } }
                    val shown = when {
                        borrowed === plane.spaceKey -> null
                        borrowed != null && plane.current?.pad != null -> null // Pads never show letter popups.
                        borrowed != null -> borrowedText ?: borrowed?.label?.text?.toString()
                        else -> preview()
                    }
                    if (shown != null && ime.feedback.popups && ime.previewAllowed)
                        feedback.present((borrowed ?: previewKey()).face,listOf(shown))
                    val options = holds()
                    if (e.actionMasked == MotionEvent.ACTION_DOWN && talks()) {
                        // The hold starts a dictation; the key leaves the rollover, so other keys type around it.
                        pendingTalk = Runnable {
                            pendingTalk = null
                            if (v.isPressed) {
                                plane.roll.up(k); clearCallout()
                                if (ime.beginSpeech()) talkingKey = k else { v.isPressed = false; done() }
                            }
                        }
                        plane.postDelayed(pendingTalk!!, KeyboardMetrics.TALK_HOLD_MS)
                    } else if (opens() != null && !plane.host.talking) {
                        // The hold opens a page in the keys' place, so the press is over and types nothing.
                        val open = opens()
                        pendingAccents = Runnable {
                            pendingAccents = null
                            if (!v.isPressed) return@Runnable
                            v.isPressed = false; plane.roll.up(k); done()
                            if (ime.feedback.haptics) tap(context, true, Tap.Press, ime.feedback.vibrationPercent, plane)
                            open?.invoke()
                        }
                        plane.postDelayed(pendingAccents!!, ime.feedback.holdKeysMillis)
                    } else if (options.firstOrNull().isNullOrEmpty().not()) {
                        pendingAccents = Runnable {
                            if (!v.isPressed) return@Runnable
                            borrowed = null; tapConnection = null
                            feedback.hold(k.face, options, default(), ordered())
                            // Labs › Keyboard › Click when a hold opens: the press's click, felt as the options appear.
                            if (ime.feedback.holdClick && ime.feedback.haptics) tap(context, true, Tap.Press, ime.feedback.vibrationPercent, plane)
                        }
                        plane.postDelayed(pendingAccents!!, ime.feedback.holdKeysMillis)
                    }
                }
                MotionEvent.ACTION_MOVE -> {
                    if (talkingKey === k) return@setOnTouchListener true
                    val idx = e.findPointerIndex(activePointer)
                    if (idx < 0) return@setOnTouchListener true
                    val x = e.getX(idx)
                    val y = e.getY(idx)
                    if (!feedback.choosing && Math.hypot((x - downX).toDouble(), (y - downY).toDouble()) > plane.slop) {
                        pendingAccents?.let(plane::removeCallbacks); pendingAccents = null
                        pendingTalk?.let(plane::removeCallbacks); pendingTalk = null
                    }
                    if (swipes && plane.honey != null && !feedback.choosing && swipe == null &&
                        session == ime.engine.honeySession && owner != null && owner === ime.currentInputConnection) {
                        val left = (downX-x)/k.width.coerceAtLeast(1)
                        val straight = kotlin.math.abs(y-downY) < k.height*.3f
                        if (!scrub && straight && left >= 1.4f) {
                            scrub = true
                            range = if (session == ime.engine.honeySession && downCaret == ime.engine.selectionStart) ime.engine.honeyRange() else null
                            if (strokeKey === k) forgetStroke()
                            v.isPressed = false
                            clearCallout()
                        }
                        if (scrub) {
                            val amount = left.roundToInt().coerceIn(0,32)
                            if (amount != count) {
                                count = amount
                                val selection = range
                                val suffix = selection?.suffix(count)
                                // Only the count is drawn. Never expose draft text in a popup.
                                val shown = if (selection == null || suffix.isNullOrEmpty()) 0 else
                                    (1..count).firstOrNull { selection.suffix(it) == suffix } ?: count
                                feedback.flick(k.face, if (shown == 0) null else "⌫ $shown")
                            }
                            return@setOnTouchListener true
                        }
                    }
                    if (swipes && strokeMoved(k, e)) return@setOnTouchListener true
                    if (!feedback.choosing && v.isPressed && kotlin.math.abs(x - downX) > plane.slop && flicks()) {
                        // A flick: the held options open now, with no wait and no click (the finger is already moving).
                        val options = holds()
                        if (options.firstOrNull().isNullOrEmpty().not()) {
                            pendingAccents?.let(plane::removeCallbacks); pendingAccents = null
                            feedback.hold(k.face, options, default(), ordered())
                        }
                    }
                    if (feedback.choosing && v.isPressed) { val (hx, hy) = inHost(v, x, y); feedback.move(hx, hy) }
                    else if (x < -plane.slop || x > v.width + plane.slop || y < -plane.slop || y > v.height + plane.slop) {
                        if (v.isPressed) clearCallout()
                        v.isPressed = false
                    }
                }
                MotionEvent.ACTION_POINTER_UP -> {
                    if (e.getPointerId(e.actionIndex) == activePointer) {
                        activePointer = MotionEvent.INVALID_POINTER_ID
                        liftPointer(v, e)
                    }
                }
                // Gboard's lighter second tick when a key types as it lifts, but not for a held option.
                MotionEvent.ACTION_UP -> {
                    if (activePointer != MotionEvent.INVALID_POINTER_ID) {
                        activePointer = MotionEvent.INVALID_POINTER_ID
                        liftPointer(v, e)
                    }
                }
                MotionEvent.ACTION_CANCEL -> {
                    activePointer = MotionEvent.INVALID_POINTER_ID
                    if (talkingKey === k) {
                        // As the Hex key's: the keyboard going away under the finger finishes, a cancel with it up discards.
                        talkingKey = null; v.isPressed = false
                        if (DictationField.cancelledHoldFinishes(ime.isInputViewShown && plane.isShown)) ime.finishSpeech() else ime.cancelSpeech()
                        done()
                    }
                    borrowed = null; tapConnection = null
                    if (scrub) feedback.flick(k.face,null)
                    range = null; owner = null; scrub = false
                    if (strokeKey === k) cancelSwipe()
                    if (plane.roll.up(k)) { v.isPressed = false; clearCallout(); done() }
                }
            }
            true
        }
    }

    /** A slide from ?123 or shift moved: the key under the finger shows pressed, with its pop-up. */
    fun slideOver(from: View, e: MotionEvent) {
        val over = keyAt(e.rawX, e.rawY)?.takeIf { it !== from }
        if (over === slidOnto) return
        slidOnto?.isPressed = false; feedback.clear()
        slidOnto = over
        if (over == null) return
        over.isPressed = true
        val text = over.label?.text?.toString()
        if (!text.isNullOrEmpty() && ime.feedback.popups && ime.previewAllowed) feedback.present(over.face, listOf(text))
    }
    fun endSlide() { slidOnto?.isPressed = false; slidOnto = null; feedback.clear() }
    /** The slide lifted on [key]: it types, with the lift point in the rows' coordinates for the spatial model. */
    fun typeSlid(key: KeyCap, e: MotionEvent): Boolean {
        val type = plane.slides[key] ?: plane.bottomSlides[key] ?: return false
        plane.rows.getLocationOnScreen(onScreen)
        type(KeyPoint((e.rawX - onScreen[0] - plane.shiftPx(key)).toDouble(), (e.rawY - onScreen[1]).toDouble()))
        return true
    }
    private fun keyAt(x: Float, y: Float): KeyCap? {
        plane.honey?.let { grid ->
            grid.getLocationOnScreen(onScreen)
            if (y >= onScreen[1] && y < onScreen[1] + grid.height) return grid.nearest(x-onScreen[0], y-onScreen[1])?.takeIf { it in plane.slides }
        }
        for (key in plane.slides.keys + plane.bottomSlides.keys) {
            if (!key.isShown) continue
            key.getLocationOnScreen(onScreen)
            if (x >= onScreen[0] && x < onScreen[0] + key.width && y >= onScreen[1] && y < onScreen[1] + key.height) return key
        }
        return null
    }
    /** A touch in the host's coordinates, where the pop-ups are drawn. */
    private fun inHost(v: View, x: Float, y: Float): Pair<Float, Float> {
        plane.host.getLocationInWindow(hostAt); v.getLocationInWindow(onScreen)
        return (onScreen[0] - hostAt[0] + x) to (onScreen[1] - hostAt[1] + y)
    }

    // MARK: Swipe typing

    /** A finger went down on a letter key: it may become a swipe. */
    private fun strokeBegan(k: KeyCap, e: MotionEvent) {
        if (swipe != null) finishSwipe()
        // A stroke that can't be read is followed too, only so the strip can say why once it travels as a swipe would.
        if (!(ime.engine.swipes || ime.engine.swipeUnreadable) || plane.geometry() == null) { forgetStroke(); return }
        val row = k.parent as View
        val x = k.left + e.getX(e.actionIndex).toDouble()
        stroke = SwipeStroke(e.getPointerId(e.actionIndex)).also { it.add(plane.joinedX(x), row.top + k.top + e.getY(e.actionIndex).toDouble(), e.eventTime / 1000.0, x) }
        strokeKey = k
    }

    /** The finger moved: true when the touch is a swipe (now or already), which the key leaves to it. A touch becomes
     * one once it travels a key's pitch from where it went down, unless its accents already show. */
    private fun strokeMoved(k: KeyCap, e: MotionEvent): Boolean {
        val st = stroke ?: return false
        if (strokeKey !== k) return false
        val index = e.findPointerIndex(st.pointer).takeIf { it >= 0 } ?: return false
        val row = k.parent as View
        val dx = k.left.toDouble(); val dy = (row.top + k.top).toDouble()
        val active = swipe != null
        for (h in 0 until e.historySize) {
            val x = dx + e.getHistoricalX(index, h); val y = dy + e.getHistoricalY(index, h)
            st.add(plane.joinedX(x), y, e.getHistoricalEventTime(h) / 1000.0, x)
            if (active) trail.add(x.toFloat(), (y + plane.rows.top).toFloat())
        }
        val x = dx + e.getX(index); val y = dy + e.getY(index)
        if ((e.actionMasked != MotionEvent.ACTION_UP && e.actionMasked != MotionEvent.ACTION_POINTER_UP) ||
            st.drawn[st.count - 1] != x || st.ys[st.count - 1] != y) {
            st.add(plane.joinedX(x), y, e.eventTime / 1000.0, x)
            if (active) trail.add(x.toFloat(), (y + plane.rows.top).toFloat())
        }
        val grid = plane.geometry() ?: return active
        if (!active) {
            if (plane.honey != null && !feedback.choosing) {
                val across = (x - st.xs[0]) / grid.pitchX
                val rise = (st.ys[0] - y) / grid.pitchY
                // A vertical lift can leave the top row entirely. Only hand off
                // to swipe typing once the path travels across letters.
                if (rise > 0 && kotlin.math.abs(across) < .7 && rise > kotlin.math.abs(across)*1.3) return false
                // Reserve straight horizontal strokes for delete/restore. A path
                // crossing rows still belongs to the word decoder.
                if ((0 until st.count).all { kotlin.math.abs(st.ys[it] - st.ys[0]) < k.height*.3 }) return false
            }
            if (st.travelledPitches(grid.pitchX, grid.pitchY) <= 1.0 || feedback.choosing) return false
            val started = ime.engine.beginSwipe() ?: run { forgetStroke(); return false }
            swipe = started
            // The key no longer types: no pop-up, no accents, and another key going down ends the swipe first.
            k.isPressed = false; clearCallout()
            plane.roll.down(k) { finishSwipe() }
            trail.begin(List(st.count) { floatArrayOf(st.drawn[it].toFloat(), (st.ys[it] + plane.rows.top).toFloat()) })
            preview.next()
        }
        swipe?.let { s -> preview.schedule(st, s.reader, grid, s.previous) { words -> if (swipe === s) ime.engine.swipePreview(words) } }
        return true
    }

    /** The swipe's finger lifted, or another key went down: its word goes in, or a tap that slid types its letter. */
    private fun finishSwipe() {
        val st = stroke; val s = swipe; val key = strokeKey
        forgetStroke(); preview.next(); trail.fade()
        if (st == null || s == null) return
        val grid = plane.geometry() ?: run { ime.engine.cancelSwipe(); return }
        val readings = s.read(st.xs, st.ys, st.ts, st.count, grid, 8)
        val letter = key?.let { slidTap(st, it, grid) }
        if (key != null && letter != null && readings.firstOrNull()?.let { startsAndEnds(it, letter) } != true) {
            // A tap that slid ("a" dragged a little too far and back): its letter goes in as a tap's would.
            ime.engine.cancelSwipe()
            slidTap = true; key.performClick(); slidTap = false
            return
        }
        ime.engine.endSwipe(readings)
    }

    /** The system took the touch away: nothing goes in. */
    fun cancelSwipe() {
        val active = swipe != null
        forgetStroke(); preview.next()
        if (active) { trail.clear(); ime.engine.cancelSwipe() }
    }
    private fun forgetStroke() { stroke = null; strokeKey = null; swipe = null }

    /** The letter of a swipe that lifted on the key it went down on without going more than 1.6 pitches from where it
     * started (iPhone Hex's slidTapLetter), or null. */
    private fun slidTap(st: SwipeStroke, key: KeyCap, grid: KeyGrid): Char? {
        if (!st.withinPitches(SLID_TAP_REACH, grid.pitchX, grid.pitchY)) return null
        val row = key.parent as View
        val x = st.drawn[st.count - 1]; val y = st.ys[st.count - 1]
        if (x < key.left || x >= key.right || y < row.top + key.top || y >= row.top + key.bottom) return null
        return plane.caseKeys.firstOrNull { it.second === key }?.first
    }
    /** Whether [word] begins and ends on [letter]'s key ("lol" on l): a word a swipe that comes back to its key can mean. */
    private fun startsAndEnds(word: String, letter: Char): Boolean {
        fun base(c: Char) = java.text.Normalizer.normalize(c.lowercaseChar().toString(), java.text.Normalizer.Form.NFD).first()
        return word.length > 1 && base(word.first()) == letter && base(word.last()) == letter
    }

    fun releaseTalkKey() {
        talkingKey?.isPressed = false
        talkingKey = null
    }

    fun clearCallout() {
        pendingAccents?.let(plane::removeCallbacks); pendingAccents = null
        pendingTalk?.let(plane::removeCallbacks); pendingTalk = null
        feedback.clear()
    }
}
