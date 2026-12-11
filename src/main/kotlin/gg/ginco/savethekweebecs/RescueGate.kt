package gg.ginco.savethekweebecs

import com.hypixel.hytale.component.Archetype
import com.hypixel.hytale.component.ArchetypeChunk
import com.hypixel.hytale.component.CommandBuffer
import com.hypixel.hytale.component.RemoveReason
import com.hypixel.hytale.component.query.Query
import com.hypixel.hytale.component.Store
import com.hypixel.hytale.component.system.EntityEventSystem
import com.hypixel.hytale.server.core.entity.UUIDComponent
import com.hypixel.hytale.server.core.event.events.ecs.UseEntityEvent
import com.hypixel.hytale.server.core.universe.PlayerRef
import com.hypixel.hytale.server.core.universe.world.storage.EntityStore

class RescueGate : EntityEventSystem<EntityStore, UseEntityEvent.Pre>(UseEntityEvent.Pre::class.java) {
    override fun handle(
        index: Int,
        chunk: ArchetypeChunk<EntityStore>,
        store: Store<EntityStore>,
        buffer: CommandBuffer<EntityStore>,
        event: UseEntityEvent.Pre,
    ) {
        if (event.isCancelled) return
        val world = store.externalData.world
        val session = Rounds.get(world.name) ?: return
        val targetRef = event.targetEntity
        if (!targetRef.isValid) return
        val npcUuid = store.getComponent(targetRef, UUIDComponent.getComponentType())?.uuid ?: return
        if (session.state.siteOf(npcUuid) == null) return
        event.isCancelled = true
        if (!Rounds.playing(store, session)) return
        val clickerRef = chunk.getReferenceTo(index)
        world.execute {
            if (!Rounds.playing(store, session) || !Rounds.member(store, session, clickerRef) ||
                Rounds.team(store, clickerRef) != WorldContract.TEAM_KWEEBEC || !targetRef.isValid) return@execute
            if (!session.state.rescue(npcUuid) {
                Rounds.member(store, session, clickerRef) && Rounds.team(store, clickerRef) == WorldContract.TEAM_KWEEBEC && targetRef.isValid
            }) return@execute
            // A reward failure cannot strand the round; successful stats precede the win HUD.
            try {
                FxBehavior.rescued(store, session, clickerRef, targetRef)
                store.getComponent(clickerRef, PlayerRef.getComponentType())?.let {
                    EconomyBehavior.awardRescue(store, session.controller, it)
                }
            } finally {
                try {
                    Rounds.publishResult(store, session)
                } finally {
                    if (targetRef.isValid) store.removeEntity(targetRef, RemoveReason.REMOVE)
                }
            }
        }
    }

    override fun getQuery(): Query<EntityStore>? = Archetype.empty()
}

