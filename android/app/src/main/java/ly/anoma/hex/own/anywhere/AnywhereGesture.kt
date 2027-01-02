package ly.anoma.hex.own

import ly.anoma.hex.keyboard.FloatingAnchor
import ly.anoma.hex.keyboard.PillPlacement
import kotlin.math.hypot

/** One pointer owns either a tap, an immediate intentional move, or a stationary hold-to-mark.
 * Selection is never committed by this classifier, nor by a timer/hover. */
internal class AnywhereGesture {
    enum class Mode { Idle, Pressed, Moving, Marking }
    sealed interface Release {
        data object Tap : Release
        data class Move(val anchor: FloatingAnchor) : Release
        data class Mark(val x: Float, val y: Float) : Release
        data object Cancel : Release
    }
    var mode = Mode.Idle
        private set
    var draft: FloatingAnchor? = null
        private set
    private var body: PillPlacement.Box? = null
    private var x0 = 0f
    private var y0 = 0f
    private var downAt = 0L
    private var pointer = -1
    private var mayMark=true
    fun down(box: PillPlacement.Box?, x: Float, y: Float, at: Long, id: Int, markOnHold:Boolean=true) {
        cancel()
        if (box == null || !x.isFinite() || !y.isFinite() || id < 0) return
        body = box; x0 = x; y0 = y; downAt = at; pointer = id; mayMark=markOnHold; mode = Mode.Pressed
    }
    fun owns(id: Int) = mode != Mode.Idle && pointer == id
    fun hold(at: Long, wait: Long): Boolean {
        if (mode != Mode.Pressed || at < downAt || at - downAt < wait) return false
        mode = if(mayMark)Mode.Marking else Mode.Moving; return true
    }
    /** Early motion exclusively moves. In Move-first a stationary collapsed
     * hold also arms movement, never capture. Marking is possible only from
     * an already open menu or explicit quick-select preference. */
    fun move(area: PillPlacement.Area?, x: Float, y: Float, at: Long, id: Int, wait: Long, slop: Int, prior: FloatingAnchor): Mode {
        val first = body
        if (!owns(id) || first == null || area == null || at < downAt || !x.isFinite() || !y.isFinite()) { cancel(); return mode }
        val dx = x - x0; val dy = y - y0
        if (mode == Mode.Pressed) {
            if (at - downAt >= wait) hold(at, wait)
            else if (hypot(dx, dy) > slop.coerceAtLeast(1)) mode = Mode.Moving
        }
        if (mode == Mode.Moving) draft = FloatingAnchor.from(area, first, first.x + dx, first.y + dy, prior)
        return mode
    }
    fun up(x: Float, y: Float, id: Int): Release {
        val result = if (!owns(id) || !x.isFinite() || !y.isFinite()) Release.Cancel else when (mode) {
            Mode.Pressed -> Release.Tap
            Mode.Moving -> draft?.let { Release.Move(it) } ?: Release.Cancel
            Mode.Marking -> Release.Mark(x, y)
            Mode.Idle -> Release.Cancel
        }
        cancel(); return result
    }
    fun cancel() { mode = Mode.Idle; draft = null; body = null; pointer = -1 }
}

/** Selection uses the same visible final targets as tapping; center, gaps and outside cancel.
 * A small hover-only grace suppresses visual flicker but cannot select on release outside a real target. */
internal object AnywhereSelection {
    fun eligible(body: PillPlacement.Box, targets: List<PillPlacement.Box>, x: Float, y: Float): Int? {
        if (!x.isFinite() || !y.isFinite() || contains(body, x, y)) return null
        return targets.indexOfFirst { contains(it, x, y) }.takeIf { it >= 0 }
    }
    fun hover(body: PillPlacement.Box, targets: List<PillPlacement.Box>, x: Float, y: Float, previous: Int?, grace: Int): Int? {
        val exact = eligible(body, targets, x, y)
        if (exact != null || !x.isFinite() || !y.isFinite() || contains(body, x, y)) return exact
        val held = previous?.let { targets.getOrNull(it) } ?: return null
        val g = grace.coerceAtLeast(0)
        return previous.takeIf { x >= held.x-g && x < held.x+held.w+g && y >= held.y-g && y < held.y+held.h+g }
    }
    private fun contains(box: PillPlacement.Box, x: Float, y: Float) =
        x >= box.x && x < box.x+box.w && y >= box.y && y < box.y+box.h
}
