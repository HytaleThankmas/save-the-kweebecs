package gg.ginco.savethekweebecs

/** Primary runes occupy the first slot of each Hytale ability line, never its support slots. */
object RuneSlots {
    fun primary(capacity: Int, lineWidth: Int): List<Short> {
        require(lineWidth > 0)
        return (0 until capacity step lineWidth).map { it.toShort() }
    }
}
