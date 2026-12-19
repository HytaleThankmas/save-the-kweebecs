package gg.ginco.savethekweebecs

/** Paydays count all coins earned, including coins already spent. */
object Balance {
    const val PAYDAY_INTERVAL_SECONDS = 30
    const val BASE_PAY = 1
    const val ALLOWED_GAP = 5
    const val MAX_BONUS = 10

    data class TeamEarnings(val coins: Long, val players: Int)

    fun payday(own: TeamEarnings, opposing: TeamEarnings): Int {
        if (own.players == 0 || opposing.players == 0) return BASE_PAY
        // Use whole numbers so rounding can't trigger a bonus at exactly five coins.
        val difference = opposing.coins * own.players - own.coins * opposing.players
        val gap = Math.ceilDiv(difference, own.players.toLong() * opposing.players)
        return BASE_PAY + (gap - ALLOWED_GAP).coerceIn(0L, MAX_BONUS.toLong()).toInt()
    }
}
