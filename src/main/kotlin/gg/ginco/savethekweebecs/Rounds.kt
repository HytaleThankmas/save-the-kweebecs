package gg.ginco.savethekweebecs

import com.hypixel.hytale.component.Ref
import com.hypixel.hytale.component.Store
import com.hypixel.hytale.server.core.Message
import com.hypixel.hytale.server.core.universe.world.storage.EntityStore
import gg.ginco.minigame.component.EndReason
import gg.ginco.minigame.component.InMinigame
import gg.ginco.minigame.component.Phase
import gg.ginco.minigame.component.TeamData
import gg.ginco.minigame.component.TeamRef
import gg.ginco.minigame.util.Phases
import gg.ginco.minigame.util.PlayerSet
import java.util.concurrent.ConcurrentHashMap

/** Registry is lookup only; all mutable match data belongs to a Session. */
object Rounds {
    class Session(val controller: Ref<EntityStore>, val state: RoundState = RoundState(), val defenders: String = WorldContract.TEAM_TRORK) {
        var reported = false
        var nextSpawn = 0
    }
    private val sessions = ConcurrentHashMap<String, Session>()
    fun get(world: String): Session? = sessions[world]
    fun create(world: String, controller: Ref<EntityStore>, defenders: String = WorldContract.TEAM_TRORK): Session = Session(controller, defenders = defenders).also {
        check(sessions.putIfAbsent(world, it) == null) { "Round already registered: $world" }
    }
    fun remove(world: String, controller: Ref<EntityStore>) {
        val session = get(world) ?: return
        if (session.controller == controller && sessions.remove(world, session)) session.state.close()
    }
    fun current(store: Store<EntityStore>, session: Session): Boolean =
        get(store.externalData.world.name) === session && session.controller.isValid
    fun playing(store: Store<EntityStore>, session: Session): Boolean = current(store, session) &&
        store.getComponent(session.controller, Phase.componentType)?.kind == Phase.Kind.PLAYING && session.state.playing()
    fun member(store: Store<EntityStore>, session: Session, actor: Ref<EntityStore>): Boolean =
        actor.isValid && actor.store === store && current(store, session) &&
            store.getComponent(actor, InMinigame.componentType)?.controllerRef == session.controller
    fun team(store: Store<EntityStore>, actor: Ref<EntityStore>): String? {
        if (!actor.isValid || actor.store !== store) return null
        val ref = store.getComponent(actor, TeamRef.componentType)?.teamRef?.takeIf { it.isValid } ?: return null
        return store.getComponent(ref, TeamData.componentType)?.name
    }
    fun publishResult(store: Store<EntityStore>, session: Session) {
        val result = session.state.result ?: return
        if (!current(store, session) || session.reported ||
            store.getComponent(session.controller, Phase.componentType)?.kind != Phase.Kind.PLAYING) return
        session.reported = true
        // HudBehavior reads the winner from the reason, so forfeits reuse the objective reasons.
        val reason = when (result) {
            RoundState.Result.KWEEBECS -> EndReason.WIN_CONDITION
            RoundState.Result.TRORKS -> EndReason.TIMEOUT
            RoundState.Result.ABANDONED -> EndReason.ALL_LEFT
        }
        // Commit the result before optional player-facing work.
        Phases.set(store, session.controller, Phase.ending(reason, WorldContract.ENDING_SECONDS.toFloat()))
        val forfeited = session.state.forfeited
        PlayerSet(store, session.controller).sendMessage(Message.raw(when (result) {
            RoundState.Result.KWEEBECS ->
                if (forfeited) "The ${session.defenders} team is empty, so the Kweebecs win!"
                else "Every kweebec is rescued — Kweebecs win!"
            RoundState.Result.TRORKS ->
                if (forfeited) "The Kweebecs team is empty, so the ${session.defenders} win!"
                else "Time is up with kweebecs still caged — ${session.defenders} win!"
            RoundState.Result.ABANDONED -> "Every player has left, so the round is over."
        }))
    }
}
