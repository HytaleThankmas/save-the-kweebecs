package gg.ginco.savethekweebecs

import com.hypixel.hytale.builtin.instances.config.InstanceWorldConfig
import com.hypixel.hytale.component.ArchetypeChunk
import com.hypixel.hytale.component.CommandBuffer
import com.hypixel.hytale.component.ComponentAccessor
import com.hypixel.hytale.component.Ref
import com.hypixel.hytale.component.Store
import com.hypixel.hytale.component.query.Query
import com.hypixel.hytale.component.system.tick.DelayedEntitySystem
import com.hypixel.hytale.protocol.GameMode
import com.hypixel.hytale.server.core.asset.type.entityeffect.config.EntityEffect
import com.hypixel.hytale.server.core.asset.type.entityeffect.config.OverlapBehavior
import com.hypixel.hytale.server.core.entity.effect.EffectControllerComponent
import com.hypixel.hytale.server.core.entity.entities.Player
import com.hypixel.hytale.server.core.event.events.player.AddPlayerToWorldEvent
import com.hypixel.hytale.server.core.modules.physics.component.Velocity
import com.hypixel.hytale.server.core.universe.PlayerRef
import com.hypixel.hytale.server.core.universe.world.World
import com.hypixel.hytale.server.core.universe.world.storage.EntityStore

/**
 * Holds players who reach an instance of one of [WorldContract.MAPS] before its round starts,
 * while GamesUI waits for the rest of the launch: Adventure mode and a refreshed movement freeze,
 * with [BlockGate] and [TeamDamageGate] cancelling block changes and damage. The hold is derived
 * from the world alone, so it ends by itself once a round starts there, once the player leaves,
 * or once the world is removed.
 */
object WaitingRoom {
    private const val FREEZE = "SaveTheKweebecs_CountdownFreeze"
    private const val FREEZE_SECONDS = 1f

    fun holds(world: World): Boolean =
        Round.of(world) == null && InstanceWorldConfig.get(world.worldConfig)?.instanceName in WorldContract.MAPS

    /** World thread. */
    fun hold(ref: Ref<EntityStore>) {
        val store = ref.store
        if (!ref.isValid || !holds(store.externalData.world)) return
        Player.setGameMode(ref, GameMode.Adventure, store)
        store.getComponent(ref, Velocity.getComponentType())?.setZero()
        freeze(ref, store)
    }

    fun onJoin(event: AddPlayerToWorldEvent) {
        val player = event.holder.getComponent(PlayerRef.getComponentType()) ?: return
        val world = event.world
        world.execute {
            val ref = player.reference?.takeIf { it.store === world.entityStore.store } ?: return@execute
            hold(ref)
        }
    }

    private fun freeze(ref: Ref<EntityStore>, accessor: ComponentAccessor<EntityStore>) {
        val effect = EntityEffect.getAssetMap().getAsset(FREEZE) ?: return
        accessor.getComponent(ref, EffectControllerComponent.getComponentType())
            ?.addEffect(ref, effect, FREEZE_SECONDS, OverlapBehavior.OVERWRITE, accessor)
    }

    /** Renews the freeze well inside its duration, so a held player never gets a frame to move. */
    class Refresh : DelayedEntitySystem<EntityStore>(0.25f) {
        override fun tick(
            dt: Float,
            index: Int,
            chunk: ArchetypeChunk<EntityStore>,
            store: Store<EntityStore>,
            buffer: CommandBuffer<EntityStore>,
        ) {
            if (holds(store.externalData.world)) freeze(chunk.getReferenceTo(index), buffer)
        }

        override fun getQuery(): Query<EntityStore> =
            Query.and(PlayerRef.getComponentType(), EffectControllerComponent.getComponentType())
    }
}
