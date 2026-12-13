package gg.ginco.savethekweebecs

import com.hypixel.hytale.builtin.instances.config.InstanceWorldConfig
import com.hypixel.hytale.builtin.instances.removal.IdleTimeoutCondition
import com.hypixel.hytale.builtin.instances.removal.RemovalCondition
import com.hypixel.hytale.builtin.instances.removal.WorldEmptyCondition
import com.hypixel.hytale.codec.builder.BuilderCodec
import com.hypixel.hytale.component.Store
import com.hypixel.hytale.server.core.universe.world.storage.ChunkStore

/** Hytale's empty-world checks skip spectators, including players waiting to respawn. */
class RoundEmptyCondition : RemovalCondition {
    override fun shouldRemoveWorld(store: Store<ChunkStore>): Boolean {
        val world = store.externalData.world
        return permitsRemoval(Round.of(world) != null, world.playerRefs.size)
    }

    companion object {
        val CODEC = BuilderCodec.builder(RoundEmptyCondition::class.java, ::RoundEmptyCondition).build()

        internal fun permitsRemoval(roundActive: Boolean, connectedPlayers: Int): Boolean =
            !roundActive || connectedPlayers == 0

        // Instances requires every condition to pass. Keep the map's timers and add a
        // guard only for this copy. safeRemoveInstance replaces the conditions at teardown.
        fun install(config: InstanceWorldConfig) {
            val conditions = config.removalConditions
            if (conditions.none { it is WorldEmptyCondition || it is IdleTimeoutCondition }) return
            if (conditions.any { it is RoundEmptyCondition }) return
            config.setRemovalConditions(*conditions, RoundEmptyCondition())
        }
    }
}
