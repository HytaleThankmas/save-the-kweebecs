package gg.ginco.savethekweebecs

import com.hypixel.hytale.component.Store
import com.hypixel.hytale.server.core.Message
import com.hypixel.hytale.server.core.universe.PlayerRef
import com.hypixel.hytale.server.core.universe.world.storage.EntityStore
import java.util.UUID
import kotlin.math.floor

/**
 * Round stats record earnings, while RoundState owns spendable balances. Defenders
 * are paid on a timer ([Balance]); their HUD shows each payday instead of a chat line.
 */
class EconomyBehavior : GameBehavior("save-the-kweebecs-economy") {

    override val displayName = "Save the Kweebecs economy (coins)"

    /** Fractional coins owed to each defender, starting at half a coin so paydays round to nearest. */
    private val carry = HashMap<UUID, Double>()

    override fun onActivate(ctx: RoundContext) {
        ctx.onEvent<PhaseChangedEvent> { e ->
            if (e.new != Phase.Kind.PLAYING) return@onEvent
            val session = Rounds.get(ctx.world.name) ?: return@onEvent
            val notice = Message.raw(
                "Guarding pays: you earn coins every ${Balance.DEFENDER_INCOME_INTERVAL_SECONDS} seconds until the round ends.",
            ).color("#FFD54F")
            for (player in ctx.players().all()) {
                if (Rounds.team(ctx.store, player) != session.defenders) continue
                ctx.store.getComponent(player, PlayerRef.getComponentType())?.sendMessage(notice)
            }
            payLater(ctx)
        }
    }

    // runLater drops the task once the behavior is deactivated, ending the loop.
    private fun payLater(ctx: RoundContext) {
        ctx.runLater(Balance.DEFENDER_INCOME_INTERVAL_SECONDS * 20L) {
            if (ctx.phase.kind != Phase.Kind.PLAYING) return@runLater
            payDefenders(ctx)
            payLater(ctx)
        }
    }

    private fun payDefenders(ctx: RoundContext) {
        val session = Rounds.get(ctx.world.name) ?: return
        if (!Rounds.playing(ctx.store, session)) return
        val members = ctx.players().all()
        val attackers = members.count { Rounds.team(ctx.store, it) == WorldContract.TEAM_KWEEBEC }
        val share = Balance.defenderIncomePerPayday(session.state.snapshot().size, attackers)
        for (player in members) {
            if (Rounds.team(ctx.store, player) != session.defenders) continue
            val playerRef = ctx.store.getComponent(player, PlayerRef.getComponentType()) ?: continue
            val owed = (carry[playerRef.uuid] ?: 0.5) + share
            val coins = floor(owed).toInt()
            carry[playerRef.uuid] = owed - coins
            if (coins > 0) credit(ctx.store, ctx.round, playerRef, coins)
        }
    }

    companion object {
        /** Coins for a PvP kill inside the round — called by [KillCoinGate]. */
        fun awardKill(store: Store<EntityStore>, round: Round, killer: PlayerRef) =
            award(store, round, killer, WorldContract.STAT_KILLS, WorldContract.COINS_PER_KILL, "kill")

        /** Coins for rescuing a caged kweebec — called by [RescueGate]. */
        fun awardRescue(store: Store<EntityStore>, round: Round, rescuer: PlayerRef) =
            award(store, round, rescuer, WorldContract.STAT_RESCUES, WorldContract.COINS_PER_RESCUE, "rescue")

        /** Wallet + both stat counters + the player-facing award line. */
        private fun award(
            store: Store<EntityStore>,
            round: Round,
            player: PlayerRef,
            stat: String,
            coins: Int,
            verb: String,
        ) {
            val session = credit(store, round, player, coins) ?: return
            round.stats.addForPlayer(player.uuid, stat, 1)
            val teamColor = player.reference?.let { FxBehavior.teamColor(store, it) } ?: "#FFFFFF"
            player.sendMessage(Message.join(
                Message.raw("+$coins coins").color("#FFD54F").bold(true),
                Message.raw(" ($verb)").color(teamColor),
                Message.raw(". Balance: ${session.state.balance(player.uuid)}").color("#BDBDBD"),
            ))
        }

        /** Wallet + the coin ledger, without a chat line. Null when [round] is not the world's live round. */
        private fun credit(store: Store<EntityStore>, round: Round, player: PlayerRef, coins: Int): Rounds.Session? {
            val session = Rounds.get(store.externalData.world.name) ?: return null
            if (session.round !== round) return null
            session.state.earn(player.uuid, coins)
            round.stats.addForPlayer(player.uuid, WorldContract.STAT_COINS, coins)
            return session
        }
    }
}
