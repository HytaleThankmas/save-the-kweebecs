package gg.ginco.savethekweebecs

import com.hypixel.hytale.component.ComponentAccessor
import com.hypixel.hytale.component.Ref
import com.hypixel.hytale.server.core.Message
import com.hypixel.hytale.server.core.asset.type.gameplay.respawn.RespawnController
import com.hypixel.hytale.server.core.inventory.InventoryComponent
import com.hypixel.hytale.server.core.inventory.ItemStack
import com.hypixel.hytale.server.core.inventory.container.ItemContainer
import com.hypixel.hytale.server.core.modules.entity.teleport.Teleport
import com.hypixel.hytale.server.core.modules.entity.component.TransformComponent
import com.hypixel.hytale.server.core.universe.PlayerRef
import com.hypixel.hytale.server.core.universe.world.World
import com.hypixel.hytale.server.core.universe.world.storage.EntityStore
import java.util.concurrent.CompletableFuture

class TeamRespawnController : RespawnController {
    companion object {
        @JvmField val CODEC = com.hypixel.hytale.codec.builder.BuilderCodec.builder(
            TeamRespawnController::class.java, ::TeamRespawnController).build()

        /** Leftover bombs count toward the 12 per spawn. */
        internal fun restoreBombs(inventory: ItemContainer, bombs: ItemStack): Boolean {
            val held = inventory.countItemStacks { it.itemId == bombs.itemId }
            val difference = bombs.quantity - held
            if (difference == 0) return true
            if (difference < 0) return inventory.removeItemStack(requireNotNull(bombs.withQuantity(-difference))).succeeded()

            var remaining = inventory.addItemStack(requireNotNull(bombs.withQuantity(difference))).remainder ?: return true
            // Merge partial stacks to make room without losing gear.
            for (index in 0 until inventory.capacity.toInt()) {
                val slot = index.toShort()
                val stack = inventory.getItemStack(slot) ?: continue
                if (stack.isEmpty || stack.quantity >= stack.item.maxStack) continue
                if (inventory.combineItemStacksIntoSlot(inventory, slot).list.isEmpty()) continue
                remaining = inventory.addItemStack(remaining).remainder ?: return true
            }
            return false
        }
    }
    override fun respawnPlayer(world: World, ref: Ref<EntityStore>, accessor: ComponentAccessor<EntityStore>): CompletableFuture<Void> {
        val completion = CompletableFuture<Void>()
        world.execute {
            try {
                val session = Rounds.get(world.name)
                if (!ref.isValid || session == null) { completion.complete(null); return@execute }
                val store = ref.store
                if (!Rounds.current(store, session) || !Rounds.member(store, session, ref)) {
                    completion.complete(null)
                    return@execute
                }
                WeaponDurability.restore(store, ref)
                val team = Rounds.team(store, ref) ?: error("Respawning member has no team")
                val spawns = Regions.spawnPointsOf(world, MapFactions.spawnTag(session.round, team))
                check(spawns.isNotEmpty()) { "No spawn points for $team" }
                val target = spawns[Math.floorMod(session.nextSpawn++, spawns.size)]
                val rotation = target.rotation ?: store.getComponent(ref, TransformComponent.getComponentType())!!.rotation
                // Same Teleport component path as vanilla HomeOrSpawnPoint.
                store.addComponent(ref, Teleport.getComponentType(), Teleport.createForPlayer(target.position, rotation))
                if (team == WorldContract.TEAM_GOBLIN && Rounds.playing(store, session)) {
                    val bombs = TeamKits.goblinBombs
                    val inventory = InventoryComponent.getCombined(store, ref, *InventoryComponent.EVERYTHING)
                    if (!restoreBombs(inventory, ItemStack(bombs.id, bombs.quantity))) {
                        store.getComponent(ref, PlayerRef.getComponentType())?.sendMessage(
                            Message.raw("Your inventory is too full for a complete bomb refill."))
                    }
                }
                completion.complete(null)
            } catch (failure: Throwable) { completion.completeExceptionally(failure) }
        }
        return completion
    }
}
