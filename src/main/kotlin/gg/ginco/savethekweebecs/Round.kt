package gg.ginco.savethekweebecs

import com.hypixel.hytale.builtin.instances.InstancesPlugin
import com.hypixel.hytale.component.Ref
import com.hypixel.hytale.component.Store
import com.hypixel.hytale.logger.HytaleLogger
import com.hypixel.hytale.server.core.Message
import com.hypixel.hytale.server.core.universe.PlayerRef
import com.hypixel.hytale.server.core.universe.Universe
import com.hypixel.hytale.server.core.universe.world.World
import com.hypixel.hytale.server.core.universe.world.storage.EntityStore
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap

/**
 * One Save the Kweebecs round, owning one instance world from start to teardown: phases,
 * team membership, behaviors, listeners and timers. Everything but [live] and the registry
 * belongs to the world thread.
 *
 * Membership is by uuid and outlives disconnects, so a returning player rejoins their team.
 */
class Round private constructor(val world: World, val map: String) {

    class TeamData(var name: String, var color: Int)

    val defenders = MapFactions.defendersFor(map)
    val teams = listOf(
        TeamData(WorldContract.TEAM_KWEEBEC, 0x7CB342),
        TeamData(defenders.faction.team, defenders.faction.color),
    )
    val store: Store<EntityStore> get() = world.entityStore.store
    val stats = RoundStats()
    var phase: Phase = Phase.waiting()
        private set

    @Volatile
    var live = true
        private set

    private val members = LinkedHashMap<UUID, TeamData>()
    private val voiceTeams = ConcurrentHashMap<UUID, TeamData>()
    private val joined = HashMap<UUID, Ref<EntityStore>>()
    private val listeners = HashMap<Class<*>, MutableList<(Any) -> Unit>>()
    private val queued = ArrayDeque<RoundEvent>()
    private var dispatching = false
    private val active = mutableListOf<GameBehavior>()
    private val ctx = RoundContext(this)
    private var lastGameSecond = WorldContract.ROUND_SECONDS

    fun memberIds(): List<UUID> = members.keys.toList()
    fun teamOf(uuid: UUID): TeamData? = members[uuid]

    /** [teamOf] for threads other than the world's, such as voice. */
    fun voiceTeamOf(uuid: UUID): TeamData? = voiceTeams[uuid]
    fun team(name: String): TeamData? = teams.firstOrNull { it.name == name }
    fun players(): PlayerSet = PlayerSet(this)

    fun playerEntity(uuid: UUID): Ref<EntityStore>? =
        Universe.get().getPlayer(uuid)?.reference?.takeIf { it.isValid && it.store === store }

    fun <E : RoundEvent> listen(type: Class<E>, handler: (E) -> Unit) {
        check(live) { "Round already ended" }
        @Suppress("UNCHECKED_CAST")
        listeners.getOrPut(type) { mutableListOf() }.add(handler as (Any) -> Unit)
    }

    /** Countdown steps update the display without repeating phase entry work. */
    fun setPhase(next: Phase) {
        if (!live) return
        val old = phase
        phase = next
        if (old.kind != next.kind) dispatch(PhaseChangedEvent(this, old.kind, next.kind))
        // A forfeit during phase entry may already have ended the round.
        if (phase === next && next.kind == Phase.Kind.PREPARING) dispatch(RoundSecondEvent(next.secondsLeft))
    }

    /** Ends the round early: a running round gets its ending screen, an ending one closes now. */
    fun end() {
        if (phase.kind == Phase.Kind.ENDING) finish()
        else setPhase(Phase.ending(EndReason.FORCED, WorldContract.ENDING_SECONDS))
    }

    /** Joins [ref] once per entity. New players take the team with fewer members in the world. */
    fun join(ref: Ref<EntityStore>, player: PlayerRef) {
        if (!live || !ref.isValid || ref.store !== store || joined[player.uuid] == ref) return
        voiceTeams[player.uuid] = members.getOrPut(player.uuid) { smallerTeam(connected()) }
        joined[player.uuid] = ref
        dispatch(PlayerJoinedRoundEvent(player, ref, this))
        TeamRespawnController().respawnPlayer(world, ref, store).exceptionally { failure ->
            LOGGER.atSevere().withCause(failure).log("Could not place %s at a team spawn", player.username)
            null
        }
    }

    fun onReady(ref: Ref<EntityStore>) {
        join(ref, store.getComponent(ref, PlayerRef.getComponentType()) ?: return)
    }

    fun left(uuid: UUID, username: String) {
        if (!live || playerEntity(uuid) != null || joined.remove(uuid) == null) return
        dispatch(PlayerLeftRoundEvent(uuid, username, this))
    }

    /** Tears the round down and sends everyone in the world back through the instance's return point. */
    fun finish() {
        if (!live) return
        deactivate()
        for (player in world.playerRefs) {
            val ref = player.reference?.takeIf { it.store === store } ?: continue
            try {
                InstancesPlugin.exitInstance(ref, store)
            } catch (failure: Exception) {
                LOGGER.atWarning().withCause(failure).log("Could not send %s home from %s", player.username, world.name)
            }
        }
        InstancesPlugin.safeRemoveInstance(world)
    }

