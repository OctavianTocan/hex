package ly.anoma.hex.own

import kotlin.math.roundToInt

/** Geometry of the painted capsule, not its often taller touch target. Units
 * belong to its caller (pixels, dp, or scaled preview pixels). Only a real
 * capsule has an end centre at height / 2. A rounded rectangle or an isolated
 * glyph on an icon-only button keeps its own shape and alignment.
 *
 * Reference: olioDwan's concentric pill explanation, 2027-01-02. The 21%
 * optical text cushion is a design convention, not a platform requirement. */
internal object ConcentricPill {
    const val TEXT_CUSHION = .21f
    fun radius(height: Float) = height.coerceAtLeast(0f) / 2f
    fun markInset(height: Float, mark: Float) = nestedRadius(radius(height), radius(mark))
    fun textInset(height: Float, normal: Float) = normal.coerceAtLeast(0f) + radius(height) * TEXT_CUSHION
    fun nestedRadius(parent: Float, inset: Float) = (parent - inset.coerceAtLeast(0f)).coerceAtLeast(0f)

    fun markPx(height: Int, mark: Int) = markInset(height.toFloat(), mark.toFloat()).roundToInt()
    fun textPx(height: Int, normal: Int) = textInset(height.toFloat(), normal.toFloat()).roundToInt()

    /** Logical leading/trailing spacing; call with the direction-aware layout
     * API. A tight fixed-width cell sacrifices optional optical *text* cushion
     * first; if a narrow or enlarged-text cell cannot fit the mark, its
     * ideal inset and the caller's minimum text room, also let the mark
     * approach the edge. Never squeeze the label just to satisfy an
     * impossible horizontal capsule or allow padding to exceed the cell. */
    data class Insets(val leading: Int, val trailing: Int)
    fun labeled(height: Int, mark: Int, normal: Int, room: Int = Int.MAX_VALUE, textRoom: Int = 0,
                trailingMark: Boolean = false): Insets {
        val available = (room.toLong() - mark - textRoom).coerceAtLeast(0L)
        val icon = minOf(markPx(height, mark).toLong(), available).toInt()
        val spare = (available - icon).coerceAtLeast(0L)
        val text = minOf(textPx(height, normal).toLong(), spare).toInt()
        return if (trailingMark) Insets(text, icon) else Insets(icon, text)
    }
}
