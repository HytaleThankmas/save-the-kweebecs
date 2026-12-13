package gg.ginco.savethekweebecs

import com.hypixel.hytale.component.AddReason
import com.hypixel.hytale.component.Holder
import com.hypixel.hytale.component.Ref
import com.hypixel.hytale.component.RemoveReason
import com.hypixel.hytale.component.Store
import com.hypixel.hytale.component.dependency.Dependency
import com.hypixel.hytale.component.dependency.Order
import com.hypixel.hytale.component.dependency.SystemDependency
import com.hypixel.hytale.component.query.Query
import com.hypixel.hytale.component.system.HolderSystem
import com.hypixel.hytale.server.core.entity.entities.Player
import com.hypixel.hytale.server.core.entity.nameplate.Nameplate
import com.hypixel.hytale.server.core.inventory.InventoryComponent
import com.hypixel.hytale.server.core.modules.entity.gamemode.GameModeTypes
import com.hypixel.hytale.server.core.modules.entity.player.PlayerSavingSystems
import com.hypixel.hytale.server.core.universe.PlayerRef
import com.hypixel.hytale.server.core.universe.world.storage.EntityStore
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap

/**
 * Strips round state from a player entity leaving a live round's world, whichever way it
 * leaves (world change, disconnect, kick). The holder is cleaned before it is saved or added
 * to the next world. What needs a live entity (HUDs, the death game mode) is finished by
 * [onReady] once the player is ready wherever they land.
 */
class RoundExit : HolderSystem<EntityStore>() {

    override fun onEntityAdd(holder: Holder<EntityStore>, reason: AddReason, store: Store<EntityStore>) {}

    override fun onEntityRemoved(holder: Holder<EntityStore>, reason: RemoveReason, store: Store<EntityStore>) {
        val round = Round.of(store) ?: return
        val player = holder.getComponent(PlayerRef.getComponentType()) ?: return
        val inventories = InventoryComponent.EVERYTHING.toList() + listOf(
            InventoryComponent.Tool.getComponentType(),
            InventoryComponent.AbilitySlots.getComponentType(),
            InventoryComponent.RuneBag.getComponentType(),
        )
        for (type in inventories) holder.getComponent(type)?.inventory?.clear()
        holder.getComponent(Nameplate.getComponentType())?.let {
            it.setText(player.username)
            it.setColor(null)
        }
        FxBehavior.stopMusic(holder)
        unfinished.add(player.uuid)
        val uuid = player.uuid
        val username = player.username
        round.world.execute { round.left(uuid, username) }
    }

    override fun getQuery(): Query<EntityStore> = PlayerRef.getComponentType()

    override fun getDependencies(): Set<Dependency<EntityStore>> =
        setOf(SystemDependency(Order.BEFORE, PlayerSavingSystems.EntityRemovedSystem::class.java))

    companion object {
        private val unfinished = ConcurrentHashMap.newKeySet<UUID>()

        /** Removes round HUDs and the death game mode from a player who left a round. World thread. */
        fun onReady(ref: Ref<EntityStore>) {
            val store = ref.store
            val player = store.getComponent(ref, PlayerRef.getComponentType()) ?: return
            // RemoveWorldEvent can unregister a round before the world drains its players.
            // In that case onEntityRemoved never recorded the exit. Still clear our own
            // HUDs and death mode in the destination, but never interrupt an active respawn.
            if (!unfinished.remove(player.uuid) && Round.of(store) != null) return
            store.getComponent(ref, Player.getComponentType())?.hudManager?.let { huds ->
                for ((key, hud) in huds.customHuds.entries.toList()) {
                    if (hud is CountdownHud || hud is GameHud || hud is WinHud) huds.removeCustomHud(player, key)
                }
            }
            if (GameModeTypes.getCurrentTypeId(ref, store) == WorldContract.DEATH_GAME_MODE_TYPE) GameModeTypes.exit(ref, store)
        }
    }
}
