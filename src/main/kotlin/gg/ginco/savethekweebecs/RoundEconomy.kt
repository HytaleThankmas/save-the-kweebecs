package gg.ginco.savethekweebecs

import java.util.UUID

/** Each reward adds coins to the player's wallet and total earnings. */
class RoundEconomy(private val state: RoundState, private val stats: RoundStats) {
    private var nextPayday = Balance.PAYDAY_INTERVAL_SECONDS

    fun kill(killer: UUID) {
        credit(killer, WorldContract.COINS_PER_KILL)
        stats.addForPlayer(killer, WorldContract.STAT_KILLS)
    }

    fun rescue(rescuer: UUID, attackers: List<UUID>) {
        credit(rescuer, WorldContract.COINS_PER_RESCUE)
        stats.addForPlayer(rescuer, WorldContract.STAT_RESCUES)
        for (player in attackers) {
            if (player != rescuer) credit(player, WorldContract.COINS_PER_TEAMMATE_RESCUE)
        }
    }

    fun paydayDue(secondsLeft: Int): Boolean =
        secondsLeft > 0 && WorldContract.ROUND_SECONDS - secondsLeft >= nextPayday

    /** Catch up on missed paydays while the round is still running. */
    fun payThrough(secondsLeft: Int, attackers: List<UUID>, defenders: List<UUID>) {
        while (paydayDue(secondsLeft)) {
            nextPayday += Balance.PAYDAY_INTERVAL_SECONDS
            // Compare both teams before paying either one.
            val attackEarnings = earnings(attackers)
            val defenseEarnings = earnings(defenders)
            val attackPay = Balance.payday(attackEarnings, defenseEarnings)
            val defensePay = Balance.payday(defenseEarnings, attackEarnings)
            for (player in attackers) credit(player, attackPay)
            for (player in defenders) credit(player, defensePay)
        }
    }

    private fun earnings(players: List<UUID>) = Balance.TeamEarnings(
        players.sumOf { stats.playerTotal(it, WorldContract.STAT_COINS).toLong() }, players.size,
    )

    private fun credit(player: UUID, coins: Int) {
        state.earn(player, coins)
        stats.addForPlayer(player, WorldContract.STAT_COINS, coins)
    }
}
