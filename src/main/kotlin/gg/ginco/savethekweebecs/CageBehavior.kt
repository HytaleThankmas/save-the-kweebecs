package gg.ginco.savethekweebecs

import com.hypixel.hytale.builtin.adventure.worldevents.WorldEventStorage
import com.hypixel.hytale.component.Ref
import com.hypixel.hytale.component.RemoveReason
import com.hypixel.hytale.math.util.ChunkUtil
import com.hypixel.hytale.math.vector.Rotation3f
import com.hypixel.hytale.math.vector.Transform
import com.hypixel.hytale.protocol.BlockMaterial
import com.hypixel.hytale.server.core.Message
import com.hypixel.hytale.server.core.asset.type.blockhitbox.BlockBoundingBoxes
import com.hypixel.hytale.server.core.asset.type.blocktype.config.BlockType
import com.hypixel.hytale.server.core.asset.type.model.config.Model
import com.hypixel.hytale.server.core.modules.entity.component.ModelComponent
import com.hypixel.hytale.server.core.modules.entity.component.PersistentModel
import com.hypixel.hytale.server.core.universe.world.SetBlockSettings
import com.hypixel.hytale.server.core.universe.world.chunk.BlockOperations
import com.hypixel.hytale.server.core.universe.world.chunk.section.BlockSection
import com.hypixel.hytale.server.core.universe.world.storage.ChunkStore
import com.hypixel.hytale.server.core.universe.world.storage.EntityStore
import com.hypixel.hytale.server.core.universe.world.storage.GetChunkFlags
import com.hypixel.hytale.server.core.universe.world.worldmap.markers.MapMarkerBuilder
import com.hypixel.hytale.server.core.util.FillerBlockUtil
import com.hypixel.hytale.server.core.asset.type.blocktype.config.RotationTuple
import com.hypixel.hytale.server.core.entity.Frozen
import com.hypixel.hytale.server.core.entity.UUIDComponent
import com.hypixel.hytale.server.npc.NPCPlugin
import com.hypixel.hytale.server.npc.components.NPCComponent
import org.joml.Vector3d
import java.util.concurrent.CompletableFuture
import java.util.concurrent.TimeUnit
import kotlin.math.floor

/** Initializes all objectives before a round can start; partial spawning aborts and rolls back. */
class CageBehavior : GameBehavior("save-the-kweebecs-cages") {

    override val displayName = "Save the Kweebecs cages"

    private data class Prisoner(val ref: Ref<EntityStore>, val position: Vector3d, val model: Model)
    private val spawned = mutableMapOf<String, Prisoner>()
    private val appearances = listOf(
        "Kweebec_Sapling_Brown", "Kweebec_Sapling_Green", "Kweebec_Sapling_Orange",
        "Kweebec_Sapling_Pink", "Kweebec_Sapling_Red", "Kweebec_Sapling_Yellow",
    ).shuffled()
    private var nextAppearance = 0

    override fun onActivate(ctx: RoundContext) {
        val sites = ctx.regions(WorldContract.CAGE)
        if (sites.isEmpty()) throw IllegalStateException(
            "world missing the CAGE contract regions — not a Save the Kweebecs map (found none)")
        val defenders = MapFactions.configure(ctx)
        val session = Rounds.create(ctx.world.name, ctx.round, defenders, sites)
        registerCageMarkers(ctx, sites)
        // World events are overworld content: their stages, spawns and
        // announcements have no place inside a round. Clear the world's active
        // event storage once, at activation.
        runCatching { ctx.store.getResource(WorldEventStorage.getResourceType()).clear() }
        ctx.onEvent<PlayerJoinedRoundEvent> { makePrisonersRescuableFor(ctx) }
        // A floor at the top of a section puts the prisoner's feet in the next one.
        // Spawning in a loaded but non-ticking section immediately unloads the NPC.
        val sections = sites.flatMap { site ->
            val center = site.center()
            site.cageLoadCells().distinctBy { ChunkUtil.chunkCoordinate(it) }.map { y ->
                ctx.world.chunkStore.getChunkSectionReferenceAtBlockAsync(
                    floor(center.x).toInt(), y, floor(center.z).toInt(), GetChunkFlags.SET_TICKING)
            }
        }
        CompletableFuture.allOf(*sections.toTypedArray()).orTimeout(30, TimeUnit.SECONDS).whenCompleteAsync({ _, failure ->
            if (!Rounds.current(ctx.store, session) || ctx.phase.kind != Phase.Kind.WAITING) return@whenCompleteAsync
            try {
                if (failure != null) throw failure
                session.state.initialize(sites.map { it.id }, { id ->
                    val site = sites.first { it.id == id }
                    stampPlaceholderCage(ctx, site)
                    val center = site.center()
                    val x = floor(center.x).toInt()
                    val z = floor(center.z).toInt()
                    val position = Vector3d(x + 0.5, floorHeight(ctx, site, x, z), z + 0.5)
                    spawnCagedKweebec(ctx, id, position)
                }, { removePrisoners(ctx) })
                monitorPrisoners(ctx, session)
            } catch (failure: Throwable) {
                com.hypixel.hytale.logger.HytaleLogger.forEnclosingClass().atSevere().withCause(failure)
                    .log("Prisoner initialization failed; aborting round")
                ctx.round.setPhase(Phase.ending(EndReason.FORCED, WorldContract.ENDING_SECONDS))
            }
        }, ctx.world)
    }

