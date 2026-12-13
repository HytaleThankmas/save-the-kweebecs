package gg.ginco.savethekweebecs

import com.hypixel.hytale.component.Archetype
import com.hypixel.hytale.component.ArchetypeChunk
import com.hypixel.hytale.component.CommandBuffer
import com.hypixel.hytale.component.query.Query
import com.hypixel.hytale.component.Ref
import com.hypixel.hytale.component.Store
import com.hypixel.hytale.component.system.EntityEventSystem
import com.hypixel.hytale.server.core.entity.UUIDComponent
import com.hypixel.hytale.server.core.entity.entities.ProjectileComponent
import com.hypixel.hytale.server.core.modules.projectile.config.StandardPhysicsProvider
import com.hypixel.hytale.server.core.modules.entity.damage.Damage
import com.hypixel.hytale.server.core.modules.entity.damage.DamageEventSystem
import com.hypixel.hytale.server.core.modules.entity.damage.DamageModule
import com.hypixel.hytale.server.core.modules.entity.damage.event.KillFeedEvent
import com.hypixel.hytale.server.core.universe.PlayerRef
import com.hypixel.hytale.server.core.universe.world.storage.EntityStore

/**
 * The player behind [source]. Thrown bombs, ability projectiles and their explosions deal damage as
 * the projectile entity, so it is traced back to the creator the projectile records.
 */
fun attackerOf(store: Store<EntityStore>, source: Damage.Source): Ref<EntityStore>? {
    val ref = (source as? Damage.EntitySource)?.ref ?: return null
    if (!ref.isValid || store.getComponent(ref, PlayerRef.getComponentType()) != null) return ref
    val creator = store.getComponent(ref, ProjectileComponent.getComponentType())?.creatorUuid
        ?: store.getComponent(ref, StandardPhysicsProvider.getComponentType())?.creatorUuid
        ?: return ref
    return store.externalData.getRefFromUUID(creator) ?: ref
}

class KillCoinGate : EntityEventSystem<EntityStore, KillFeedEvent.Display>(KillFeedEvent.Display::class.java) {
    override fun handle(
        index: Int,
        chunk: ArchetypeChunk<EntityStore>,
        store: Store<EntityStore>,
        buffer: CommandBuffer<EntityStore>,
        event: KillFeedEvent.Display,
    ) {
        val world = store.externalData.world
        val session = Rounds.get(world.name) ?: return
        if (!Rounds.playing(store, session)) return
        val killerRef = attackerOf(store, event.damage.source) ?: return
        val victimRef = chunk.getReferenceTo(index)
        if (killerRef == victimRef) return
        world.execute {
            if (!Rounds.playing(store, session) || !Rounds.member(store, session, killerRef) || !Rounds.member(store, session, victimRef)) return@execute
            val killer = store.getComponent(killerRef, PlayerRef.getComponentType())
                ?: return@execute
            val victim = store.getComponent(victimRef, PlayerRef.getComponentType()) ?: return@execute
            if (Rounds.team(store, killerRef) == Rounds.team(store, victimRef)) return@execute
            EconomyBehavior.awardKill(store, session.round, killer)
            FxBehavior.killed(store, killer, victimRef, victim)
        }
    }

    override fun getQuery(): Query<EntityStore>? = Archetype.empty()
}

/** Caged kweebecs are unkillable — the rescue is the click, not a kill. */
class RescueNpcShield : DamageEventSystem() {
    override fun getGroup(): com.hypixel.hytale.component.SystemGroup<EntityStore> =
        DamageModule.get().filterDamageGroup

    override fun handle(
        index: Int,
        chunk: ArchetypeChunk<EntityStore>,
        store: Store<EntityStore>,
        buffer: CommandBuffer<EntityStore>,
        event: Damage,
    ) {
        val worldName = store.externalData.world.name
        val session = Rounds.get(worldName) ?: return
        val victimRef = chunk.getReferenceTo(index)
        val uuid = store.getComponent(victimRef, UUIDComponent.getComponentType())?.uuid ?: return
        if (session.state.siteOf(uuid) != null) event.isCancelled = true
    }

    override fun getQuery(): Query<EntityStore>? = Archetype.empty()
}

/** Protects a map instance waiting for its round and a round outside PLAYING. During play, prevents friendly fire. */
class TeamDamageGate : DamageEventSystem() {
    override fun getGroup(): com.hypixel.hytale.component.SystemGroup<EntityStore> =
        DamageModule.get().filterDamageGroup

    override fun handle(
        index: Int,
        chunk: ArchetypeChunk<EntityStore>,
        store: Store<EntityStore>,
        buffer: CommandBuffer<EntityStore>,
        event: Damage,
    ) {
        val world = store.externalData.world
        val session = Rounds.get(world.name) ?: run {
            if (WaitingRoom.holds(world)) event.isCancelled = true
            return
        }
        if (CombatRules.blocksDamage(Rounds.playing(store, session))) { event.isCancelled = true; return }
        val victimRef = chunk.getReferenceTo(index)
        val attackerRef = attackerOf(store, event.source) ?: return
        if (attackerRef == victimRef) return
        val victimTeam = Rounds.team(store, victimRef) ?: return
        val attackerTeam = Rounds.team(store, attackerRef) ?: return
        if (CombatRules.blocksDamage(true, attackerTeam, victimTeam)) event.isCancelled = true
    }

    override fun getQuery(): Query<EntityStore>? = Archetype.empty()
}

