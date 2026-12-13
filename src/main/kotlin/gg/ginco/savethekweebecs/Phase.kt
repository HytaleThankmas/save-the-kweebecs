package gg.ginco.savethekweebecs

/** Each preparation number lasts a full scheduled second. Ending uses a fixed deadline. */
class Phase private constructor(
    val kind: Kind,
    val reason: EndReason,
    private val deadline: Long? = null,
    private val countdown: Int = 0,
) {
    enum class Kind { WAITING, PREPARING, PLAYING, ENDING }

    val secondsLeft: Int
        get() = deadline?.let { ((it - System.nanoTime()).coerceAtLeast(0) + 999_999_999L).div(1_000_000_000L).toInt() }
            ?: countdown

    val clockDelayTicks: Long get() = if (kind == Kind.PREPARING) 20L else 1L

    val expired: Boolean get() = deadline != null && System.nanoTime() >= deadline
    val holdsPlayersAtSpawn: Boolean get() = kind == Kind.WAITING || kind == Kind.PREPARING

    /** Called after [clockDelayTicks]. A late callback never consumes multiple numbers. */
    fun advance(state: RoundState): Phase? = when (kind) {
        Kind.WAITING -> if (state.isReady()) preparing(WorldContract.PREPARE_SECONDS) else null
        Kind.PREPARING -> if (countdown > 1) preparing(countdown - 1) else playing()
        else -> null
    }

    companion object {
        fun waiting(): Phase = Phase(Kind.WAITING, EndReason.FORCED)
        fun preparing(seconds: Int): Phase = Phase(Kind.PREPARING, EndReason.FORCED, countdown = seconds)
        fun playing(): Phase = Phase(Kind.PLAYING, EndReason.FORCED)
        fun ending(reason: EndReason, seconds: Int): Phase = Phase(Kind.ENDING, reason, deadline(seconds))

        private fun deadline(seconds: Int): Long = System.nanoTime() + seconds * 1_000_000_000L
    }
}

enum class EndReason { TIMEOUT, WIN_CONDITION, ALL_LEFT, FORCED }
