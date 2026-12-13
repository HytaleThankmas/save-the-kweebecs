package gg.ginco.savethekweebecs

import java.util.UUID
import org.junit.jupiter.api.Assertions.*
import org.junit.jupiter.api.Test

class RoundRegressionTest {
    private val state = RoundState { 0L }
    private val original = UUID.randomUUID()
    private val attackers = WorldContract.TEAM_KWEEBEC
    private val defenders = WorldContract.TEAM_GOBLIN

    private fun initialize() = state.initialize(listOf("a", "b"), {
        if (it == "a") original else UUID.randomUUID()
    }, {})

    @Test fun countdownWaitsForEveryPrisoner() {
        val waiting = Phase.waiting()
        assertTrue(waiting.holdsPlayersAtSpawn)
        assertNull(waiting.advance(state))
        state.initialize(listOf("a", "b"), {
            assertNull(waiting.advance(state))
            UUID.randomUUID()
        }, {})
        val countdown = requireNotNull(waiting.advance(state))
        assertEquals(Phase.Kind.PREPARING, countdown.kind)
        assertTrue(countdown.holdsPlayersAtSpawn)
        assertFalse(Phase.playing().holdsPlayersAtSpawn)
        assertFalse(Phase.ending(EndReason.FORCED, 1).holdsPlayersAtSpawn)
        assertNull(Phase.ending(EndReason.FORCED, 1).advance(state))
    }

    @Test fun eachCountdownNumberGetsAFullSecondEvenAfterALateUpdate() {
        initialize()
        var phase = requireNotNull(Phase.waiting().advance(state))
        for (number in 10 downTo 1) {
            assertEquals(Phase.Kind.PREPARING, phase.kind)
            assertEquals(number, phase.secondsLeft)
            assertEquals(20L, phase.clockDelayTicks)
            assertTrue(phase.holdsPlayersAtSpawn)
            phase = requireNotNull(phase.advance(state))
        }
        assertEquals(Phase.Kind.PLAYING, phase.kind)
        assertFalse(phase.holdsPlayersAtSpawn)
        assertNull(phase.advance(state))
    }

    @Test fun gameClockChangesAtSecondBoundariesWithoutAccumulatingRefreshDelays() {
        var now = 0L
        val game = RoundState { now }
        game.initialize(listOf("a"), { original }, {})
        assertTrue(game.start(WorldContract.ROUND_SECONDS))
        for (elapsed in 1..WorldContract.ROUND_SECONDS) {
            now = elapsed * 1_000_000_000L - 1
            assertEquals(WorldContract.ROUND_SECONDS - elapsed + 1, game.secondsLeft())
            now += 1 + (elapsed % 50) * 1_000_000L
            assertEquals(WorldContract.ROUND_SECONDS - elapsed, game.secondsLeft())
        }
        assertEquals(RoundState.Result.TRORKS, game.expire())
    }

    @Test fun loadIncludesFloorAndFeetAcrossSectionBoundaries() {
        val canyon = Regions.RegionInfo("cage-2", "CAGE", 116.5, 95.125, 104.5, 120.5, 99.125, 108.5)
        assertEquals(listOf(95, 94), canyon.floorCells().toList())
        assertEquals(94..96, canyon.cageLoadCells())
        val goblins = canyon.copy(minY = 64.0)
        assertEquals(63..65, goblins.cageLoadCells())
    }

    @Test fun teamLeavingDuringLoadingIsRememberedAtCountdown() {
        state.teamJoined(attackers)
        state.teamJoined(defenders)
        state.forfeitIfEmpty(setOf(defenders))
        assertNull(state.result)
        initialize()
        state.forfeitIfEmpty(setOf(defenders))
        assertEquals(RoundState.Result.TRORKS, state.result)
        assertTrue(state.forfeited)
    }

