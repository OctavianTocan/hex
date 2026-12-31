package ly.anoma.hex.keyboard

import kotlin.math.roundToInt

/** A floating microphone belongs to the available space above the current IME, not to an absolute display coordinate.
 * Position is a fraction of available travel, independent of idle/recording width and rotation. */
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

/** Actual controls stay at least 48dp. A size change is explicit, never a side-effect of a drag or collapsed-bar pinch. */
internal object FloatingLook {
    val SIZE = 100..200
    val WIDTH = 80..140
    val OPACITY = 65..100
    const val DEFAULT_SIZE = 155
    const val DEFAULT_WIDTH = 100
    const val DEFAULT_OPACITY = 100
    fun scale(dp: Int, size: Int) = (dp * size.coerceIn(SIZE) / 100f).roundToInt()
    private fun recordingWidth(width: Int, side: Int) = (240 * width.coerceIn(WIDTH) / 100f).roundToInt().coerceAtLeast(2 * side + 48)
    fun wanted(size: Int, width: Int, active: Boolean): Int = scale(48, size).let { if (active) recordingWidth(width, it) else it }
    fun minimum(size: Int, active: Boolean): Int = scale(48, size).let { if (active) 2 * it + 48 else it }
}

/** The single body distinguishes an ordinary short tap from holding and moving. A slide before the hold threshold,
 * another pointer, cancellation or loss of the owner cannot click; only a deliberate lift after moving saves. */
internal class FloatingDrag {
    sealed interface Release { data class Save(val anchor: FloatingAnchor): Release; data object Tap : Release; data object None : Release }
    private var start: PillPlacement.Box? = null
    private var rawX = 0f; private var rawY = 0f; private var downAt = 0L
    private var held = false; private var dragging = false; private var tap = false
    var draft: FloatingAnchor? = null
        private set
    val pressing get() = start != null && !held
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
        val crossed = kotlin.math.abs(dx) > slop || kotlin.math.abs(dy) > slop
        val began = hold(at, wait)
        if (!held && crossed) { cancel(); return false }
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

/** Only a successfully present, eligible popup replaces the idle strip mic. The recording controls never do. */
internal object FloatingMic {
    fun replaces(idle: Boolean, visible: Boolean) = idle && visible
}
