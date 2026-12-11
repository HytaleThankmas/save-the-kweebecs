package gg.ginco.savethekweebecs

import gg.ginco.minigame.behavior.GameBehavior
import gg.ginco.minigame.behavior.MinigameContext
import gg.ginco.minigame.component.EndReason
import gg.ginco.minigame.component.Phase
import gg.ginco.minigame.event.PhaseChangedEvent
import gg.ginco.minigame.util.Phases

class RoundBehavior(ctx: MinigameContext) : GameBehavior("save-the-kweebecs-round") {
    override val displayName = "Save the Kweebecs round timer"
    override fun onActivate(ctx: MinigameContext) {
        ctx.onEvent<PhaseChangedEvent> { e ->
            if (e.instance != ctx.controllerRef) return@onEvent
            if (e.new != Phase.Kind.PLAYING && e.new != Phase.Kind.COUNTDOWN) return@onEvent
            val session = Rounds.get(ctx.world.name)
            if (session == null) {
                Phases.set(ctx.store, ctx.controllerRef, Phase.ending(EndReason.FORCED))
                return@onEvent
            }
            if (!session.state.isReady()) {
                Phases.set(ctx.store, ctx.controllerRef, Phase.ending(EndReason.FORCED))
                return@onEvent
            }
            if (e.new == Phase.Kind.COUNTDOWN) return@onEvent
            if (!session.state.start(WorldContract.ROUND_SECONDS)) {
                Phases.set(ctx.store, ctx.controllerRef, Phase.ending(EndReason.FORCED))
                return@onEvent
            }
            tick(ctx, session)
        }
    }
    private fun tick(ctx: MinigameContext, session: Rounds.Session) {
        ctx.runLater(1L) {
            if (!Rounds.current(ctx.store, session) ||
                ctx.store.getComponent(ctx.controllerRef, Phase.componentType)?.kind != Phase.Kind.PLAYING) return@runLater
            session.state.expire()
            if (!session.reported && session.state.result == RoundState.Result.TRORKS) ctx.addStat("rounds_expired", 1)
            Rounds.publishResult(ctx.store, session)
            if (session.state.result == null) tick(ctx, session)
        }
    }
}
