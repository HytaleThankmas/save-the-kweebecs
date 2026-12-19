package gg.ginco.savethekweebecs

import com.hypixel.hytale.component.Archetype
import com.hypixel.hytale.component.ArchetypeChunk
import com.hypixel.hytale.component.CommandBuffer
import com.hypixel.hytale.component.query.Query
import com.hypixel.hytale.component.Ref
import com.hypixel.hytale.component.Store
import com.hypixel.hytale.component.system.EntityEventSystem
import com.hypixel.hytale.server.core.asset.type.blocktype.config.BlockType
import com.hypixel.hytale.server.core.asset.type.blocktype.config.RotationTuple
import com.hypixel.hytale.server.core.entity.UUIDComponent
import com.hypixel.hytale.server.core.event.events.ecs.BreakBlockEvent
import com.hypixel.hytale.server.core.event.events.ecs.DamageBlockEvent
import com.hypixel.hytale.server.core.event.events.ecs.DropItemEvent
import com.hypixel.hytale.server.core.event.events.ecs.InteractivelyPickupItemEvent
import com.hypixel.hytale.server.core.event.events.ecs.PlaceBlockEvent
import com.hypixel.hytale.server.core.event.events.ecs.UseBlockEvent
import com.hypixel.hytale.server.core.universe.world.SetBlockSettings
import com.hypixel.hytale.server.core.universe.world.chunk.BlockOperations
import com.hypixel.hytale.server.core.universe.world.World
import com.hypixel.hytale.server.core.universe.world.storage.EntityStore
import com.hypixel.hytale.server.core.util.FillerBlockUtil

/** Block protection adapters. Match data lives in Rounds.Session. */
object BlockGate {
    fun gated(world: World) = Rounds.get(world.name) != null || WaitingRoom.holds(world)
    fun forEachAlivePrisoner(
        store: Store<EntityStore>,
        worldName: String,
        action: (npcRef: Ref<EntityStore>, siteId: String) -> Unit,
    ) {
        val state = Rounds.get(worldName)?.state ?: return
        val consumer = java.util.function.BiConsumer { chunk: ArchetypeChunk<EntityStore>, _: CommandBuffer<EntityStore> ->
            for (i in 0 until chunk.size()) {
                val uuid = chunk.getComponent(i, UUIDComponent.getComponentType())?.uuid ?: continue
                val siteId = state.siteOf(uuid) ?: continue
                action(chunk.getReferenceTo(i), siteId)
            }
        }
        store.forEachChunk(Archetype.of(UUIDComponent.getComponentType()), consumer)
    }

    /**
     * The asset id a placed block was declared under. Block states (connected
     * shapes like `*Deco_Iron_Bars_State_Definitions_T`) get generated ids of
     * their own, so gates compare the declaring block instead.
     */
    private fun baseId(blockType: BlockType): String = blockType.defaultStateKey ?: blockType.id

    private fun worldOf(store: Store<EntityStore>): World = store.externalData.world

    /** Cancels damage on non-breakable blocks in every gated world. */
    class DamageGate : EntityEventSystem<EntityStore, DamageBlockEvent>(DamageBlockEvent::class.java) {
        override fun handle(
            index: Int,
            chunk: ArchetypeChunk<EntityStore>,
            store: Store<EntityStore>,
            buffer: CommandBuffer<EntityStore>,
            event: DamageBlockEvent,
        ) {
            val world = worldOf(store)
            if (!gated(world)) return
            val session = Rounds.get(world.name) ?: run { event.isCancelled = true; return }
            val id = baseId(event.blockType)
            val target = event.targetBlock
            val allowed = id == WorldContract.BARRICADE_BLOCK_ID ||
                (id in WorldContract.CAGE_BLOCK_IDS && session.cageAt(target.x(), target.y(), target.z()) != null)
            if (!allowed || !Rounds.playing(store, session)) event.isCancelled = true
        }

        override fun getQuery(): Query<EntityStore>? = Archetype.empty()
    }

