package ly.anoma.hex.keyboard

import android.media.AudioManager
import android.view.MotionEvent
import android.view.View
import android.view.ViewConfiguration
import ly.anoma.hex.R
import ly.anoma.hex.typing.KeyPoint

internal class SpacePress(private val plane: KeyPlaneView) : View.OnTouchListener {
    private var step = KeyboardMetrics.CURSOR_STEP * plane.metrics.density
    private var spaceGesture = SpaceGesture(KeyboardMetrics.CURSOR_START * plane.metrics.density, step, plane.slop.toFloat())
    /** While a slide moves the cursor, with Cursor ruler on. */
    var ruler: CursorRuler? = null
        private set
    private var slideFrom = 0f
    /** The finger's way for a character follows the setting while the ruler is on, and is Gboard's otherwise. */
    private fun measure() {
        val feedback = plane.ime.feedback
        val now = (if (feedback.cursorRuler) feedback.cursorRulerStep.toFloat() else KeyboardMetrics.CURSOR_STEP) * plane.metrics.density
        if (now == step) return
        step = now
        spaceGesture = SpaceGesture(KeyboardMetrics.CURSOR_START * plane.metrics.density, step, plane.slop.toFloat())
    }
    private fun closeRuler() { if (ruler != null) { ruler = null; plane.invalidate() } }
    private var cursorSlide: CursorSlide? = null
    var point: KeyPoint? = null
    /** Labs › Keyboard › Hold space to dictate: the space bar's hold started a dictation, which it finishes on lifting. */
    private var talkingSpace = false
    private var heldSpaceKey: KeyCap? = null
    private val holdSpace = Runnable {
        val spaceKey = heldSpaceKey ?: return@Runnable
        // Not while the emoji search is open: its keys type into the search, and a hold there is a space.
        if (!spaceKey.isPressed || !spaceGesture.still || plane.searching) return@Runnable
        when (plane.ime.feedback.holdSpace.hold) {
            HoldSpace.Hold.LanguageList -> { spaceKey.isPressed = false; spaceKey.performLongClick() }
            HoldSpace.Hold.Trackpad -> { spaceGesture.hold(); tap(plane.context, plane.ime.feedback.haptics, Tap.Press, plane.ime.feedback.vibrationPercent, plane) }
            // As the Hex key held: the key leaves the rollover, so other keys type around it, and it types no space.
            HoldSpace.Hold.Dictation -> {
                plane.roll.up(spaceKey); plane.clearCallout()
                talkingSpace = plane.ime.beginSpeech()
                if (!talkingSpace) spaceKey.isPressed = false
            }
        }
    }
    // A press that leaves the key still types its space on lifting: a quick tap that drifts must
    // never lose it. Only a slide that moved the cursor, the long press's menu, or a hold (Labs), types none.
    // Each space bar (two while split) follows its own finger.
    private var pointer = MotionEvent.INVALID_POINTER_ID
    private fun finishSpace(v: View) {
        plane.removeCallbacks(holdSpace)
        closeRuler()
        val pressed = v.isPressed
        val slid = cursorSlide != null || spaceGesture.held
        v.isPressed = false
        cursorSlide = null
        // A hold that dictated types no space: lifting finishes the dictation, as the Hex key's lift does.
        if (talkingSpace) { reset(); plane.ime.finishSpeech(); return }
        val typed = pressed && (plane.searching || spaceGesture.up())
        if (typed) v.performClick()
        point = null
        if (typed && !slid) (v as KeyCap).typedOnLift()
    }
    override fun onTouch(v: View, e: MotionEvent): Boolean {
        when (e.actionMasked) {
            MotionEvent.ACTION_DOWN, MotionEvent.ACTION_POINTER_DOWN -> {
                if (e.actionMasked == MotionEvent.ACTION_POINTER_DOWN && plane.roll.up(v)) finishSpace(v)
                val idx = e.actionIndex
                heldSpaceKey = v as KeyCap
                pointer = e.getPointerId(idx)
                val x = e.getX(idx); val y = e.getY(idx)
                // Another key going down while space is held types the space first, unless it moved the cursor.
                plane.roll.down(v) {
                    plane.removeCallbacks(holdSpace); val typing = v.isPressed && (plane.searching || (cursorSlide == null && !spaceGesture.held))
                    v.isPressed = false; cursorSlide = null; closeRuler()
                    if (typing) v.performClick()
                    point = null
                }
                closeRuler(); measure()
                v.isPressed = true; cursorSlide = null; spaceGesture.down(x, y, e.eventTime)
                point = KeyPoint((v.left + x - plane.shiftPx(v)).toDouble(), (plane.bottomRow.top - plane.rows.top + y).toDouble())
                if (!plane.searching) plane.postDelayed(holdSpace, plane.ime.feedback.holdSpaceMillis(ViewConfiguration.getLongPressTimeout().toLong()))
            }
            MotionEvent.ACTION_MOVE -> {
                if (v !== heldSpaceKey) return true
                val idx = e.findPointerIndex(pointer)
                if (v.isPressed && idx >= 0 && !talkingSpace) {
                    val characters = spaceGesture.move(e.getX(idx), e.getY(idx), e.eventTime)
                    if (!spaceGesture.still) plane.removeCallbacks(holdSpace)
                    // After a hold the trackpad starts at the first whole character, not on a drift under one.
                    if (characters != null && !plane.searching && (characters != 0 || cursorSlide != null)) {
                        if (cursorSlide == null && plane.ime.feedback.cursorRuler) {
                            // The first character is there at once: the ruler starts from where that one is.
                            slideFrom = e.getX(idx) - characters * step
                            ruler = CursorRuler(plane, v as KeyCap, step)
                        }
                        val moved = (cursorSlide ?: plane.ime.engine.cursorSlide().also { cursorSlide = it }).moveTo(characters)
                        // The text goes the other way under the needle than the cursor over the text.
                        ruler?.move(slideFrom - e.getX(idx))
                        if (moved) plane.slideTick()
                    }
                }
            }
            MotionEvent.ACTION_POINTER_UP -> {
                if (v === heldSpaceKey && e.getPointerId(e.actionIndex) == pointer) {
                    pointer = MotionEvent.INVALID_POINTER_ID
                    if (talkingSpace || plane.roll.up(v)) finishSpace(v)
                }
            }
            MotionEvent.ACTION_UP -> {
                if (v === heldSpaceKey && pointer != MotionEvent.INVALID_POINTER_ID) {
                    pointer = MotionEvent.INVALID_POINTER_ID
                    if (talkingSpace || plane.roll.up(v)) finishSpace(v)
                }
            }
            MotionEvent.ACTION_CANCEL -> {
                if (v !== heldSpaceKey) return true
                plane.roll.up(v)
                val dictating = talkingSpace
                reset()
                if (dictating) {
                    // As the Hex key's: the keyboard going away under the finger finishes, a cancel with it up discards.
                    if (DictationField.cancelledHoldFinishes(plane.ime.isInputViewShown && plane.isShown)) plane.ime.finishSpeech() else plane.ime.cancelSpeech()
                }
            }
        }
        return true
    }

