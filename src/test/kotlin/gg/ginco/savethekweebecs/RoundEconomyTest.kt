package gg.ginco.savethekweebecs

import java.util.UUID
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class RoundEconomyTest {
    private val state = RoundState()
    private val stats = RoundStats()
    private val economy = RoundEconomy(state, stats)
    private val rescuer = UUID.randomUUID()
    private val teammate = UUID.randomUUID()
    private val defender = UUID.randomUUID()
    private val attackers = listOf(rescuer, teammate)
    private val defenders = listOf(defender)

    private fun earned(player: UUID) = stats.playerTotal(player, WorldContract.STAT_COINS)

    @Test fun eachTeammateCanSpendTheRescueBonusImmediately() {
        state.initialize(listOf("a", "b"), { UUID.randomUUID() }, {})
        state.start(WorldContract.ROUND_SECONDS)
        val other = UUID.randomUUID()
        economy.rescue(rescuer, listOf(teammate, other))
        for (ally in listOf(teammate, other)) {
            assertTrue(state.purchase(ally, 5) { true })
            assertEquals(0, state.balance(ally))
            assertEquals(5, earned(ally))
            assertEquals(0, stats.playerTotal(ally, WorldContract.STAT_RESCUES))
        }
        assertEquals(20, state.balance(rescuer))
        assertEquals(0, state.balance(defender))
    }

    @Test fun fractionalAveragesKeepTheExactFiveCoinThreshold() {
        val team = Balance.TeamEarnings(35, 6)
        assertEquals(1, Balance.payday(team, Balance.TeamEarnings(65, 6)))
        assertEquals(2, Balance.payday(team, Balance.TeamEarnings(66, 6)))
        assertEquals(1, Balance.payday(team, Balance.TeamEarnings(0, 0)))
    }

    @Test fun finalRescuePaysEveryoneOnTheAttackingTeamOnceAndOnlyCreditsTheRescuer() {
        val prisoner = UUID.randomUUID()
        state.initialize(listOf("a"), { prisoner }, {})
        state.start(WorldContract.ROUND_SECONDS)
        state.breakCage("a")
        assertTrue(state.rescue(prisoner))
        assertEquals(RoundState.Result.KWEEBECS, state.result)
        economy.rescue(rescuer, attackers)
        assertEquals(20, state.balance(rescuer))
        assertEquals(5, state.balance(teammate))
        assertEquals(0, state.balance(defender))
        assertEquals(20, earned(rescuer))
        assertEquals(5, earned(teammate))
        assertEquals(25, stats.total(WorldContract.STAT_COINS))
        assertEquals(1, stats.playerTotal(rescuer, WorldContract.STAT_RESCUES))
        assertEquals(1, stats.total(WorldContract.STAT_RESCUES))
    }

    @Test fun paydayUsesConnectedPlayerAveragesAndPriorEarningsEvenAfterPurchases() {
        state.initialize(listOf("a"), { UUID.randomUUID() }, {})
        state.start(WorldContract.ROUND_SECONDS)
        economy.rescue(rescuer, attackers)
        assertTrue(state.purchase(rescuer, 20) { true })
        economy.payThrough(390, attackers, defenders)
        // A 12.5-coin gap gives the defender 8 bonus coins plus 1 base coin.
        assertEquals(1, state.balance(rescuer))
        assertEquals(21, earned(rescuer))
        assertEquals(6, earned(teammate))
        assertEquals(9, earned(defender))
        economy.payThrough(360, attackers, defenders)
        assertEquals(10, earned(defender))
        assertEquals(22, earned(rescuer))
        assertEquals(7, earned(teammate))
    }

    @Test fun largeDefenderLeadPaysCappedBonusesUntilTheGapIsFive() {
        repeat(3) { economy.kill(defender) }
        assertEquals(3, stats.playerTotal(defender, WorldContract.STAT_KILLS))
        assertEquals(30, earned(defender))
        for ((index, expected) in listOf(11, 22, 28, 29).withIndex()) {
            economy.payThrough(390 - 30 * index, attackers, defenders)
            for (player in attackers) assertEquals(expected, earned(player))
            assertEquals(31 + index, earned(defender))
        }
    }

    @Test fun aDisconnectedPlayerNeitherReceivesPayNorChangesTheAverage() {
        economy.kill(teammate)
        economy.payThrough(390, listOf(rescuer), defenders)
        assertEquals(1, earned(rescuer))
        assertEquals(1, earned(defender))
        assertEquals(10, earned(teammate))
        economy.payThrough(360, attackers, defenders)
        assertEquals(11, earned(teammate))
        assertEquals(2, earned(defender))
    }

    @Test fun paydaysFollowTheClockEvenIfSecondsAreSkippedOrRepeated() {
        economy.payThrough(391, attackers, defenders)
        assertEquals(0, earned(rescuer))
        economy.payThrough(389, attackers, defenders)
        economy.payThrough(389, attackers, defenders)
        assertEquals(1, earned(rescuer))
        economy.payThrough(1, attackers, defenders)
        economy.payThrough(0, attackers, defenders)
        for (player in attackers + defenders) assertEquals(13, earned(player))
    }
}
