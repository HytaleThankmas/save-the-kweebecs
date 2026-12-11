package gg.ginco.savethekweebecs

/** Primary runes occupy the first slot of each Hytale ability line, never its support slots. */
object RuneSlots {
    sealed interface Choice {
        data class Empty(val slot: Short) : Choice
        data object Equipped : Choice
        data object Full : Choice
    }
    fun choose(itemId: String, capacity: Int, lineWidth: Int, itemAt: (Short) -> String?): Choice {
        require(lineWidth > 0)
        val slots = (0 until capacity step lineWidth).map { it.toShort() }
        if (slots.any { itemAt(it) == itemId }) return Choice.Equipped
        return slots.firstOrNull { itemAt(it) == null }?.let { Choice.Empty(it) } ?: Choice.Full
    }
}
