package gg.ginco.savethekweebecs

/** A round's lifecycle step. Timed phases count down against the monotonic clock. */
class Phase private constructor(
    val kind: Kind,
    val reason: EndReason,
    private val deadline: Long?,
) {
    enum class Kind { WAITING, PREPARING, PLAYING, ENDING }

    /** Seconds until a timed phase runs out, 0 for untimed ones. */
    val seconds: Float
        get() = deadline?.let { ((it - System.nanoTime()) / 1_000_000_000.0).coerceAtLeast(0.0).toFloat() } ?: 0f

    val expired: Boolean get() = deadline != null && System.nanoTime() >= deadline
    val holdsPlayersAtSpawn: Boolean get() = kind == Kind.WAITING || kind == Kind.PREPARING

    fun advance(state: RoundState): Phase? = when (kind) {
        Kind.WAITING -> if (state.isReady()) preparing(WorldContract.PREPARE_SECONDS) else null
        Kind.PREPARING -> if (expired) playing() else null
        else -> null
    }

    companion object {
        fun waiting(): Phase = Phase(Kind.WAITING, EndReason.FORCED, null)
        fun preparing(seconds: Int): Phase = Phase(Kind.PREPARING, EndReason.FORCED, deadline(seconds))
        fun playing(): Phase = Phase(Kind.PLAYING, EndReason.FORCED, null)
        fun ending(reason: EndReason, seconds: Int): Phase = Phase(Kind.ENDING, reason, deadline(seconds))

        private fun deadline(seconds: Int): Long = System.nanoTime() + seconds * 1_000_000_000L
    }
}

enum class EndReason { TIMEOUT, WIN_CONDITION, ALL_LEFT, FORCED }
