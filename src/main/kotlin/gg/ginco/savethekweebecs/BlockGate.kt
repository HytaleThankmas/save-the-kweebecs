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
import com.hypixel.hytale.server.core.event.events.ecs.InteractivelyPickupItemEvent
import com.hypixel.hytale.server.core.event.events.ecs.PlaceBlockEvent
import com.hypixel.hytale.server.core.event.events.ecs.UseBlockEvent
import com.hypixel.hytale.server.core.universe.world.SetBlockSettings
import com.hypixel.hytale.server.core.universe.world.chunk.BlockOperations
import com.hypixel.hytale.server.core.universe.world.World
import com.hypixel.hytale.server.core.universe.world.storage.EntityStore
import com.hypixel.hytale.server.core.util.FillerBlockUtil
import org.joml.Vector3d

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

    private fun breakable(blockType: BlockType): Boolean {
        val id = baseId(blockType)
        return id in WorldContract.CAGE_BLOCK_IDS || id == WorldContract.BARRICADE_BLOCK_ID
    }

    /**
     * The CAGE site a broken bar belongs to. The authored volume covers the
     * cage interior, but bars on its rim can fall just outside it; without the
     * nearest-site fallback those breaks removed the block without opening the
     * site, leaving a visibly broken cage whose kweebec can never be rescued.
     */
    private fun cageSiteAt(world: World, position: Vector3d): Regions.RegionInfo? {
        val regions = Regions.regionsOf(world, WorldContract.CAGE)
        regions.firstOrNull { it.contains(position) }?.let { return it }
        return regions.minByOrNull { it.center().distanceSquared(position) }
            ?.takeIf { it.center().distanceSquared(position) <= CAGE_FALLBACK_RADIUS_SQ }
    }

    private const val CAGE_FALLBACK_RADIUS_SQ = 36.0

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
            if (!Rounds.playing(store, session) || !breakable(event.blockType)) event.isCancelled = true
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
            if (!breakable(event.blockType)) {
                event.isCancelled = true
                return
            }
            if (baseId(event.blockType) !in WorldContract.CAGE_BLOCK_IDS) return
            // Cancel the vanilla break so the cage cannot drop its item, then
            // remove the block ourselves on the world queue.
            event.isCancelled = true
            val target = event.targetBlock
            val x = target.x()
            val y = target.y()
            val z = target.z()
            val position = Vector3d(x.toDouble(), y.toDouble(), z.toDouble())
            val site = cageSiteAt(world, position)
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
                if (!removed || site == null) return@execute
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
