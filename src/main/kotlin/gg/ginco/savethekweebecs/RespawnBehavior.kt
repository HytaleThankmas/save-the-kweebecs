package gg.ginco.savethekweebecs

import com.hypixel.hytale.component.Ref
import com.hypixel.hytale.logger.HytaleLogger
import com.hypixel.hytale.protocol.GameMode
import com.hypixel.hytale.protocol.packets.interface_.EventTitleStyle
import com.hypixel.hytale.server.core.Message
import com.hypixel.hytale.server.core.entity.entities.Player
import com.hypixel.hytale.server.core.event.events.player.PlayerDisconnectEvent
import com.hypixel.hytale.server.core.modules.entity.gamemode.GameModeTypes
import com.hypixel.hytale.server.core.modules.entitystats.EntityStatMap
import com.hypixel.hytale.server.core.modules.entitystats.asset.DefaultEntityStatTypes
import com.hypixel.hytale.server.core.universe.PlayerRef
import com.hypixel.hytale.server.core.universe.world.storage.EntityStore
import com.hypixel.hytale.server.core.util.EventTitleUtil
import gg.ginco.minigame.behavior.GameBehavior
import gg.ginco.minigame.behavior.MinigameContext
import gg.ginco.minigame.event.PlayerJoinedInstanceEvent
import gg.ginco.minigame.event.PlayerLeftInstanceEvent
import java.util.UUID
import kotlin.math.ceil

/**
 * Delayed respawn. The instance's death config ([KitBehavior]) puts a dying member into
 * [WorldContract.DEATH_GAME_MODE_TYPE] in place. This behavior counts down
 * [WorldContract.RESPAWN_SECONDS] with a title, then takes them out of the type and sends
 * them to a team spawn through the world's [TeamRespawnController]. Outside live play a
 * spectating member is revived at once. State is touched on the world thread only.
 */
class RespawnBehavior(ctx: MinigameContext) : GameBehavior("save-the-kweebecs-respawn") {

    override val displayName = "Save the Kweebecs respawn delay"

    private class Pending(val deadline: Long, var shown: Int = 0)

    private val pending = HashMap<UUID, Pending>()
    /** Members who disconnected while spectating. Their saved position may be anywhere a spectator can fly. */
    private val respawnOnReturn = HashSet<UUID>()

    override fun onActivate(ctx: MinigameContext) {
        ctx.onEvent<PlayerLeftInstanceEvent> { e ->
            if (e.instance != ctx.controllerRef) return@onEvent
            pending.remove(e.uuid)
            respawnOnReturn.remove(e.uuid)
            e.playerEntity?.takeIf { it.isValid }?.let { leaveDeathType(ctx, it) }
        }
        ctx.onEvent<PlayerDisconnectEvent> { e ->
            val ref = e.playerRef.reference ?: return@onEvent
            if (ref.store !== ctx.store) return@onEvent
            val uuid = e.playerRef.uuid
            // The entity is saved on removal, which is queued on the world thread after this event.
            val clear = Runnable {
                pending.remove(uuid)
                if (ref.isValid && ctx.membershipOf(ref)?.controllerRef == ctx.controllerRef && leaveDeathType(ctx, ref)) {
                    respawnOnReturn.add(uuid)
                }
            }
            if (ctx.world.isInThread) clear.run() else ctx.world.execute(clear)
        }
        ctx.onEvent<PlayerJoinedInstanceEvent> { e ->
            if (e.instance != ctx.controllerRef) return@onEvent
            if (respawnOnReturn.remove(e.player.uuid)) sendToSpawn(ctx, e.playerEntity)
        }
        tick(ctx)
    }

    override fun onDeactivate(ctx: MinigameContext) {
        for (player in ctx.players().all()) leaveDeathType(ctx, player)
        pending.clear()
        respawnOnReturn.clear()
    }

    private fun tick(ctx: MinigameContext) {
        ctx.runLater(POLL_TICKS) {
            update(ctx)
            tick(ctx)
        }
    }

    private fun update(ctx: MinigameContext) {
        val session = Rounds.get(ctx.world.name) ?: return
        val live = Rounds.playing(ctx.store, session)
        val now = System.nanoTime()
        val spectating = HashSet<UUID>()
        for (player in ctx.players().all()) {
            val playerRef = ctx.store.getComponent(player, PlayerRef.getComponentType()) ?: continue
            if (GameModeTypes.getCurrentTypeId(player, ctx.store) != WorldContract.DEATH_GAME_MODE_TYPE) continue
            spectating.add(playerRef.uuid)
            val entry = pending.getOrPut(playerRef.uuid) { Pending(now + WorldContract.RESPAWN_SECONDS * 1_000_000_000L) }
            val left = ceil((entry.deadline - now) / 1_000_000_000.0).toInt()
            if (!live || left <= 0) {
                if (revive(ctx, player)) pending.remove(playerRef.uuid)
            } else if (left != entry.shown) {
                entry.shown = left
                EventTitleUtil.showEventTitleToPlayer(playerRef, Message.raw("Respawning in $left"), Message.empty(),
                    EventTitleStyle.Default, null, TITLE_SECONDS, 0f, 0f)
            }
        }
        pending.keys.retainAll(spectating)
    }

    private fun revive(ctx: MinigameContext, player: Ref<EntityStore>): Boolean {
        if (!leaveDeathType(ctx, player)) return false
        ctx.store.getComponent(player, EntityStatMap.getComponentType())
            ?.maximizeStatValue(DefaultEntityStatTypes.getHealth())
        sendToSpawn(ctx, player)
        return true
    }

    /** Returns true when [player] was in the death type and has left it. */
    private fun leaveDeathType(ctx: MinigameContext, player: Ref<EntityStore>): Boolean {
        if (GameModeTypes.getCurrentTypeId(player, ctx.store) != WorldContract.DEATH_GAME_MODE_TYPE) return false
        if (!GameModeTypes.exit(player, ctx.store)) return false
        Player.setGameMode(player, GameMode.Adventure, ctx.store)
        return true
    }

    private fun sendToSpawn(ctx: MinigameContext, player: Ref<EntityStore>) {
        ctx.world.deathConfig.respawnController.respawnPlayer(ctx.world, player, ctx.store).exceptionally { failure ->
            LOGGER.atSevere().withCause(failure).log("Delayed respawn teleport failed")
            null
        }
    }

    private companion object {
        val LOGGER: HytaleLogger = HytaleLogger.forEnclosingClass()
        const val POLL_TICKS = 5L
        const val TITLE_SECONDS = 1.2f
    }
}