    /**
     * Cancels breaks on non-breakable blocks; lets barricades through and
     * OPENS the cage site when a cage block breaks (site identity = the `CAGE`
     * region containing the broken block). Cage breaks are taken over so the
     * block is removed without its vanilla item drop. Coins and the win check
     * wait for the rescue click — the break only frees the kweebec.
     */
    class BreakGate : EntityEventSystem<EntityStore, BreakBlockEvent>(BreakBlockEvent::class.java) {
        override fun handle(
            index: Int,
            chunk: ArchetypeChunk<EntityStore>,
            store: Store<EntityStore>,
            buffer: CommandBuffer<EntityStore>,
            event: BreakBlockEvent,
        ) {
            if (event.isCancelled) return
            val world = worldOf(store)
            if (!gated(world)) return
            val session = Rounds.get(world.name) ?: run { event.isCancelled = true; return }
            val actor = chunk.getReferenceTo(index)
            if (!Rounds.playing(store, session) || !Rounds.member(store, session, actor)) { event.isCancelled = true; return }
            val id = baseId(event.blockType)
            if (id == WorldContract.BARRICADE_BLOCK_ID) return
            // Cancel the vanilla break so the cage cannot drop its item, then
            // remove the block ourselves on the world queue.
            event.isCancelled = true
            if (id !in WorldContract.CAGE_BLOCK_IDS) return
            val target = event.targetBlock
            val x = target.x()
            val y = target.y()
            val z = target.z()
            // Only the authored cage owns these bars. Leave decorative bars untouched.
            val site = session.cageAt(x, y, z) ?: return
            world.execute {
                if (!Rounds.playing(store, session) || !Rounds.member(store, session, actor)) return@execute
                val chunkStore = world.chunkStore
                val sectionRef = chunkStore.getChunkSectionReferenceAtBlock(x, y, z)
                    ?: return@execute
                val removed = BlockOperations.setBlock(
                    chunkStore, sectionRef,
                    x, y, z,
                    BlockType.EMPTY_ID,
                    BlockType.EMPTY,
                    RotationTuple.NONE_INDEX,
                    FillerBlockUtil.NO_FILLER,
                    SetBlockSettings.NONE,
                )
                if (!removed) return@execute
                session.state.breakCage(site.id)
            }
        }

        override fun getQuery(): Query<EntityStore>? = Archetype.empty()
    }

    /** Defenders can place purchased barricades; throwable starter stones cannot become permanent walls. */
    class PlaceGate : EntityEventSystem<EntityStore, PlaceBlockEvent>(PlaceBlockEvent::class.java) {
        override fun handle(
            index: Int,
            chunk: ArchetypeChunk<EntityStore>,
            store: Store<EntityStore>,
            buffer: CommandBuffer<EntityStore>,
            event: PlaceBlockEvent,
        ) {
            val world = worldOf(store)
            if (!gated(world)) return
            val actor = chunk.getReferenceTo(index)
            val session = Rounds.get(world.name) ?: run { event.isCancelled = true; return }
            if (!Rounds.playing(store, session) || !Rounds.member(store, session, actor) || !WorldContract.canPlace(Rounds.team(store, actor), event.itemInHand?.itemId)) {
                event.isCancelled = true
            }
        }

        override fun getQuery(): Query<EntityStore>? = Archetype.empty()
    }

    /** World plants such as berry bushes cannot be harvested with Use. */
    class HarvestGate : EntityEventSystem<EntityStore, UseBlockEvent.Pre>(UseBlockEvent.Pre::class.java) {
        override fun handle(
            index: Int,
            chunk: ArchetypeChunk<EntityStore>,
            store: Store<EntityStore>,
            buffer: CommandBuffer<EntityStore>,
            event: UseBlockEvent.Pre,
        ) {
            if (gated(worldOf(store)) && event.blockType.gathering?.isHarvestable == true) event.isCancelled = true
        }

        override fun getQuery(): Query<EntityStore>? = Archetype.empty()
    }

    /** Cancel before the server removes the stack so it also resyncs the client's slot. */
    class DropGate : EntityEventSystem<EntityStore, DropItemEvent.PlayerRequest>(DropItemEvent.PlayerRequest::class.java) {
        override fun handle(
            index: Int,
            chunk: ArchetypeChunk<EntityStore>,
            store: Store<EntityStore>,
            buffer: CommandBuffer<EntityStore>,
            event: DropItemEvent.PlayerRequest,
        ) {
            if (gated(worldOf(store))) event.isCancelled = true
        }

        override fun getQuery(): Query<EntityStore>? = Archetype.empty()
    }

    /** Items gathered straight from the world never reach a round inventory. */
    class PickupGate : EntityEventSystem<EntityStore, InteractivelyPickupItemEvent>(InteractivelyPickupItemEvent::class.java) {
        override fun handle(
            index: Int,
            chunk: ArchetypeChunk<EntityStore>,
            store: Store<EntityStore>,
            buffer: CommandBuffer<EntityStore>,
            event: InteractivelyPickupItemEvent,
        ) {
            if (gated(worldOf(store))) event.isCancelled = true
        }

        override fun getQuery(): Query<EntityStore>? = Archetype.empty()
    }

}