    /** Drops a round whose world is going away, without touching the world. */
    fun abandon() {
        if (!live) return
        close()
        Rounds.remove(world.name, this)
    }

    private fun begin(roster: List<PlayerRef>, parties: List<List<UUID>>) {
        try {
            for (behavior in behaviors()) {
                behavior.onActivate(ctx)
                active += behavior
            }
        } catch (failure: Throwable) {
            LOGGER.atSevere().withCause(failure).log("Round in %s could not start", world.name)
            val notice = Message.raw("This map is not set up for Save the Kweebecs, so the round was cancelled.")
            for (player in world.playerRefs) player.sendMessage(notice)
            finish()
            return
        }
        val split = TeamSplit.split(roster.map { it.uuid }.filter { it !in members }, parties)
        split.forEachIndexed { index, uuids ->
            uuids.forEach {
                members[it] = teams[index]
                voiceTeams[it] = teams[index]
            }
        }
        // Record players already here, even if they disconnect before the queued join.
        val state = Rounds.get(world.name)?.state
        for (player in roster) {
            val ref = player.reference ?: continue
            if (ref.isValid && ref.store === store) members[player.uuid]?.let { state?.teamJoined(it.name) }
        }
        // Join on the world thread. The clock waits for asynchronous cage loading.
        world.execute {
            if (!live) return@execute
            for (player in roster + world.playerRefs.filter { it.uuid !in members }) {
                val ref = player.reference ?: continue
                join(ref, player)
            }
            clock()
        }
    }

    private fun clock() {
        // Schedule only after the previous number and its sound were sent on the world thread.
        val step = phase
        ctx.runLater(step.clockDelayTicks) {
            if (phase !== step) return@runLater clock()
            if (step.kind == Phase.Kind.ENDING && step.expired) finish()
            else if (step.holdsPlayersAtSpawn) {
                val state = Rounds.get(world.name)?.state
                if (state == null) end() else step.advance(state)?.let(::setPhase)
            } else if (step.kind == Phase.Kind.PLAYING) {
                // Follow the match deadline instead of accumulating drift on a separate HUD timer.
                val seconds = Rounds.get(world.name)?.state?.secondsLeft() ?: 0
                if (seconds in 1 until lastGameSecond) {
                    lastGameSecond = seconds
                    dispatch(RoundSecondEvent(seconds))
                }
            }
            if (live) clock()
        }
    }

    private fun connected(): Map<TeamData, Int> =
        players().all().mapNotNull { ref -> store.getComponent(ref, PlayerRef.getComponentType())?.uuid?.let(members::get) }
            .groupingBy { it }.eachCount()

    private fun smallerTeam(counts: Map<TeamData, Int>): TeamData {
        val fewest = teams.minOf { counts[it] ?: 0 }
        return teams.filter { (counts[it] ?: 0) == fewest }.random()
    }

    private fun dispatch(event: RoundEvent) {
        queued.addLast(event)
        if (dispatching) return
        dispatching = true
        try {
            while (live) {
                val next = queued.removeFirstOrNull() ?: break
                for (handler in listeners[next.javaClass].orEmpty().toList()) {
                    try {
                        handler(next)
                    } catch (failure: Exception) {
                        LOGGER.atSevere().withCause(failure).log("Round listener failed on %s", next.javaClass.simpleName)
                    }
                }
            }
        } finally {
            dispatching = false
            queued.clear()
        }
    }

    private fun deactivate() {
        for (behavior in active.asReversed()) {
            try {
                behavior.onDeactivate(ctx)
            } catch (failure: Exception) {
                LOGGER.atSevere().withCause(failure).log("Deactivating %s failed", behavior.id)
            }
        }
        active.clear()
        // Cage activation can fail after registration but before joining the active list.
        Rounds.remove(world.name, this)
        close()
    }

    private fun close() {
        live = false
        listeners.clear()
        rounds.remove(world.name, this)
    }

    companion object {
        private val LOGGER = HytaleLogger.forEnclosingClass()
        private val rounds = ConcurrentHashMap<String, Round>()

        fun of(world: World): Round? = rounds[world.name]
        fun of(store: Store<EntityStore>): Round? = rounds[store.externalData.world.name]
        fun all(): Collection<Round> = rounds.values

        /**
         * Starts a round in [world] with [roster], keeping each of [parties] on one team where the sizes allow.
         * World thread. Null when one is already running.
         */
        fun start(world: World, map: String, roster: List<PlayerRef>, parties: List<List<UUID>> = emptyList()): Round? {
            val round = Round(world, map)
            if (rounds.putIfAbsent(world.name, round) != null) return null
            LOGGER.atInfo().log("Starting a round of %s in %s with %d players", map, world.name, roster.size)
            round.begin(roster, parties)
            return round
        }

        private fun behaviors(): List<GameBehavior> = listOf(
            CageBehavior(), EconomyBehavior(), RoundBehavior(), KitBehavior(), RespawnBehavior(),
            NameplateBehavior(), HudBehavior(), AppearanceBehavior(), FxBehavior(),
        )
    }
}