    override fun onDeactivate(ctx: RoundContext) {
        ctx.world.worldMapManager.markerProviders.remove("stk_prisoners")
        removePrisoners(ctx)
    }

    private fun removePrisoners(ctx: RoundContext) {
        for ((ref) in spawned.values) if (ref.isValid) ctx.store.removeEntity(ref, RemoveReason.REMOVE)
        spawned.clear()
    }

    private fun canSpawn(ctx: RoundContext, pos: Vector3d): Boolean {
        val chunks = ctx.world.chunkStore
        val section = chunks.getChunkSectionReferenceAtBlock(
            floor(pos.x).toInt(), floor(pos.y).toInt(), floor(pos.z).toInt()) ?: return false
        return section.isValid && !chunks.store.getArchetype(section).contains(ChunkStore.REGISTRY.nonTickingComponentType)
    }

    private fun monitorPrisoners(ctx: RoundContext, session: Rounds.Session) {
        ctx.runLater(20L) {
            if (!Rounds.current(ctx.store, session) || ctx.phase.kind == Phase.Kind.ENDING) return@runLater
            for ((id, prisoner) in spawned) {
                if (prisoner.ref.isValid) continue
                try {
                    session.state.replacePrisoner(id) {
                        if (!canSpawn(ctx, prisoner.position)) return@replacePrisoner null
                        spawnCagedKweebec(ctx, id, prisoner.position, prisoner.model)
                    }
                } catch (failure: Exception) {
                    com.hypixel.hytale.logger.HytaleLogger.forEnclosingClass().atSevere().withCause(failure)
                        .log("Cannot restore prisoner at cage %s; aborting round", id)
                    ctx.round.end()
                    return@runLater
                }
            }
            monitorPrisoners(ctx, session)
        }
    }

    /** Puts a map and compass marker, visible at any distance, on every cage site that still holds a prisoner. */
    private fun registerCageMarkers(ctx: RoundContext, sites: List<Regions.RegionInfo>) {
        val centers = sites.associate { it.id to it.center() }
        val worldName = ctx.world.name
        ctx.world.worldMapManager.addMarkerProvider("stk_prisoners") { _, _, collector ->
            val snapshot = Rounds.get(worldName)?.state?.snapshot() ?: return@addMarkerProvider
            for ((siteId, center) in centers) {
                val state = snapshot[siteId] ?: continue
                if (state == RoundState.Site.SAVED) continue
                collector.addIgnoreViewDistance(
                    MapMarkerBuilder("stk_prisoner_$siteId", "HuntSite.png", Transform(center))
                        .withName(Message.raw("Kweebec prisoner"))
                        .build(),
                )
            }
        }
    }

    /** Stamps one cage block at the site's center-top cell, best effort. */
    private fun stampPlaceholderCage(ctx: RoundContext, site: Regions.RegionInfo) {
        val centerX = floor((site.minX + site.maxX) / 2.0).toInt()
        val centerZ = floor((site.minZ + site.maxZ) / 2.0).toInt()
        val y = floor(site.maxY).toInt() - 1 // top-most cell of the region column
        // Best-effort: the authored world carries its own cages, so a stamp
        // that can't land (cell not resident) is safe to skip.
        val chunkStore = ctx.world.chunkStore
        val sectionRef = chunkStore.getChunkSectionReferenceAtBlock(centerX, y, centerZ)
            ?: return
        val blockType: BlockType = BlockType.getAssetMap().getAsset(WorldContract.CAGE_STAMP_BLOCK_ID)
            ?: return
        BlockOperations.setBlock(
            chunkStore, sectionRef,
            centerX, y, centerZ,
            BlockType.getAssetMap().getIndex(blockType.id),
            blockType,
            RotationTuple.NONE_INDEX,
            FillerBlockUtil.NO_FILLER,
            SetBlockSettings.NONE,
        )
    }

