package gg.ginco.savethekweebecs

import com.hypixel.hytale.component.Ref
import com.hypixel.hytale.server.core.entity.entities.Player
import com.hypixel.hytale.server.core.entity.entities.player.hud.CustomUIHud
import com.hypixel.hytale.server.core.universe.PlayerRef
import com.hypixel.hytale.server.core.universe.world.storage.EntityStore
import java.util.UUID
import kotlin.math.ceil

/**
 * Round HUDs: start countdown, in-round strip (team, kweebecs left, time left,
 * coins) and the winner card, refreshed once a second from the phase clock.
 */
class HudBehavior : GameBehavior("save-the-kweebecs-hud") {

    override val displayName = "Save the Kweebecs round HUDs"

    private val huds = HashMap<UUID, CustomUIHud>()
    private var goTicks = 0

    private class Gain(val amount: Int, val until: Long)

    private val lastCoins = HashMap<UUID, Int>()
    private val gains = HashMap<UUID, Gain>()

    override fun onActivate(ctx: RoundContext) {
        ctx.onEvent<PhaseChangedEvent> { e ->
            when (e.new) {
                Phase.Kind.PLAYING -> goTicks = GO_SECONDS
                Phase.Kind.ENDING -> showWinners(ctx)
                else -> {}
            }
            refresh(ctx)
        }
        ctx.onEvent<PlayerLeftRoundEvent> { e ->
            huds.remove(e.uuid)
            lastCoins.remove(e.uuid)
            gains.remove(e.uuid)
        }
        tick(ctx)
    }

    override fun onDeactivate(ctx: RoundContext) {
        removeAll(ctx)
    }

    // runLater drops the task once the behavior is deactivated, ending the loop.
    private fun tick(ctx: RoundContext) {
        ctx.runLater(20L) {
            refresh(ctx)
            if (goTicks > 0) goTicks--
            tick(ctx)
        }
    }

    private fun refresh(ctx: RoundContext) {
        val phase = ctx.phase
        when (phase.kind) {
            Phase.Kind.WAITING -> forEachMember(ctx) { player, playerRef, _ ->
                if (huds[playerRef.uuid] is CountdownHud) remove(ctx, player, playerRef)
            }
            Phase.Kind.PREPARING -> {
                val seconds = ceil(phase.seconds).toInt()
                if (seconds > CountdownHud.MAX) return
                val n = seconds.coerceAtLeast(1)
                forEachMember(ctx) { player, playerRef, kweebec ->
                    val hud = huds[playerRef.uuid] as? CountdownHud
                    if (hud != null) hud.set(n) else swap(ctx, player, playerRef, CountdownHud(playerRef, kweebec, n, Rounds.get(ctx.world.name)?.defenders ?: WorldContract.TEAM_TRORK))
                }
            }
            Phase.Kind.PLAYING -> {
                val session = Rounds.get(ctx.world.name)
                val cages = session?.state?.snapshot()?.values?.toList().orEmpty()
                val secondsLeft = session?.state?.secondsLeft() ?: 0
                val defenders = session?.defenders ?: WorldContract.TEAM_TRORK
                forEachMember(ctx) { player, playerRef, kweebec ->
                    val current = huds[playerRef.uuid]
                    if (goTicks > 0 && current is CountdownHud) {
                        current.set(0)
                        return@forEachMember
                    }
                    val coins = session?.state?.balance(playerRef.uuid) ?: 0
                    val state = GameHud.State(cages, secondsLeft, coins, gain(playerRef.uuid, coins))
                    if (current is GameHud) current.set(state) else swap(ctx, player, playerRef, GameHud(playerRef, kweebec, defenders, state))
                }
            }
            else -> {}
        }
    }

    /** Coins gained since the last refresh, summed while the notice is still showing. */
    private fun gain(uuid: UUID, coins: Int): Int {
        val now = System.nanoTime()
        val before = lastCoins.put(uuid, coins)
        val showing = gains[uuid]?.takeIf { now < it.until }
        if (before != null && coins > before) {
            gains[uuid] = Gain((showing?.amount ?: 0) + coins - before, now + GAIN_SECONDS * 1_000_000_000L)
        }
        return gains[uuid]?.takeIf { now < it.until }?.amount ?: 0
    }

    private fun showWinners(ctx: RoundContext) {
        val kweebecsWon = when (ctx.phase.reason) {
            EndReason.WIN_CONDITION -> true
            EndReason.TIMEOUT -> false
            else -> null
        }
        forEachMember(ctx) { player, playerRef, kweebec ->
            if (kweebecsWon == null) {
                remove(ctx, player, playerRef)
                return@forEachMember
            }
            val stat = { id: String -> ctx.round.stats.playerTotal(playerRef.uuid, id) }
            swap(ctx, player, playerRef, WinHud(
                playerRef, kweebec, kweebecsWon,
                stat(WorldContract.STAT_KILLS), stat(WorldContract.STAT_RESCUES), stat(WorldContract.STAT_COINS),
                ctx.round.defenders.faction.team, Rounds.get(ctx.world.name)?.state?.forfeited == true))
        }
    }

    private fun forEachMember(ctx: RoundContext, action: (Ref<EntityStore>, PlayerRef, Boolean) -> Unit) {
        for (player in ctx.players().all()) {
            val playerComponent = ctx.store.getComponent(player, Player.getComponentType()) ?: continue
            if (playerComponent.isWaitingForClientReady) continue
            val playerRef = ctx.store.getComponent(player, PlayerRef.getComponentType()) ?: continue
            val team = Rounds.team(ctx.store, player) ?: continue
            action(player, playerRef, team == WorldContract.TEAM_KWEEBEC)
        }
    }

    private fun swap(ctx: RoundContext, player: Ref<EntityStore>, playerRef: PlayerRef, hud: CustomUIHud) {
        val manager = ctx.store.getComponent(player, Player.getComponentType())?.hudManager ?: return
        huds.put(playerRef.uuid, hud)?.let { manager.removeCustomHud(playerRef, it.key) }
        manager.addCustomHud(playerRef, hud)
    }

    private fun remove(ctx: RoundContext, player: Ref<EntityStore>, playerRef: PlayerRef) {
        val hud = huds.remove(playerRef.uuid) ?: return
        ctx.store.getComponent(player, Player.getComponentType())?.hudManager?.removeCustomHud(playerRef, hud.key)
    }

    private fun removeAll(ctx: RoundContext) {
        for (uuid in huds.keys.toList()) {
            val player = ctx.playerEntity(uuid) ?: continue
            val playerRef = ctx.store.getComponent(player, PlayerRef.getComponentType()) ?: continue
            remove(ctx, player, playerRef)
        }
        huds.clear()
    }

    private companion object {
        const val GO_SECONDS = 1
        const val GAIN_SECONDS = 3
    }
}
