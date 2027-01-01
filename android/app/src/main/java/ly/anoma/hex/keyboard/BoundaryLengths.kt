package ly.anoma.hex.keyboard

/** Positive, ascending UTF-16 distances in one editor window. Keep primitives while gathering
 * boundaries; a mixed-language or emoji-heavy gesture need not box every offset. */
internal class BoundaryLengths(private val limit: Int) {
    private var values = IntArray(minOf(limit, 16))
    var size = 0
        private set
    fun add(value: Int) {
        if (size == values.size) values = values.copyOf(values.size + minOf(limit - values.size, maxOf(values.size, 1)))
        values[size++] = value
    }
    fun lastOrZero() = if (size == 0) 0 else values[size - 1]
    fun removeLastIf(value: Int) {
        if (size > 0 && values[size - 1] == value) size--
    }
    fun toArray() = if (size == values.size) values else values.copyOf(size)
}
