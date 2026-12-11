package gg.ginco.savethekweebecs

import com.hypixel.hytale.component.Ref
import com.hypixel.hytale.server.core.entity.entities.Player
import com.hypixel.hytale.server.core.entity.entities.player.hud.CustomUIHud
import com.hypixel.hytale.server.core.universe.PlayerRef
import com.hypixel.hytale.server.core.universe.world.storage.EntityStore
import gg.ginco.minigame.behavior.GameBehavior
import gg.ginco.minigame.behavior.MinigameContext
import gg.ginco.minigame.component.EndReason
import gg.ginco.minigame.component.Phase
import gg.ginco.minigame.component.TeamData
import gg.ginco.minigame.component.TeamRef
import gg.ginco.minigame.event.PhaseChangedEvent
import gg.ginco.minigame.event.PlayerLeftInstanceEvent
import gg.ginco.minigame.util.Stats
import java.util.UUID
import kotlin.math.ceil

/**
 * Round HUDs: start countdown, in-round bar (kweebecs left, time left, coins)
 * and the winner screen. , refreshed once a second from the
 * phase clock.
 */
class HudBehavior(ctx: MinigameContext) : GameBehavior("save-the-kweebecs-hud") {

    override val displayName = "Save the Kweebecs round HUDs"

    private val huds = HashMap<UUID, CustomUIHud>()
    private var goTicks = 0

    override fun onActivate(ctx: MinigameContext) {
        ctx.onEvent<PhaseChangedEvent> { e ->
            if (e.instance != ctx.controllerRef) return@onEvent
            when (e.new) {
                Phase.Kind.PLAYING -> goTicks = GO_SECONDS
                Phase.Kind.ENDING -> showWinners(ctx)
                Phase.Kind.CLEANUP -> removeAll(ctx)
                else -> {}
            }
            refresh(ctx)
        }
        ctx.onEvent<PlayerLeftInstanceEvent> { e ->
            if (e.instance != ctx.controllerRef) return@onEvent
            val player = e.playerEntity?.takeIf { it.isValid() }
            val playerRef = e.player
            if (player == null || playerRef == null) huds.remove(e.uuid) else remove(ctx, player, playerRef)
        }
        tick(ctx)
    }

    override fun onDeactivate(ctx: MinigameContext) {
        removeAll(ctx)
    }

    // runLater drops the task once the behavior is deactivated, ending the loop.
    private fun tick(ctx: MinigameContext) {
        ctx.runLater(20L) {
            refresh(ctx)
            if (goTicks > 0) goTicks--
            tick(ctx)
        }
    }

    private fun refresh(ctx: MinigameContext) {
        val phase = ctx.store.getComponent(ctx.controllerRef, Phase.componentType) ?: return
        when (phase.kind) {
            Phase.Kind.WAITING -> forEachMember(ctx) { player, playerRef, _ ->
                if (huds[playerRef.uuid] is CountdownHud) remove(ctx, player, playerRef)
            }
            Phase.Kind.COUNTDOWN -> {
                val seconds = ceil(phase.seconds).toInt()
                if (seconds > CountdownHud.MAX) return
                val n = seconds.coerceAtLeast(1)
                forEachMember(ctx) { player, playerRef, kweebec ->
                    val hud = huds[playerRef.uuid] as? CountdownHud
                    if (hud != null) hud.set(n) else swap(ctx, player, playerRef, CountdownHud(playerRef, kweebec, n, Rounds.get(ctx.world.name)?.defenders ?: WorldContract.TEAM_TRORK))
                }
            }
            Phase.Kind.PLAYING -> {
                val total = Rounds.get(ctx.world.name)?.state?.snapshot()?.size ?: 0
                val left = Rounds.get(ctx.world.name)?.state?.remaining() ?: 0
                val secondsLeft = Rounds.get(ctx.world.name)?.state?.secondsLeft() ?: 0
                forEachMember(ctx) { player, playerRef, kweebec ->
                    val current = huds[playerRef.uuid]
                    if (goTicks > 0 && current is CountdownHud) {
                        current.set(0)
                        return@forEachMember
                    }
                    val state = GameHud.State(left, total, secondsLeft, Rounds.get(ctx.world.name)?.state?.balance(playerRef.uuid) ?: 0)
                    if (current is GameHud) current.set(state) else swap(ctx, player, playerRef, GameHud(playerRef, state))
                }
            }
            else -> {}
        }
    }

    private fun showWinners(ctx: MinigameContext) {
        val phase = ctx.store.getComponent(ctx.controllerRef, Phase.componentType) ?: return
        val kweebecsWon = when (phase.reason) {
            EndReason.WIN_CONDITION -> true
            EndReason.TIMEOUT -> false
            else -> null
        }
        forEachMember(ctx) { player, playerRef, kweebec ->
            if (kweebecsWon == null) {
                remove(ctx, player, playerRef)
                return@forEachMember
            }
            val stat = { id: String -> Stats.playerTotal(ctx.store, ctx.controllerRef, playerRef, id) }
            swap(ctx, player, playerRef, WinHud(
                playerRef, kweebec, kweebecsWon,
                stat(WorldContract.STAT_KILLS), stat(WorldContract.STAT_RESCUES), stat(WorldContract.STAT_COINS),
                Rounds.get(ctx.world.name)?.defenders ?: WorldContract.TEAM_TRORK))
        }
    }

    private fun forEachMember(ctx: MinigameContext, action: (Ref<EntityStore>, PlayerRef, Boolean) -> Unit) {
        for (player in ctx.players().all()) {
            val playerRef = ctx.store.getComponent(player, PlayerRef.getComponentType()) ?: continue
            val teamRef = ctx.store.getComponent(player, TeamRef.componentType)?.teamRef?.takeIf { it.isValid() }
            val team = teamRef?.let { ctx.store.getComponent(it, TeamData.componentType) }?.name ?: continue
            action(player, playerRef, team == WorldContract.TEAM_KWEEBEC)
        }
    }

    private fun swap(ctx: MinigameContext, player: Ref<EntityStore>, playerRef: PlayerRef, hud: CustomUIHud) {
        val manager = ctx.store.getComponent(player, Player.getComponentType())?.hudManager ?: return
        huds.put(playerRef.uuid, hud)?.let { manager.removeCustomHud(playerRef, it.key) }
        manager.addCustomHud(playerRef, hud)
    }

    private fun remove(ctx: MinigameContext, player: Ref<EntityStore>, playerRef: PlayerRef) {
        val hud = huds.remove(playerRef.uuid) ?: return
        ctx.store.getComponent(player, Player.getComponentType())?.hudManager?.removeCustomHud(playerRef, hud.key)
    }

    private fun removeAll(ctx: MinigameContext) {
        for (uuid in huds.keys.toList()) {
            val player = ctx.playerEntity(uuid) ?: continue
            val playerRef = ctx.store.getComponent(player, PlayerRef.getComponentType()) ?: continue
            remove(ctx, player, playerRef)
        }
        huds.clear()
    }

    private companion object {
        const val GO_SECONDS = 1
    }
}
