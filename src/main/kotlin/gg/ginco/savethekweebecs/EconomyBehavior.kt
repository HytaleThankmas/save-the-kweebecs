package gg.ginco.savethekweebecs

import com.hypixel.hytale.component.Store
import com.hypixel.hytale.server.core.Message
import com.hypixel.hytale.server.core.entity.entities.Player
import com.hypixel.hytale.server.core.universe.PlayerRef
import com.hypixel.hytale.server.core.universe.world.storage.EntityStore

/** Connected players still earn coins while waiting to respawn. */
class EconomyBehavior : GameBehavior("save-the-kweebecs-economy") {
    override val displayName = "Save the Kweebecs economy (coins)"

    override fun onActivate(ctx: RoundContext) {
        ctx.onEvent<PhaseChangedEvent> { e ->
            if (e.new != Phase.Kind.PLAYING) return@onEvent
            ctx.players().sendMessage(Message.raw(
                "Payday every ${Balance.PAYDAY_INTERVAL_SECONDS} seconds. The team earning fewer coins can get a bonus.",
            ).color("#FFD54F"))
        }
        ctx.onEvent<RoundSecondEvent> { e ->
            if (ctx.phase.kind != Phase.Kind.PLAYING) return@onEvent
            val session = Rounds.get(ctx.world.name) ?: return@onEvent
            if (session.round !== ctx.round || !session.economy.paydayDue(e.secondsLeft)) return@onEvent
            if (!Rounds.playing(ctx.store, session)) return@onEvent
            val (attackers, defenders) = connected(ctx.round).partition {
                ctx.round.teamOf(it)?.name == WorldContract.TEAM_KWEEBEC
            }
            session.economy.payThrough(e.secondsLeft, attackers, defenders)
        }
    }

    companion object {
        private fun connected(round: Round) = round.memberIds().filter { round.playerEntity(it) != null }

        /** KillCoinGate checks that the players are on opposing teams. */
        fun awardKill(store: Store<EntityStore>, round: Round, killer: PlayerRef) {
            val session = Rounds.get(store.externalData.world.name) ?: return
            if (session.round !== round) return
            session.economy.kill(killer.uuid)
            announce(store, session, killer, WorldContract.COINS_PER_KILL, "kill")
        }

        /** Pay for the rescue even if it ended the round. */
        fun awardRescue(store: Store<EntityStore>, round: Round, rescuer: PlayerRef) {
            val session = Rounds.get(store.externalData.world.name) ?: return
            if (session.round !== round) return
            // A connected teammate can temporarily lack a live entity during respawn.
            val teammates = round.world.playerRefs.filter {
                it.isValid && it.uuid != rescuer.uuid && round.teamOf(it.uuid)?.name == WorldContract.TEAM_KWEEBEC
            }
            session.economy.rescue(rescuer.uuid, teammates.map { it.uuid })
            announce(store, session, rescuer, WorldContract.COINS_PER_RESCUE, "rescue")
            for (teammate in teammates) {
                announce(store, session, teammate, WorldContract.COINS_PER_TEAMMATE_RESCUE, "teammate rescue")
            }
        }

        private fun announce(
            store: Store<EntityStore>,
            session: Rounds.Session,
            player: PlayerRef,
            coins: Int,
            verb: String,
        ) {
            val teamColor = player.reference?.let { FxBehavior.teamColor(store, it) } ?: "#FFFFFF"
            player.sendMessage(Message.join(
                Message.raw("+$coins coins").color("#FFD54F").bold(true),
                Message.raw(" ($verb)").color(teamColor),
                Message.raw(". Balance: ${session.state.balance(player.uuid)}").color("#BDBDBD"),
            ))
            val ref = player.reference?.takeIf { it.isValid && it.store === store } ?: return
            val page = store.getComponent(ref, Player.getComponentType())?.pageManager?.customPage
            if (page is ShopPage) page.refreshUI(ref, store)
        }
    }
}
