package gg.ginco.savethekweebecs

import com.hypixel.hytale.component.Archetype
import com.hypixel.hytale.component.ArchetypeChunk
import com.hypixel.hytale.component.CommandBuffer
import com.hypixel.hytale.component.query.Query
import com.hypixel.hytale.component.Store
import com.hypixel.hytale.component.system.EntityEventSystem
import com.hypixel.hytale.server.core.entity.UUIDComponent
import com.hypixel.hytale.server.core.modules.entity.damage.Damage
import com.hypixel.hytale.server.core.modules.entity.damage.DamageEventSystem
import com.hypixel.hytale.server.core.modules.entity.damage.DamageModule
import com.hypixel.hytale.server.core.modules.entity.damage.event.KillFeedEvent
import com.hypixel.hytale.server.core.universe.PlayerRef
import com.hypixel.hytale.server.core.universe.world.storage.EntityStore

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
        val killerRef = (event.damage.source as? Damage.EntitySource)?.ref ?: return
        val victimRef = chunk.getReferenceTo(index)
        if (killerRef == victimRef) return
        world.execute {
            if (!Rounds.playing(store, session) || !Rounds.member(store, session, killerRef) || !Rounds.member(store, session, victimRef)) return@execute
            val controllerRef = session.controller
            val killer = store.getComponent(killerRef, PlayerRef.getComponentType())
                ?: return@execute
            val victim = store.getComponent(victimRef, PlayerRef.getComponentType()) ?: return@execute
            if (Rounds.team(store, killerRef) == Rounds.team(store, victimRef)) return@execute
            EconomyBehavior.awardKill(store, controllerRef, killer)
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

/** Protects the whole round outside PLAYING; during play, prevents friendly fire. */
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
        val session = Rounds.get(store.externalData.world.name) ?: return
        if (CombatRules.blocksDamage(Rounds.playing(store, session))) { event.isCancelled = true; return }
        val victimRef = chunk.getReferenceTo(index)
        val attackerRef = (event.source as? Damage.EntitySource)?.ref ?: return
        if (attackerRef == victimRef) return
        val victimTeam = Rounds.team(store, victimRef) ?: return
        val attackerTeam = Rounds.team(store, attackerRef) ?: return
        if (CombatRules.blocksDamage(true, attackerTeam, victimTeam)) event.isCancelled = true
    }

    override fun getQuery(): Query<EntityStore>? = Archetype.empty()
}