    fun reset() {
        plane.removeCallbacks(holdSpace)
        heldSpaceKey?.isPressed = false
        heldSpaceKey = null
        pointer = MotionEvent.INVALID_POINTER_ID
        cursorSlide = null
        closeRuler()
        point = null
        talkingSpace = false
    }
}

/** Delete on both the letter and emoji keyboards uses the same repeat and slide state. */
internal class DeletePress(private val plane: KeyPlaneView) {
    private var deleting = false
    private var repeated = false
    private val deleteGesture = DeleteGesture(KeyboardMetrics.DELETE_START * plane.metrics.density, KeyboardMetrics.DELETE_STEP * plane.metrics.density,
        KeyboardMetrics.DELETE_CANCEL * plane.metrics.density, plane.slop.toFloat())
    private var deleteSlide: DeleteSlide? = null
    private var heldTrack: DeleteTrack? = null
    private var heldWipe: WholeFieldSwipe? = null
    private var drag = DeleteDrag()
    private var preparedWipe = false
    /** The gesture has one visible ruler. Keep the underlying selection lease while the finger crosses axes,
     * so its late cursor reports cannot accidentally end or re-arm the other ruler. */
    val track get() = heldTrack?.takeIf { !drag.engaged || drag.axis == DeleteDrag.Axis.Side }
    val wipe get() = heldWipe?.takeIf { drag.axis == DeleteDrag.Axis.Up }
    /** The decorative companion yields to any real selection/delete ruler, even a legacy one. */
    val hasGesture get() = deleting && (drag.engaged || heldTrack != null || heldWipe != null || deleteSlide != null)
    private var held: KeyCap? = null
    private var trackDirection = -1
    private var startX = 0f
    private var startY = 0f
    // Labs › Keyboard › Delete words when held: the gap before the next word, or 0 while the held key repeats letters
    // (the lab off, or a field whose words can't be read, from the first repeat to the lift).
    private var wordGap = 0L
    private val repeatDelete = object : Runnable {
        override fun run() {
            if (!deleting) return
            val first = !repeated
            if (first && openTrack()) return
            repeated = true
            held?.let { plane.companionDeleteRepeat(it) }
            if (first || wordGap > 0) {
                val removed = plane.ime.engine.deleteWord()
                if (removed >= 0) {
                    if (removed > 0) tap(plane.context, plane.ime.feedback.haptics, Tap.Word)
                    val gap = if (first) plane.ime.feedback.deleteWordsDelay.toLong() else wordGap
                    wordGap = HeldDeleteWords.next(gap, plane.ime.feedback.deleteWordsSpeedup)
                    plane.postDelayed(this, gap); return
                }
                wordGap = 0L
            }
            plane.ime.engine.delete(); plane.postDelayed(this, KeyboardMetrics.DELETE_REPEAT_EVERY)
        }
    }

