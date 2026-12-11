package gg.ginco.savethekweebecs

import com.hypixel.hytale.component.Ref
import com.hypixel.hytale.component.Store
import com.hypixel.hytale.server.core.Message
import com.hypixel.hytale.server.core.universe.PlayerRef
import com.hypixel.hytale.server.core.universe.world.storage.EntityStore
import gg.ginco.minigame.behavior.GameBehavior
import gg.ginco.minigame.behavior.MinigameContext
import gg.ginco.minigame.util.Stats

/** Framework counters record lifetime earnings; RoundState owns spendable balances. */
class EconomyBehavior(ctx: MinigameContext) : GameBehavior("save-the-kweebecs-economy") {

    override val displayName = "Save the Kweebecs economy (coins)"

    companion object {
        /** Coins for a PvP kill inside the round — called by [KillCoinGate]. */
        fun awardKill(store: Store<EntityStore>, controllerRef: Ref<EntityStore>, killer: PlayerRef) =
            award(store, controllerRef, killer, WorldContract.STAT_KILLS, WorldContract.COINS_PER_KILL, "kill")

        /** Coins for rescuing a caged kweebec — called by [RescueGate]. */
        fun awardRescue(store: Store<EntityStore>, controllerRef: Ref<EntityStore>, rescuer: PlayerRef) =
            award(store, controllerRef, rescuer, WorldContract.STAT_RESCUES, WorldContract.COINS_PER_RESCUE, "rescue")

        /** Wallet + both stat counters + the player-facing award line. */
        private fun award(
            store: Store<EntityStore>,
            controllerRef: Ref<EntityStore>,
            player: PlayerRef,
            stat: String,
            coins: Int,
            verb: String,
        ) {
            val session = Rounds.get(store.externalData.world.name) ?: return
            if (session.controller != controllerRef) return
            session.state.earn(player.uuid, coins)
            Stats.addForPlayer(store, controllerRef, player, stat, 1)
            Stats.addForPlayer(store, controllerRef, player, WorldContract.STAT_COINS, coins)
            val teamColor = player.reference?.let { FxBehavior.teamColor(store, it) } ?: "#FFFFFF"
            player.sendMessage(Message.join(
                Message.raw("+$coins coins").color("#FFD54F").bold(true),
                Message.raw(" ($verb)").color(teamColor),
                Message.raw(". Balance: ${session.state.balance(player.uuid)}").color("#BDBDBD"),
            ))
        }
    }
}
