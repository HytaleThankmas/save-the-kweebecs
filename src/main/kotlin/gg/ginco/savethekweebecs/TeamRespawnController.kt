package gg.ginco.savethekweebecs

import com.hypixel.hytale.component.ComponentAccessor
import com.hypixel.hytale.component.Ref
import com.hypixel.hytale.server.core.asset.type.gameplay.respawn.RespawnController
import com.hypixel.hytale.server.core.modules.entity.teleport.Teleport
import com.hypixel.hytale.server.core.modules.entity.component.TransformComponent
import com.hypixel.hytale.server.core.universe.world.World
import com.hypixel.hytale.server.core.universe.world.storage.EntityStore
import gg.ginco.minigame.util.Regions
import java.util.concurrent.CompletableFuture

class TeamRespawnController : RespawnController {
    companion object {
        @JvmField val CODEC = com.hypixel.hytale.codec.builder.BuilderCodec.builder(
            TeamRespawnController::class.java, ::TeamRespawnController).build()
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
                val spawns = Regions.spawnPointsOf(world, if (team == WorldContract.TEAM_GOBLIN) WorldContract.SPAWN_GOBLIN else Regions.spawnTypeFor(team))
                check(spawns.isNotEmpty()) { "No spawn points for $team" }
                val target = spawns[Math.floorMod(session.nextSpawn++, spawns.size)]
                val rotation = target.rotation ?: store.getComponent(ref, TransformComponent.getComponentType())!!.rotation
                // Same Teleport component path as vanilla HomeOrSpawnPoint.
                store.addComponent(ref, Teleport.getComponentType(), Teleport.createForPlayer(target.position, rotation))
                completion.complete(null)
            } catch (failure: Throwable) { completion.completeExceptionally(failure) }
        }
        return completion
    }
}