    /** False where it is off or the text can't be read, as in a password: then Delete repeats as ever. */
    private fun openTrack(): Boolean {
        if (heldTrack != null) return true
        val key = held?.takeIf { plane.ime.feedback.slideDelete } ?: return false
        val slide = plane.ime.engine.deleteTrack() ?: return false
        heldTrack = DeleteTrack(plane, key, slide, startX)
        tap(plane.context, plane.ime.feedback.haptics, Tap.Press, plane.ime.feedback.vibrationPercent, plane)
        plane.invalidate()
        return true
    }
    private fun closeTrack(keep: Boolean) {
        val open = heldTrack ?: return
        heldTrack = null
        if (keep) open.lift() else open.restore()
        plane.invalidate()
    }
    private fun restoreSide() {
        val trackRestored = heldTrack?.restore() != false
        val slideRestored = deleteSlide?.let { it.words == 0 || it.select(0) } != false
        if (!trackRestored || !slideRestored) heldWipe?.unavailable()
    }
    /** A report not asked for by either live ruler cancels the gesture without touching the new selection. */
    fun selectionMoved(start: Int, end: Int) {
        val ours = heldTrack?.owns(start, end) ?: deleteSlide?.owns(start, end) ?: heldWipe?.owns(start, end) ?: true
        if (ours) return
        heldTrack = null; deleteSlide = null; heldWipe = null; deleting = false
        plane.companionDeleteReleased()
        plane.removeCallbacks(repeatDelete); plane.invalidate()
    }

    /** Follow each axis continuously, including on the final position after a recognized gesture. */
    private fun move(key: KeyCap, x: Float, y: Float, ending: Boolean = false) {
        if (!deleting || repeated) return
        val feedback = plane.ime.feedback
        val dx = x - startX; val rise = startY - y
        if (feedback.slideDelete || feedback.swipeClear) {
            val before = drag.axis
            val density = plane.metrics.density
            val minSide = maxOf(plane.slop.toFloat(), (if (feedback.slideDelete) feedback.slideDeleteStep.toFloat() else KeyboardMetrics.DELETE_START) * density)
            val minUp = maxOf(plane.slop.toFloat(), 14 * density)
            // No unseen gesture commits at lift. A deliberate final displacement with no earlier report is not a tap.
            if (ending && !drag.engaged) {
                if (dx * trackDirection >= minSide && dx * trackDirection > kotlin.math.abs(rise) * 1.12f ||
                    feedback.swipeClear && rise >= minUp && rise > kotlin.math.abs(dx) * 1.12f) deleting = false
                return
            }
            val next = drag.move(dx, rise, trackDirection, minSide, minUp, side = true, up = feedback.swipeClear)
            if (drag.engaged) {
                plane.removeCallbacks(repeatDelete)
                // Before marking any text, capture the optional whole-field release at the original anchor. Do not
                // inspect the entire draft for a normal Delete tap or if its upward feature is off.
                if (!preparedWipe && feedback.swipeClear) {
                    preparedWipe = true
                    heldWipe = WholeFieldSwipe(plane, key, plane.ime.engine.previewFieldWipe(), startY)
                }
                if (before == DeleteDrag.Axis.Side && next != before) restoreSide()
                if (before == DeleteDrag.Axis.Up && next != before) heldWipe?.move(0f)
                when (next) {
                    DeleteDrag.Axis.Side -> {
                        if (feedback.slideDelete) {
                            if (openTrack() && heldTrack?.move(x) == true) plane.slideTick()
                        } else {
                            if (deleteSlide == null) deleteSlide = plane.ime.engine.deleteSlide()
                            val words = deleteGesture.move(startX - dx * trackDirection)
                            if (deleteSlide?.select(words) == true) plane.slideTick()
                        }
                    }
                    DeleteDrag.Axis.Up -> heldWipe?.move(rise)
                    DeleteDrag.Axis.Neutral -> Unit
                }
                plane.invalidate()
                return
            }
            if (heldTrack != null) return
        }
        // The original, invisible legacy slide is kept only when the ruler is disabled. Neither route
        // starts repeated deletes after a deliberate drift.
        val words = deleteGesture.move(x)
        if (words > 0 && !feedback.slideDelete && !feedback.swipeClear && deleteSlide == null) {
            plane.removeCallbacks(repeatDelete); deleteSlide = plane.ime.engine.deleteSlide()
        }
        if (!deleteGesture.still || kotlin.math.abs(rise) >= plane.slop) plane.removeCallbacks(repeatDelete)
        if (deleteSlide?.select(words) == true) plane.slideTick()
    }

