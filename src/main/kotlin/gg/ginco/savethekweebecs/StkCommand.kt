package gg.ginco.savethekweebecs

import com.hypixel.hytale.builtin.instances.config.InstanceWorldConfig
import com.hypixel.hytale.component.Ref
import com.hypixel.hytale.component.Store
import com.hypixel.hytale.server.core.Message
import com.hypixel.hytale.server.core.command.system.CommandContext
import com.hypixel.hytale.server.core.command.system.basecommands.AbstractCommandCollection
import com.hypixel.hytale.server.core.command.system.basecommands.AbstractPlayerCommand
import com.hypixel.hytale.server.core.universe.PlayerRef
import com.hypixel.hytale.server.core.universe.world.World
import com.hypixel.hytale.server.core.universe.world.storage.EntityStore
import kotlin.math.ceil

/** Admin and testing surface for rounds. GamesUI starts rounds in normal play. */
class StkCommand : AbstractCommandCollection("stk", "savethekweebecs.commands.stk.desc") {
    init {
        addSubCommand(Start())
        addSubCommand(End())
        addSubCommand(Status())
    }

    /** Starts a round with everyone in the sender's instance world, e.g. after `/instances spawn Canyon`. */
    private class Start : AbstractPlayerCommand("start", "savethekweebecs.commands.stk.start.desc") {
        override fun execute(context: CommandContext, store: Store<EntityStore>, player: Ref<EntityStore>, playerRef: PlayerRef, world: World) {
            val map = InstanceWorldConfig.get(world.worldConfig)?.instanceName
            if (map == null || map !in WorldContract.MAPS) {
                context.sendMessage(Message.raw("Run this inside a Save the Kweebecs map instance (${WorldContract.MAPS.joinToString()})."))
                return
            }
            val roster = world.playerRefs.filter { it.reference?.store === store }
            if (Round.start(world, map, roster) == null) context.sendMessage(Message.raw("A round is already running here."))
            else context.sendMessage(Message.raw("Started a round of $map with ${roster.size} players."))
        }
    }

    private class End : AbstractPlayerCommand("end", "savethekweebecs.commands.stk.end.desc") {
        override fun execute(context: CommandContext, store: Store<EntityStore>, player: Ref<EntityStore>, playerRef: PlayerRef, world: World) {
            val round = Round.of(world)
            if (round == null) {
                context.sendMessage(Message.raw("No round is running in this world."))
                return
            }
            round.end()
            context.sendMessage(Message.raw("Round ended."))
        }
    }

    private class Status : AbstractPlayerCommand("status", "savethekweebecs.commands.stk.status.desc") {
        override fun execute(context: CommandContext, store: Store<EntityStore>, player: Ref<EntityStore>, playerRef: PlayerRef, world: World) {
            val rounds = Round.all().toList()
            if (rounds.isEmpty()) {
                context.sendMessage(Message.raw("No rounds are running."))
                return
            }
            for (round in rounds) round.world.execute {
                if (!round.live) return@execute
                val connected = round.players().all().mapNotNull { Rounds.team(round.store, it) }.groupingBy { it }.eachCount()
                val teams = round.teams.joinToString(", ") { team ->
                    val members = round.memberIds().count { round.teamOf(it) === team }
                    "${team.name} ${connected[team.name] ?: 0}/$members"
                }
                val session = Rounds.get(round.world.name)
                val cages = session?.state?.let { " cages ${it.remaining()}/${it.snapshot().size}" } ?: ""
                val clock = when (round.phase.kind) {
                    Phase.Kind.PLAYING -> " ${session?.state?.secondsLeft() ?: 0}s left"
                    Phase.Kind.PREPARING, Phase.Kind.ENDING -> " ${ceil(round.phase.seconds).toInt()}s left"
                    Phase.Kind.WAITING -> ""
                }
                context.sendMessage(Message.raw("${round.map} in ${round.world.name}: ${round.phase.kind}$clock, $teams$cages"))
            }
        }
    }
}
