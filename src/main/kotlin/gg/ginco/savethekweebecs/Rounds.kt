package gg.ginco.savethekweebecs

import com.hypixel.hytale.component.Ref
import com.hypixel.hytale.component.Store
import com.hypixel.hytale.server.core.Message
import com.hypixel.hytale.server.core.entity.UUIDComponent
import com.hypixel.hytale.server.core.universe.world.storage.EntityStore
import java.util.concurrent.ConcurrentHashMap

/** Registry is lookup only; all mutable match data belongs to a Session. */
object Rounds {
    class Session(val round: Round, val defenders: String, private val cages: List<Regions.RegionInfo>) {
        val state = RoundState()
        val economy = RoundEconomy(state, round.stats)
        fun cageAt(x: Int, y: Int, z: Int) = cages.firstOrNull { it.containsBlockCenter(x, y, z) }
        var reported = false
        var nextSpawn = 0
    }
    private val sessions = ConcurrentHashMap<String, Session>()
    fun get(world: String): Session? = sessions[world]
    fun create(world: String, round: Round, defenders: String, cages: List<Regions.RegionInfo>): Session = Session(round, defenders, cages).also {
        check(sessions.putIfAbsent(world, it) == null) { "Round already registered: $world" }
    }
    fun remove(world: String, round: Round) {
        val session = get(world) ?: return
        if (session.round === round && sessions.remove(world, session)) session.state.close()
    }
    fun current(store: Store<EntityStore>, session: Session): Boolean =
        get(store.externalData.world.name) === session && session.round.live
    fun playing(store: Store<EntityStore>, session: Session): Boolean = current(store, session) &&
        session.round.phase.kind == Phase.Kind.PLAYING && session.state.playing()
    fun member(store: Store<EntityStore>, session: Session, actor: Ref<EntityStore>): Boolean =
        actor.isValid && actor.store === store && current(store, session) &&
            uuidOf(store, actor)?.let(session.round::teamOf) != null
    fun team(store: Store<EntityStore>, actor: Ref<EntityStore>): String? = teamData(store, actor)?.name
    fun teamData(store: Store<EntityStore>, actor: Ref<EntityStore>): Round.TeamData? {
        if (!actor.isValid || actor.store !== store) return null
        return uuidOf(store, actor)?.let { Round.of(store)?.teamOf(it) }
    }
    private fun uuidOf(store: Store<EntityStore>, actor: Ref<EntityStore>) =
        store.getComponent(actor, UUIDComponent.getComponentType())?.uuid
    fun publishResult(store: Store<EntityStore>, session: Session) {
        val result = session.state.result ?: return
        if (!current(store, session) || session.reported) return
        val phase = session.round.phase.kind
        val countdownForfeit = phase == Phase.Kind.PREPARING && session.state.forfeited
        if (phase != Phase.Kind.PLAYING && !countdownForfeit) return
        session.reported = true
        // HudBehavior reads the winner from the reason, so forfeits reuse the objective reasons.
        val reason = when (result) {
            RoundState.Result.KWEEBECS -> EndReason.WIN_CONDITION
            RoundState.Result.TRORKS -> EndReason.TIMEOUT
            RoundState.Result.ABANDONED -> EndReason.ALL_LEFT
        }
        // Commit the result before optional player-facing work.
        session.round.setPhase(Phase.ending(reason, WorldContract.ENDING_SECONDS))
        val forfeited = session.state.forfeited
        session.round.players().sendMessage(Message.raw(when (result) {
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