    /** Delete: a lifted press deletes once; held still it repeats, slid left/up it previews the corresponding deletion. */
    fun newDeleteKey(): KeyCap = plane.caps.icon(R.drawable.ic_delete, plane.context.getString(R.string.keyboard_delete), plane.modifier, plane.ime.engine::delete, size = 28).also { k ->
        k.sound = AudioManager.FX_KEYPRESS_DELETE
        var deletePointer = MotionEvent.INVALID_POINTER_ID
        fun lift(typing: Boolean) {
            plane.removeCallbacks(repeatDelete); val pressed = k.isPressed; k.isPressed = false
            val slide = deleteSlide
            when {
                deleting && drag.engaged && drag.axis == DeleteDrag.Axis.Up -> {
                    restoreSide(); if (typing && plane.ime.feedback.swipeClear) heldWipe?.lift(); closeTrack(keep = false)
                }
                heldTrack != null -> closeTrack(keep = typing && deleting && plane.ime.feedback.slideDelete && drag.axis == DeleteDrag.Axis.Side)
                slide != null -> if (typing && deleting && (!drag.engaged || drag.axis == DeleteDrag.Axis.Side)) plane.ime.engine.deleteMarked(slide) else slide.select(0)
                typing && deleting && !repeated && !drag.engaged && deleteGesture.tap -> k.performClick()
            }
            if (typing && pressed && slide == null) k.typedOnLift()
            deleting = false; deleteSlide = null; heldWipe = null
            plane.companionDeleteReleased();plane.invalidate()
        }
        k.setOnTouchListener { v, e ->
            when (e.actionMasked) {
                MotionEvent.ACTION_DOWN, MotionEvent.ACTION_POINTER_DOWN -> {
                    // A second finger can type a tapped Delete, but never commit either ruler.
                    if (e.actionMasked == MotionEvent.ACTION_POINTER_DOWN && plane.roll.up(v)) {
                        val marking = heldTrack != null || drag.engaged || deleteSlide != null
                        lift(typing = !marking)
                        if (marking) { deletePointer = MotionEvent.INVALID_POINTER_ID; return@setOnTouchListener true }
                    }
                    val idx = e.actionIndex
                    deletePointer = e.getPointerId(idx)
                    plane.roll.down(v) { lift(typing = heldTrack == null && !drag.engaged && deleteSlide == null) }
                    held = k; startX = e.getX(idx); startY = e.getY(idx)
                    trackDirection = DeleteTrack.direction(plane,k)
                    repeated = false; deleting = true; v.isPressed = true; deleteSlide = null
                    heldTrack = null; heldWipe = null; drag = DeleteDrag(); preparedWipe = false
                    deleteGesture.down(startX)
                    plane.companionDeleteDown(k)
                    plane.postDelayed(repeatDelete, KeyboardMetrics.DELETE_REPEAT_DELAY)
                }
                MotionEvent.ACTION_MOVE -> {
                    val idx = e.findPointerIndex(deletePointer)
                    if (idx >= 0) move(k, e.getX(idx), e.getY(idx))
                }
                MotionEvent.ACTION_POINTER_UP -> {
                    if (e.getPointerId(e.actionIndex) == deletePointer) {
                        if (drag.engaged || plane.ime.feedback.slideDelete || plane.ime.feedback.swipeClear) move(k, e.getX(e.actionIndex), e.getY(e.actionIndex), ending = true)
                        deletePointer = MotionEvent.INVALID_POINTER_ID
                        if (plane.roll.up(v)) lift(typing = true)
                    }
                }
                MotionEvent.ACTION_UP -> {
                    if (deletePointer != MotionEvent.INVALID_POINTER_ID) {
                        if (drag.engaged || plane.ime.feedback.slideDelete || plane.ime.feedback.swipeClear) move(k, e.x, e.y, ending = true)
                        deletePointer = MotionEvent.INVALID_POINTER_ID
                        if (plane.roll.up(v)) lift(typing = true)
                    }
                }
                MotionEvent.ACTION_CANCEL -> {
                    deletePointer = MotionEvent.INVALID_POINTER_ID
                    plane.roll.up(v); reset(); v.isPressed = false
                }
            }
            true
        }
    }

    fun reset() {
        plane.removeCallbacks(repeatDelete)
        closeTrack(keep = false); heldWipe = null; plane.invalidate()
        deleteSlide?.select(0); deleteSlide = null; deleting = false
        plane.companionDeleteReleased()
    }
}