    private fun floorHeight(ctx: RoundContext, site: Regions.RegionInfo, x: Int, z: Int): Double {
        val chunks = ctx.world.chunkStore
        for (y in site.floorCells()) {
            val ref = chunks.getChunkSectionReferenceAtBlock(x, y, z) ?: continue
            val section = chunks.store.getComponent(ref, BlockSection.getComponentType()) ?: continue
            val block = BlockType.getAssetMap().getAsset(section.get(x, y, z)) ?: continue
            if (block.material != BlockMaterial.Solid) continue
            val boxes = BlockBoundingBoxes.getAssetMap().getAsset(block.hitboxTypeIndex) ?: continue
            val top = boxes.get(section.getRotationIndex(x, y, z)).detailBoxes
                .filter { 0.5 in it.min.x..it.max.x && 0.5 in it.min.z..it.max.z }
                .maxOfOrNull { it.max.y } ?: continue
            return y + top
        }
        error("No supporting floor at cage ${site.id} ($x, ${site.minY}, $z)")
    }

    /**
     * Spawns the caged kweebec NPC ([WorldContract.CAGED_KWEEBEC_ROLE]) at the
     * site's center and registers it as the site's rescue target. Fails
     * loudly: a site without its kweebec can never be rescued, so the round
     * would silently be unwinnable.
     */
    private fun spawnCagedKweebec(ctx: RoundContext, id: String, position: Vector3d, previous: Model? = null): java.util.UUID {
        check(canSpawn(ctx, position)) { "Cage $id is not in a ticking section" }
        val npc = NPCPlugin.get()
            ?: throw IllegalStateException("NPCPlugin not reachable — cannot spawn caged kweebecs")
        val pair = npc.spawnNPC(
            ctx.store, WorldContract.CAGED_KWEEBEC_ROLE, null, Vector3d(position), Rotation3f())
            ?: throw IllegalStateException(
                "caged-kweebec spawn failed (role '${WorldContract.CAGED_KWEEBEC_ROLE}' missing?)")
        val ref = pair.first()
        try {
            ctx.store.ensureComponent(ref, EntityStore.REGISTRY.nonSerializedComponentType)
            val model = if (previous == null) {
                val appearance = appearances[nextAppearance++ % appearances.size]
                check(NPCComponent.setAppearance(ref, appearance, ctx.store)) {
                    "Could not apply prisoner appearance '$appearance'"
                }
                requireNotNull(ctx.store.getComponent(ref, ModelComponent.getComponentType())).model
            } else {
                // Reusing the model keeps the original randomized hair and face attachments.
                ctx.store.putComponent(ref, ModelComponent.getComponentType(), ModelComponent(previous))
                val component = pair.second() as NPCComponent
                requireNotNull(component.role).updateMotionControllers(ref, previous, previous.boundingBox, ctx.store)
                previous
            }
            ctx.store.putComponent(ref, PersistentModel.getComponentType(), PersistentModel(model.toReference()))
            val uuid = requireNotNull(ctx.store.getComponent(ref, UUIDComponent.getComponentType())?.uuid)
            ctx.store.ensureComponent(ref, Frozen.getComponentType())
            makeRescuable(ctx, ref)
            spawned[id] = Prisoner(ref, position, model)
            return uuid
        } catch (failure: Throwable) {
            if (ref.isValid) ctx.store.removeEntity(ref, RemoveReason.REMOVE)
            throw failure
        }
    }

    /** Makes every live prisoner clickable (late joiners see them too). World thread. */
    private fun makePrisonersRescuableFor(ctx: RoundContext) {
        // Collect first: forEachAlivePrisoner holds the store processing lock.
        val prisoners = mutableListOf<Ref<EntityStore>>()
        BlockGate.forEachAlivePrisoner(ctx.store, ctx.world.name) { npcRef, _ ->
            prisoners.add(npcRef)
        }
        for (npcRef in prisoners) makeRescuable(ctx, npcRef)
    }

    private fun makeRescuable(ctx: RoundContext, npcRef: Ref<EntityStore>) {
        NpcInteraction.makeUsable(ctx.store, npcRef)
    }
}
