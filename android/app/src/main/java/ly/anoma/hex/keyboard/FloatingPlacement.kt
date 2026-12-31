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
    val SIZE = 100..140
    val WIDTH = 80..140
    val OPACITY = 65..100
    const val DEFAULT_SIZE = 100
    const val DEFAULT_WIDTH = 100
    const val DEFAULT_OPACITY = 100
    fun scale(dp: Int, size: Int) = (dp * size.coerceIn(SIZE) / 100f).roundToInt()
    fun width(width: Int, side: Int) = (240 * width.coerceIn(WIDTH) / 100f).roundToInt().coerceAtLeast(2 * side + 48)
}

/** A handle drag previews an anchor only. It persists on a single deliberate lift, never on cancellation or another pointer. */
internal class FloatingDrag {
    sealed interface Release { data class Save(val anchor: FloatingAnchor): Release; data object Reset : Release; data object None : Release }
    private var start: PillPlacement.Box? = null
    private var rawX = 0f; private var rawY = 0f
    private var dragging = false; private var ignored = false
    var draft: FloatingAnchor? = null
        private set
    fun down(box: PillPlacement.Box?, x: Float, y: Float) {
        cancel()
        if (box == null || !x.isFinite() || !y.isFinite()) return
        start = box; rawX = x; rawY = y
    }
    /** Returns true only on the first frame that crosses touch slop, for a single haptic. */
    fun move(area: PillPlacement.Area?, x: Float, y: Float, slop: Int, previous: FloatingAnchor): Boolean {
        val first = start ?: return false
        if (ignored || area == null || !x.isFinite() || !y.isFinite()) return false
        val dx = x - rawX; val dy = y - rawY
        val began = !dragging && (kotlin.math.abs(dx) > slop || kotlin.math.abs(dy) > slop)
        if (began) dragging = true
        if (dragging) draft = FloatingAnchor.from(area, first, first.x + dx, first.y + dy, previous)
        return began
    }
    fun interrupt() { cancel(); ignored = true }
    fun up(): Release {
        val result = if (ignored) Release.None else draft?.takeIf { dragging }?.let { Release.Save(it) }
            ?: if (start != null && !dragging) Release.Reset else Release.None
        cancel(); return result
    }
    fun cancel() { start = null; draft = null; dragging = false; ignored = false }
}
