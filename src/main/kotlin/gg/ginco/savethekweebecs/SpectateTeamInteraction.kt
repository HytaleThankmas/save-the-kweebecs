package gg.ginco.savethekweebecs

import com.hypixel.hytale.codec.KeyedCodec
import com.hypixel.hytale.codec.builder.BuilderCodec
import com.hypixel.hytale.codec.codecs.EnumCodec
import com.hypixel.hytale.component.Ref
import com.hypixel.hytale.component.Store
import com.hypixel.hytale.protocol.InteractionType
import com.hypixel.hytale.protocol.WaitForDataFrom
import com.hypixel.hytale.server.core.entity.InteractionContext
import com.hypixel.hytale.server.core.entity.UUIDComponent
import com.hypixel.hytale.server.core.modules.entity.component.Spectating
import com.hypixel.hytale.server.core.modules.entity.component.TransformComponent
import com.hypixel.hytale.server.core.modules.entity.damage.DeathComponent
import com.hypixel.hytale.server.core.modules.interaction.interaction.CooldownHandler
import com.hypixel.hytale.server.core.modules.interaction.interaction.config.SimpleInstantInteraction
import com.hypixel.hytale.server.core.universe.world.storage.EntityStore

/** Spectator camera control of [WorldContract.DEATH_GAME_MODE_TYPE]: steps the follow camera through living teammates. */
class SpectateTeamInteraction : SimpleInstantInteraction() {
    enum class Action { Prev, Next }

    companion object {
        @JvmField val CODEC: BuilderCodec<SpectateTeamInteraction> = BuilderCodec.builder(
            SpectateTeamInteraction::class.java, ::SpectateTeamInteraction, SimpleInstantInteraction.CODEC)
            .appendInherited(KeyedCodec("Action", EnumCodec(Action::class.java)),
                { interaction, action -> interaction.action = action },
                { interaction -> interaction.action },
                { interaction, parent -> interaction.action = parent.action })
            .add()
            .build()
    }

    private var action: Action? = null

    override fun getWaitForDataFrom(): WaitForDataFrom = WaitForDataFrom.Server
    override fun simulateFirstRun(type: InteractionType, context: InteractionContext, cooldown: CooldownHandler) {}
    override fun firstRun(type: InteractionType, context: InteractionContext, cooldown: CooldownHandler) {
        val step = when (action) {
            Action.Next -> 1
            Action.Prev -> -1
            null -> return
        }
        val ref = context.entity
        val store = ref.store
        store.externalData.world.execute {
            if (!ref.isValid) return@execute
            val spectating = store.getComponent(ref, Spectating.getComponentType()) ?: return@execute
            val targets = TeamSpectate.targets(store, ref)
            if (targets.isEmpty()) return@execute
            val current = TeamSpectate.indexOf(store, targets, spectating.targetRef)
            val start = if (current >= 0) current else if (step > 0) -1 else targets.size
            val next = Math.floorMod(start + step, targets.size)
            if (next != current) store.putComponent(ref, Spectating.getComponentType(), Spectating(targets[next]))
        }
    }
}

/** Follow camera targets of a spectating member: their living teammates in the round world. World thread. */
object TeamSpectate {

    /** Living, non-spectating teammates of [spectator] in a stable UUID order. */
    fun targets(store: Store<EntityStore>, spectator: Ref<EntityStore>): List<Ref<EntityStore>> {
        val round = Round.of(store) ?: return emptyList()
        val team = Rounds.teamData(store, spectator) ?: return emptyList()
        return round.memberIds().filter { round.teamOf(it) === team }.sorted()
            .mapNotNull(round::playerEntity)
            .filter { ref ->
                val archetype = store.getArchetype(ref)
                !archetype.contains(DeathComponent.getComponentType()) && !archetype.contains(Spectating.getComponentType())
            }
    }

    fun indexOf(store: Store<EntityStore>, targets: List<Ref<EntityStore>>, target: Ref<EntityStore>?): Int {
        if (target == null || !target.isValid || target.store !== store) return -1
        val uuid = uuidOf(store, target) ?: return -1
        return targets.indexOfFirst { uuidOf(store, it) == uuid }
    }

    /**
     * Keeps [spectator] watching a living teammate: a missing or foreign target is replaced by the
     * nearest living teammate, or by free cam when none is alive.
     */
    fun enforce(store: Store<EntityStore>, spectator: Ref<EntityStore>) {
        val spectating = store.getComponent(spectator, Spectating.getComponentType()) ?: return
        val targets = targets(store, spectator)
        val current = spectating.targetRef
        if (indexOf(store, targets, current) >= 0) return
        val nearest = nearest(store, spectator, targets)
        when {
            nearest != null -> store.putComponent(spectator, Spectating.getComponentType(), Spectating(nearest))
            current != null -> store.putComponent(spectator, Spectating.getComponentType(), Spectating())
        }
    }

    private fun nearest(store: Store<EntityStore>, from: Ref<EntityStore>, targets: List<Ref<EntityStore>>): Ref<EntityStore>? {
        val origin = store.getComponent(from, TransformComponent.getComponentType())?.position ?: return targets.firstOrNull()
        return targets.minByOrNull {
            store.getComponent(it, TransformComponent.getComponentType())?.position?.distanceSquared(origin) ?: Double.MAX_VALUE
        }
    }

    private fun uuidOf(store: Store<EntityStore>, ref: Ref<EntityStore>) =
        store.getComponent(ref, UUIDComponent.getComponentType())?.uuid
}
