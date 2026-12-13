package gg.ginco.savethekweebecs

import com.hypixel.hytale.builtin.adventure.worldevents.WorldEventsPlugin
import com.hypixel.hytale.builtin.adventure.worldevents.WorldEventsWorldConfig
import com.hypixel.hytale.builtin.instances.config.InstanceWorldConfig
import com.hypixel.hytale.server.core.Message

class RoundBehavior : GameBehavior("save-the-kweebecs-round") {
    override val displayName = "Save the Kweebecs round timer"

    override fun onActivate(ctx: RoundContext) {
        InstanceWorldConfig.get(ctx.world.worldConfig)?.let(RoundEmptyCondition::install)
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
            checkTeams(ctx, session)
            if (session.state.result != null) {
                Rounds.publishResult(ctx.store, session)
                return@onEvent
            }
            if (e.new == Phase.Kind.PREPARING) {
                ctx.players().sendMessage(startsIn(ctx.phase.secondsLeft))
                return@onEvent
            }
            if (!session.state.start(WorldContract.ROUND_SECONDS)) {
                forceEnd(ctx)
                return@onEvent
            }
            tick(ctx, session, 0)
        }
        ctx.onEvent<PlayerJoinedRoundEvent> { e ->
            ctx.round.teamOf(e.player.uuid)?.let { Rounds.get(ctx.world.name)?.state?.teamJoined(it.name) }
            if (ctx.phase.kind == Phase.Kind.PREPARING) e.player.sendMessage(startsIn(ctx.phase.secondsLeft))
        }
        ctx.onEvent<PlayerLeftRoundEvent> {
            if (ctx.phase.kind != Phase.Kind.PREPARING && ctx.phase.kind != Phase.Kind.PLAYING) return@onEvent
            val session = Rounds.get(ctx.world.name) ?: return@onEvent
            checkTeams(ctx, session)
            Rounds.publishResult(ctx.store, session)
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
        val connected = ctx.players().all().mapNotNull { Rounds.team(ctx.store, it) }.toSet()
        session.state.forfeitIfEmpty(connected)
    }

    private companion object {
        /** WorldMapManager's built-in key for the death position markers on the map and compass. */
        const val DEATH_MARKER_PROVIDER = "death"
    }
}
