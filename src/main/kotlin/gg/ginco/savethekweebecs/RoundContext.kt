package gg.ginco.savethekweebecs

import com.hypixel.hytale.component.Ref
import com.hypixel.hytale.component.Store
import com.hypixel.hytale.server.core.HytaleServer
import com.hypixel.hytale.server.core.Message
import com.hypixel.hytale.server.core.universe.PlayerRef
import com.hypixel.hytale.server.core.universe.world.World
import com.hypixel.hytale.server.core.universe.world.storage.EntityStore
import java.util.UUID
import java.util.concurrent.TimeUnit

/** One slice of round logic. Activated when its round starts, deactivated once when it ends. */
abstract class GameBehavior(val id: String) {
    open val displayName: String get() = id
    open fun onActivate(ctx: RoundContext) {}
    open fun onDeactivate(ctx: RoundContext) {}
    override fun toString(): String = "GameBehavior($id)"
}

/** Events a round dispatches to its own behaviors, on its world thread. */
sealed interface RoundEvent

class PhaseChangedEvent(val round: Round, val old: Phase.Kind, val new: Phase.Kind) : RoundEvent

/** A new number for the start countdown or the live game clock. */
class RoundSecondEvent(val secondsLeft: Int) : RoundEvent

/** A member's entity entered the round world: first arrival, late arrival or reconnect. */
class PlayerJoinedRoundEvent(val player: PlayerRef, val playerEntity: Ref<EntityStore>, val round: Round) : RoundEvent

/** A member's entity left the round world. The entity is gone; [RoundExit] already cleaned it. */
class PlayerLeftRoundEvent(val uuid: UUID, val username: String, val round: Round) : RoundEvent

/** The members of a round whose entities are in its world. World thread. */
class PlayerSet(private val round: Round) {
    fun all(): List<Ref<EntityStore>> = round.memberIds().mapNotNull { round.playerEntity(it) }

    fun sendMessage(message: Message) {
        for (ref in all()) round.store.getComponent(ref, PlayerRef.getComponentType())?.sendMessage(message)
    }
}

/** Per-round counters: instance-wide totals and per-player totals. World thread. */
class RoundStats {
    private val totals = HashMap<String, Int>()
    private val players = HashMap<UUID, HashMap<String, Int>>()

    fun add(stat: String, by: Int = 1) {
        totals.merge(stat, by, Int::plus)
    }

    fun addForPlayer(uuid: UUID, stat: String, by: Int = 1) {
        players.getOrPut(uuid) { HashMap() }.merge(stat, by, Int::plus)
        add(stat, by)
    }

    fun total(stat: String): Int = totals[stat] ?: 0
    fun playerTotal(uuid: UUID, stat: String): Int = players[uuid]?.get(stat) ?: 0
}

/**
 * What a behavior works through: the round's world and store, its members, its event bus and
 * its scheduler. Listeners and scheduled tasks die with the round.
 */
class RoundContext internal constructor(val round: Round) {
    val world: World get() = round.world
    val store: Store<EntityStore> get() = round.store
    val phase: Phase get() = round.phase

    fun players(): PlayerSet = PlayerSet(round)
    fun playerEntity(uuid: UUID): Ref<EntityStore>? = round.playerEntity(uuid)

    inline fun <reified E : RoundEvent> onEvent(noinline handler: (E) -> Unit) = round.listen(E::class.java, handler)

    /** Runs [body] on the world thread after [ticks] (50 ms each), unless the round has ended by then. */
    fun runLater(ticks: Long, body: () -> Unit) {
        HytaleServer.get().taskRegistry.schedule({
            if (round.live) world.execute { if (round.live) body() }
        }, ticks * 50L, TimeUnit.MILLISECONDS)
    }

    fun regions(type: String): List<Regions.RegionInfo> = Regions.regionsOf(world, type)

    fun addStat(stat: String, by: Int = 1) = round.stats.add(stat, by)
}