    @Test fun failedInitializationRollsBackAndNeverStarts() {
        var rolledBack = false
        assertThrows(IllegalStateException::class.java) {
            state.initialize(listOf("a", "b"), {
                if (it == "b") error("Missing floor")
                original
            }, { rolledBack = true })
        }
        assertTrue(rolledBack)
        assertNull(state.siteOf(original))
        assertNull(Phase.waiting().advance(state))
        assertFalse(state.start(30))
    }

    @Test fun inactiveSectionDefersRecoveryWithoutLosingTheLastRescue() {
        state.initialize(listOf("a"), { original }, {})
        state.start(30)
        assertTrue(state.breakCage("a"))
        state.replacePrisoner("a") { null }
        assertEquals("a", state.siteOf(original))
        assertEquals(RoundState.Site.BROKEN, state.snapshot()["a"])
        val replacement = UUID.randomUUID()
        state.replacePrisoner("a") { replacement }
        assertTrue(state.rescue(replacement))
        assertEquals(RoundState.Result.KWEEBECS, state.result)
        state.replacePrisoner("a") { error("spawned after victory") }
    }

    @Test fun timeoutBeatsRecoveryAndForfeit() {
        var clock = 0L
        val timed = RoundState { clock }
        timed.initialize(listOf("a"), { original }, {})
        timed.teamJoined(defenders)
        timed.start(1)
        clock = 1_000_000_000L
        timed.replacePrisoner("a") { error("spawned after timeout") }
        timed.forfeitIfEmpty(setOf(attackers))
        assertEquals(RoundState.Result.TRORKS, timed.result)
        assertFalse(timed.forfeited)
    }

    @Test fun countdownForfeitPreventsStart() {
        initialize()
        state.teamJoined(attackers)
        state.teamJoined(defenders)
        state.forfeitIfEmpty(setOf(attackers))
        assertEquals(RoundState.Result.KWEEBECS, state.result)
        assertTrue(state.forfeited)
        assertFalse(state.start(30))
    }

    @Test fun departureBeforeFirstLiveTickStillCounts() {
        initialize()
        state.forfeitIfEmpty(setOf(attackers, defenders))
        assertTrue(state.start(30))
        state.forfeitIfEmpty(setOf(defenders))
        assertEquals(RoundState.Result.TRORKS, state.result)
    }

    @Test fun soloStartAndAllLeft() {
        initialize()
        state.forfeitIfEmpty(setOf(attackers))
        assertNull(state.result)
        state.forfeitIfEmpty(emptySet())
        assertEquals(RoundState.Result.ABANDONED, state.result)
    }

    @Test fun nearbyDecorativeBarsAreOutsideTheCage() {
        val box = Regions.RegionInfo("a", "CAGE", -3.5, 10.0, 2.0, -0.5, 13.0, 5.0)
        assertTrue(box.containsBlockCenter(-4, 10, 2))
        assertTrue(box.containsBlockCenter(-1, 12, 4))
        assertFalse(box.containsBlockCenter(0, 11, 3))
        assertFalse(box.containsBlockCenter(-2, 13, 3))
        assertFalse(box.containsBlockCenter(-2, 11, 5))
    }

    @Test fun replacingPrisonerKeepsCageLockedUntilBroken() {
        initialize()
        val replacement = UUID.randomUUID()
        state.replacePrisoner("a") { replacement }
        assertNull(state.siteOf(original))
        assertEquals("a", state.siteOf(replacement))
        assertTrue(state.start(30))
        assertFalse(state.rescue(replacement))
        assertEquals(2, state.remaining())
    }

    @Test fun replacementPreservesOpenCageAndCannotRepeatRescue() {
        initialize()
        state.start(30)
        assertTrue(state.breakCage("a"))
        val replacement = UUID.randomUUID()
        state.replacePrisoner("a") { replacement }
        assertFalse(state.rescue(original))
        assertTrue(state.rescue(replacement))
        state.replacePrisoner("a") { error("resurrected saved prisoner") }
        assertFalse(state.rescue(replacement))
        assertEquals(1, state.remaining())
        state.close()
        state.replacePrisoner("b") { error("spawned after close") }
    }
}
