package ly.anoma.hex.keyboard

import kotlin.math.roundToInt

/** Position is a fraction of available travel, not an absolute display coordinate. It survives rotation or size changes. */
internal data class FloatingAnchor(val x: Int = 1000, val y: Int = 1000) {
    fun fit(area: PillPlacement.Area, width: Int, height: Int, minimumWidth: Int): PillPlacement.Box? {
        if (area.w <= 0 || area.h < height || height <= 0 || area.w < minimumWidth || minimumWidth <= 0) return null
        val w = width.coerceIn(minimumWidth, area.w)
        return PillPlacement.Box(area.x + travel(area.w - w, x), area.y + travel(area.h - height, y), w, height)
    }
    companion object {
        val DEFAULT = FloatingAnchor()
        private fun travel(distance: Int, anchor: Int) = (distance.toLong() * anchor.coerceIn(0, 1000) / 1000).toInt()
        fun from(area: PillPlacement.Area, box: PillPlacement.Box, x: Float, y: Float, previous: FloatingAnchor): FloatingAnchor {
            fun at(value: Float, start: Int, distance: Int, old: Int): Int =
                if (distance <= 0 || !value.isFinite()) old.coerceIn(0, 1000)
                else ((value - start) / distance * 1000).roundToInt().coerceIn(0, 1000)
            return FloatingAnchor(at(x, area.x, area.w - box.w, previous.x), at(y, area.y, area.h - box.h, previous.y))
        }
    }
}

/** Older saved positions and Reset stay above the composer. The first deliberate body move begins using the whole safe screen,
 * so a person's existing preferred or factory position never jumps onto the keys merely because the app was updated. */
internal data class FloatingPosition(val anchor: FloatingAnchor = FloatingAnchor.DEFAULT, val fullScreen: Boolean = false) {
    companion object { val DEFAULT = FloatingPosition() }
}
internal data class FloatingInsets(val left: Int, val top: Int, val right: Int, val bottom: Int)
internal data class FloatingViewport(val screen: PillPlacement.Area, val composer: PillPlacement.Area) {
    fun fit(position: FloatingPosition, wanted: Int, height: Int, minimum: Int): PillPlacement.Box? =
        if (position.fullScreen) position.anchor.fit(screen, wanted, height, minimum)
        else position.anchor.fit(composer, wanted, height, minimum) ?: position.anchor.fit(screen, wanted, height, minimum)

    companion object {
        fun of(display: PillPlacement.Area, insets: FloatingInsets, host: PillPlacement.Area, side: Int, topPad: Int,
               minTop: Int, composerGap: Int): FloatingViewport {
            val left = display.x + insets.left.coerceAtLeast(0) + side
            val right = display.x + display.w - insets.right.coerceAtLeast(0) - side
            val top = display.y + maxOf(insets.top, minTop) + topPad
            val bottom = display.y + display.h - insets.bottom.coerceAtLeast(0) - side
            val screen = PillPlacement.Area(left, top, right - left, bottom - top)
            val composerLeft = maxOf(left, host.x + side)
            val composerRight = minOf(right, host.x + host.w - side)
            val composerBottom = minOf(bottom, host.y - composerGap)
            return FloatingViewport(screen, PillPlacement.Area(composerLeft, top, composerRight - composerLeft, composerBottom - top))
        }
    }
}

