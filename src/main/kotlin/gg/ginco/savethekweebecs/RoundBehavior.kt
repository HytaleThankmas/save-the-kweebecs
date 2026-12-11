package gg.ginco.savethekweebecs

import com.hypixel.hytale.builtin.adventure.worldevents.WorldEventsPlugin
import com.hypixel.hytale.builtin.adventure.worldevents.WorldEventsWorldConfig
import com.hypixel.hytale.server.core.Message
import kotlin.math.ceil

class RoundBehavior : GameBehavior("save-the-kweebecs-round") {
    override val displayName = "Save the Kweebecs round timer"

    /** Teams that had a connected member at some point this round. */
    private val populatedTeams = HashSet<String>()

    override fun onActivate(ctx: RoundContext) {
        // The instance is discarded after the round, so the provider is never restored.
        ctx.world.worldMapManager.markerProviders.remove(DEATH_MARKER_PROVIDER)
        // World events include goblin breaches, which would spawn hostile goblins mid-round.
        val worldEvents = WorldEventsWorldConfig.getOrCreate(ctx.world.worldConfig)
        if (worldEvents.isEnableWorldEvents && WorldEventsPlugin.get() != null) {
            worldEvents.setEnableWorldEvents(false)
            WorldEventsPlugin.stopAllWorldEvents(ctx.world)
        }
        ctx.onEvent<PhaseChangedEvent> { e ->
            if (e.new != Phase.Kind.PLAYING && e.new != Phase.Kind.PREPARING) return@onEvent
            val session = Rounds.get(ctx.world.name)
            if (session == null) {
                forceEnd(ctx)
                return@onEvent
            }
            if (!session.state.isReady()) {
                forceEnd(ctx)
                return@onEvent
            }
            if (e.new == Phase.Kind.PREPARING) {
                ctx.players().sendMessage(startsIn(WorldContract.PREPARE_SECONDS))
                return@onEvent
            }
            if (!session.state.start(WorldContract.ROUND_SECONDS)) {
                forceEnd(ctx)
                return@onEvent
            }
            populatedTeams.clear()
            tick(ctx, session, 0)
        }
        ctx.onEvent<PlayerJoinedRoundEvent> { e ->
            if (ctx.phase.kind == Phase.Kind.PREPARING) e.player.sendMessage(startsIn(ceil(ctx.phase.seconds).toInt()))
        }
    }

    private fun startsIn(seconds: Int): Message = Message.raw("The round starts in $seconds seconds.")

    private fun forceEnd(ctx: RoundContext) {
        ctx.round.setPhase(Phase.ending(EndReason.FORCED, WorldContract.ENDING_SECONDS))
    }

    private fun tick(ctx: RoundContext, session: Rounds.Session, ticks: Int) {
        ctx.runLater(1L) {
            if (!Rounds.current(ctx.store, session) || ctx.phase.kind != Phase.Kind.PLAYING) return@runLater
            session.state.expire()
            if (!session.reported && session.state.result == RoundState.Result.TRORKS && !session.state.forfeited) {
                ctx.addStat("rounds_expired", 1)
            }
            if (ticks % 20 == 19) checkTeams(ctx, session)
            Rounds.publishResult(ctx.store, session)
            if (session.state.result == null) tick(ctx, session, ticks + 1)
        }
    }

    /** Forfeits the round once a team that had players has none connected. */
    private fun checkTeams(ctx: RoundContext, session: Rounds.Session) {
        val connected = HashMap<String, Int>()
        for (player in ctx.players().all()) {
            val team = Rounds.team(ctx.store, player) ?: continue
            connected.merge(team, 1, Int::plus)
        }
        val emptied = populatedTeams.filter { it !in connected }
        populatedTeams += connected.keys
        if (emptied.isEmpty()) return
        val winner = when {
            connected.isEmpty() -> RoundState.Result.ABANDONED
            WorldContract.TEAM_KWEEBEC in emptied -> RoundState.Result.TRORKS
            else -> RoundState.Result.KWEEBECS
        }
        session.state.forfeit(winner)
    }

    private companion object {
        /** WorldMapManager's built-in key for the death position markers on the map and compass. */
        const val DEATH_MARKER_PROVIDER = "death"
    }
}
