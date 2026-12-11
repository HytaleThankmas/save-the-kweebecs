package gg.ginco.savethekweebecs

import com.hypixel.hytale.server.core.Message
import gg.ginco.minigame.behavior.GameBehavior
import gg.ginco.minigame.behavior.MinigameContext
import gg.ginco.minigame.command.MinigameCommand
import gg.ginco.minigame.component.ControllerComponent
import gg.ginco.minigame.component.EndReason
import gg.ginco.minigame.component.Phase
import gg.ginco.minigame.event.PhaseChangedEvent
import gg.ginco.minigame.event.PlayerJoinedInstanceEvent
import gg.ginco.minigame.util.Phases
import kotlin.math.ceil

class RoundBehavior(ctx: MinigameContext) : GameBehavior("save-the-kweebecs-round") {
    override val displayName = "Save the Kweebecs round timer"

    private var countdownRun = 0
    /** Teams that had a connected member at some point this round. */
    private val populatedTeams = HashSet<String>()

    override fun onActivate(ctx: MinigameContext) {
        ctx.onEvent<PhaseChangedEvent> { e ->
            if (e.instance != ctx.controllerRef) return@onEvent
            if (e.new != Phase.Kind.PLAYING && e.new != Phase.Kind.COUNTDOWN) return@onEvent
            val session = Rounds.get(ctx.world.name)
            if (session == null) {
                forceEnd(ctx)
                return@onEvent
            }
            if (!session.state.isReady()) {
                forceEnd(ctx)
                return@onEvent
            }
            if (e.new == Phase.Kind.COUNTDOWN) {
                startCountdown(ctx)
                return@onEvent
            }
            if (!session.state.start(WorldContract.ROUND_SECONDS)) {
                forceEnd(ctx)
                return@onEvent
            }
            populatedTeams.clear()
            tick(ctx, session, 0)
        }
        // Queued players arrive after the framework's start notice, which states its own default length.
        ctx.onEvent<PlayerJoinedInstanceEvent> { e ->
            if (e.instance != ctx.controllerRef) return@onEvent
            val phase = ctx.store.getComponent(ctx.controllerRef, Phase.componentType) ?: return@onEvent
            if (phase.kind == Phase.Kind.COUNTDOWN) e.player.sendMessage(startsIn(ceil(phase.seconds).toInt()))
        }
    }

    private fun startsIn(seconds: Int): Message = Message.raw("The round starts in $seconds seconds.")

    private fun forceEnd(ctx: MinigameContext) {
        Phases.set(ctx.store, ctx.controllerRef, Phase.ending(EndReason.FORCED, WorldContract.ENDING_SECONDS.toFloat()))
    }

    private fun startCountdown(ctx: MinigameContext) {
        val phase = ctx.store.getComponent(ctx.controllerRef, Phase.componentType) ?: return
        // Only the framework default is replaced, so `/minigame start --seconds=N` keeps its length.
        // A same-kind Phases.set dispatches no PhaseChangedEvent, so this does not re-enter the listener.
        if (phase.seconds == MinigameCommand.DEFAULT_COUNTDOWN_SECONDS.toFloat()) {
            Phases.set(ctx.store, ctx.controllerRef, Phase.countdown(WorldContract.COUNTDOWN_SECONDS.toFloat()))
            // Deferred so it lands after the framework's own start notice.
            ctx.world.execute { ctx.players().sendMessage(startsIn(WorldContract.COUNTDOWN_SECONDS)) }
        }
        val min = ctx.store.getComponent(ctx.controllerRef, ControllerComponent.componentType)?.minPlayers ?: 0
        // A force start below the floor is honoured rather than cancelled on the first check.
        val floor = if (MinigameCommand.headcount(ctx.store, ctx.controllerRef) >= min) min else 0
        watchCountdown(ctx, ++countdownRun, floor)
    }

    private fun watchCountdown(ctx: MinigameContext, run: Int, floor: Int) {
        ctx.runLater(20L) {
            if (run != countdownRun || !ctx.controllerRef.isValid ||
                ctx.store.getComponent(ctx.controllerRef, Phase.componentType)?.kind != Phase.Kind.COUNTDOWN) return@runLater
            if (MinigameCommand.headcount(ctx.store, ctx.controllerRef) < floor) {
                Phases.set(ctx.store, ctx.controllerRef, Phase.waiting())
                ctx.players().sendMessage(Message.raw("Not enough players to start. The countdown was cancelled."))
                return@runLater
            }
            watchCountdown(ctx, run, floor)
        }
    }

    private fun tick(ctx: MinigameContext, session: Rounds.Session, ticks: Int) {
        ctx.runLater(1L) {
            if (!Rounds.current(ctx.store, session) ||
                ctx.store.getComponent(ctx.controllerRef, Phase.componentType)?.kind != Phase.Kind.PLAYING) return@runLater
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
    private fun checkTeams(ctx: MinigameContext, session: Rounds.Session) {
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
}
