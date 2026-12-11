package gg.ginco.savethekweebecs

import com.hypixel.hytale.component.Ref
import com.hypixel.hytale.logger.HytaleLogger
import com.hypixel.hytale.protocol.GameMode
import com.hypixel.hytale.protocol.packets.interface_.EventTitleStyle
import com.hypixel.hytale.server.core.Message
import com.hypixel.hytale.server.core.entity.entities.Player
import com.hypixel.hytale.server.core.modules.entity.gamemode.GameModeTypes
import com.hypixel.hytale.server.core.modules.entitystats.EntityStatMap
import com.hypixel.hytale.server.core.modules.entitystats.asset.DefaultEntityStatTypes
import com.hypixel.hytale.server.core.universe.PlayerRef
import com.hypixel.hytale.server.core.universe.world.storage.EntityStore
import com.hypixel.hytale.server.core.util.EventTitleUtil
import java.util.UUID
import kotlin.math.ceil

/**
 * Delayed respawn. The instance's death config ([KitBehavior]) puts a dying member into
 * [WorldContract.DEATH_GAME_MODE_TYPE] in place. This behavior keeps their camera on a living
 * teammate ([TeamSpectate]), counts down [WorldContract.RESPAWN_SECONDS] with a title, then
 * takes them out of the type, which detaches the camera, and sends
 * them to a team spawn through the world's [TeamRespawnController]. Outside live play a
 * spectating member is revived at once. State is touched on the world thread only.
 */
class RespawnBehavior : GameBehavior("save-the-kweebecs-respawn") {

    override val displayName = "Save the Kweebecs respawn delay"

    private class Pending(val deadline: Long, var shown: Int = 0)

    private val pending = HashMap<UUID, Pending>()

    override fun onActivate(ctx: RoundContext) {
        ctx.onEvent<PlayerLeftRoundEvent> { e -> pending.remove(e.uuid) }
        tick(ctx)
    }

    override fun onDeactivate(ctx: RoundContext) {
        for (player in ctx.players().all()) leaveDeathType(ctx, player)
        pending.clear()
    }

    private fun tick(ctx: RoundContext) {
        ctx.runLater(POLL_TICKS) {
            update(ctx)
            tick(ctx)
        }
    }

    private fun update(ctx: RoundContext) {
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
                if (revive(ctx, player)) {
                    pending.remove(playerRef.uuid)
                    if (live && entry.shown > 0) EventTitleUtil.hideEventTitleFromPlayer(playerRef, 0f)
                }
                continue
            }
            TeamSpectate.enforce(ctx.store, player)
            if (left != entry.shown) {
                entry.shown = left
                EventTitleUtil.showEventTitleToPlayer(playerRef, Message.raw("Respawning in $left"), Message.empty(),
                    EventTitleStyle.Default, null, TITLE_SECONDS, 0f, 0f)
            }
        }
        pending.keys.retainAll(spectating)
    }

    private fun revive(ctx: RoundContext, player: Ref<EntityStore>): Boolean {
        if (!leaveDeathType(ctx, player)) return false
        ctx.store.getComponent(player, EntityStatMap.getComponentType())
            ?.maximizeStatValue(DefaultEntityStatTypes.getHealth())
        sendToSpawn(ctx, player)
        return true
    }

    /** Returns true when [player] was in the death type and has left it. */
    private fun leaveDeathType(ctx: RoundContext, player: Ref<EntityStore>): Boolean {
        if (GameModeTypes.getCurrentTypeId(player, ctx.store) != WorldContract.DEATH_GAME_MODE_TYPE) return false
        if (!GameModeTypes.exit(player, ctx.store)) return false
        Player.setGameMode(player, GameMode.Adventure, ctx.store)
        return true
    }

    private fun sendToSpawn(ctx: RoundContext, player: Ref<EntityStore>) {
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
