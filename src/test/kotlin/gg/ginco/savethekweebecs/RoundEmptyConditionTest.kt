package gg.ginco.savethekweebecs

import com.hypixel.hytale.builtin.instances.config.InstanceWorldConfig
import com.hypixel.hytale.builtin.instances.removal.IdleTimeoutCondition
import com.hypixel.hytale.builtin.instances.removal.WorldEmptyCondition
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertSame
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class RoundEmptyConditionTest {
    @Test fun soloAndSimultaneousDeathsKeepTheInstanceAlive() {
        // WorldEmpty can pass when everyone is spectating. They are still connected.
        assertFalse(RoundEmptyCondition.permitsRemoval(roundActive = true, connectedPlayers = 1))
        assertFalse(RoundEmptyCondition.permitsRemoval(roundActive = true, connectedPlayers = 4))
    }

    @Test fun lastDisconnectAndRoundTeardownAllowCleanup() {
        assertTrue(RoundEmptyCondition.permitsRemoval(roundActive = true, connectedPlayers = 0))
        assertTrue(RoundEmptyCondition.permitsRemoval(roundActive = false, connectedPlayers = 1))
    }

    @Test fun preservesMapConditionsAndAddsTheGuardOnlyOnce() {
        for (original in listOf(WorldEmptyCondition(20.0), IdleTimeoutCondition())) {
            val config = InstanceWorldConfig()
            config.setRemovalConditions(original)
            RoundEmptyCondition.install(config)
            RoundEmptyCondition.install(config)
            assertEquals(2, config.removalConditions.size)
            assertSame(original, config.removalConditions.first())
            assertTrue(config.removalConditions.last() is RoundEmptyCondition)
        }
    }

    @Test fun doesNotEnableCleanupOnAPersistentMap() {
        val config = InstanceWorldConfig()
        RoundEmptyCondition.install(config)
        assertTrue(config.removalConditions.isEmpty())
    }
}