/** Actual controls stay at least 48dp. A size change is explicit, never a side-effect of a drag or collapsed-bar pinch. */
internal object FloatingLook {
    val SIZE = 100..200
    val WIDTH = 80..140
    val OPACITY = 65..100
    val RAIL_HEIGHT = 32..44
    val TEXT_SIZE = 85..120
    const val DEFAULT_RAIL_HEIGHT = 36
    const val DEFAULT_SIZE = 155
    const val DEFAULT_WIDTH = 100
    const val DEFAULT_OPACITY = 100
    fun scale(dp: Int, size: Int) = (dp * size.coerceIn(SIZE) / 100f).roundToInt()
    /** A thin painted rail sits inside an independent 48dp touch band. Idle magnification never enlarges it. */
    fun side(size: Int, active: Boolean) = if (active) 48 else scale(48, size)
    fun height(size: Int, active: Boolean) = if (active) 48 else scale(52, size)
    fun wanted(size: Int, width: Int, active: Boolean): Int =
        if (active) (240 * width.coerceIn(WIDTH) / 100f).roundToInt().coerceAtLeast(minimum(size, true)) else side(size, false)
    fun minimum(size: Int, active: Boolean): Int = if (active) 2 * side(size, true) + 48 else side(size, false)
    /** A normal 500ms press may grab at 220ms; respect explicitly lengthened accessibility timeouts. */
    fun holdWait(system: Long) = if (system > 500L) system else system.coerceIn(1L, 220L)
}

/** The single body distinguishes an ordinary short tap from holding and moving. Early motion retires the tap, but
 * keeps the gesture alive until a hold or a purposeful drag arms it. Another pointer, cancellation or owner loss
 * never clicks; only a deliberate lift after moving saves. Long system accessibility timeouts still govern arming. */
internal class FloatingDrag {
    sealed interface Release { data class Save(val anchor: FloatingAnchor): Release; data object Tap : Release; data object None : Release }
    private var start: PillPlacement.Box? = null
    private var rawX = 0f; private var rawY = 0f; private var downAt = 0L
    private var held = false; private var dragging = false; private var tap = false
    var draft: FloatingAnchor? = null
        private set
    val pressing get() = start != null && !held
    val tapEligible get() = pressing && tap
    fun down(box: PillPlacement.Box?, x: Float, y: Float, at: Long, canTap: Boolean) {
        cancel()
        if (box == null || !x.isFinite() || !y.isFinite()) return
        start = box; rawX = x; rawY = y; downAt = at; tap = canTap
    }
    /** The hold is acknowledged exactly once, whether the UI timer or a later motion event sees it first. */
    fun hold(at: Long, wait: Long): Boolean {
        if (start == null || held || at < downAt || at - downAt < wait) return false
        held = true; return true
    }
    fun move(area: PillPlacement.Area?, x: Float, y: Float, at: Long, wait: Long, slop: Int, previous: FloatingAnchor): Boolean {
        val first = start ?: return false
        if (area == null || at < downAt || !x.isFinite() || !y.isFinite()) { cancel(); return false }
        val dx = x - rawX; val dy = y - rawY
        val distance = kotlin.math.hypot(dx, dy)
        val safeSlop = slop.coerceAtLeast(1)
        val crossed = distance > safeSlop
        if (crossed) tap = false
        var began = hold(at, wait)
        // A clear drag on a dedicated floating body can begin without waiting for a perfectly still finger.
        // A quick flick that ends before this threshold cannot tap, move or start the microphone.
        if (!held && wait <= 300L && at - downAt >= minOf(90L, wait) && distance >= safeSlop * 2f) {
            held = true; began = true
        }
        if (held && crossed) dragging = true
        if (dragging) draft = FloatingAnchor.from(area, first, first.x + dx, first.y + dy, previous)
        return began
    }
    fun interrupt() = cancel()
    fun up(at: Long, wait: Long): Release {
        if (at < downAt) { cancel(); return Release.None }
        hold(at, wait)
        val result = draft?.takeIf { dragging }?.let { Release.Save(it) }
            ?: if (start != null && !held && tap) Release.Tap else Release.None
        cancel(); return result
    }
    fun cancel() { start = null; draft = null; held = false; dragging = false; tap = false }
}

/** Presentation replaces only its corresponding authoritative phase. A stale idle face cannot hide recording Stop. */
internal enum class FloatingPresentation { Hidden, Idle, Recording;
    fun replaces(idle: Boolean) = this == (if (idle) Idle else Recording)
}
