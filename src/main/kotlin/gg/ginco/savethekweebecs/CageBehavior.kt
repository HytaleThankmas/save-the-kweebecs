package gg.ginco.savethekweebecs

import com.hypixel.hytale.builtin.adventure.worldevents.WorldEventStorage
import com.hypixel.hytale.component.Ref
import com.hypixel.hytale.math.vector.Rotation3f
import com.hypixel.hytale.math.vector.Transform
import com.hypixel.hytale.server.core.Message
import com.hypixel.hytale.server.core.asset.type.blocktype.config.BlockType
import com.hypixel.hytale.server.core.universe.world.SetBlockSettings
import com.hypixel.hytale.server.core.universe.world.chunk.BlockOperations
import com.hypixel.hytale.server.core.universe.world.storage.EntityStore
import com.hypixel.hytale.server.core.universe.world.worldmap.markers.MapMarkerBuilder
import com.hypixel.hytale.server.core.util.FillerBlockUtil
import com.hypixel.hytale.server.core.asset.type.blocktype.config.RotationTuple
import com.hypixel.hytale.server.core.entity.Frozen
import com.hypixel.hytale.server.core.entity.UUIDComponent
import com.hypixel.hytale.server.npc.NPCPlugin
import gg.ginco.minigame.behavior.GameBehavior
import gg.ginco.minigame.behavior.MinigameContext
import gg.ginco.minigame.event.PlayerJoinedInstanceEvent
import gg.ginco.minigame.util.Regions
import org.joml.Vector3d
import kotlin.math.floor

/** Initializes all objectives before a round can start; partial spawning aborts and rolls back. */
class CageBehavior(ctx: MinigameContext) : GameBehavior("save-the-kweebecs-cages") {

    override val displayName = "Save the Kweebecs cages"

    private val spawned = mutableListOf<Ref<EntityStore>>()
    private val appearances = listOf(
        "Kweebec_Sapling_Brown", "Kweebec_Sapling_Green", "Kweebec_Sapling_Orange",
        "Kweebec_Sapling_Pink", "Kweebec_Sapling_Red", "Kweebec_Sapling_Yellow",
    ).shuffled()
    private var nextAppearance = 0

    override fun onActivate(ctx: MinigameContext) {
        val sites = ctx.regions(WorldContract.CAGE)
        if (sites.isEmpty()) throw IllegalStateException(
            "world missing the CAGE contract regions — not a Save the Kweebecs map (found none)")
        val defenders = MapFactions.configure(ctx)
        val session = Rounds.create(ctx.world.name, ctx.controllerRef, defenders)
        registerCageMarkers(ctx, sites)
        // World events are overworld content: their stages, spawns and
        // announcements have no place inside a round. Clear the world's active
        // event storage once, at activation.
        runCatching { ctx.store.getResource(WorldEventStorage.getResourceType()).clear() }
        ctx.onEvent<PlayerJoinedInstanceEvent> { e ->
            if (e.instance != ctx.controllerRef) return@onEvent
            makePrisonersRescuableFor(ctx)
        }
        // Chunk reads/writes are world-thread work.
        ctx.world.execute {
            if (!Rounds.current(ctx.store, session)) return@execute
            try {
                session.state.initialize(sites.map { it.id }, { id ->
                    val site = sites.first { it.id == id }
                    stampPlaceholderCage(ctx, site)
                    spawnCagedKweebec(ctx, site)
                }, { removePrisoners(ctx) })
            } catch (failure: Throwable) {
                com.hypixel.hytale.logger.HytaleLogger.forEnclosingClass().atSevere().withCause(failure)
                    .log("Prisoner initialization failed; aborting round")
                gg.ginco.minigame.util.Phases.set(ctx.store, ctx.controllerRef,
                    gg.ginco.minigame.component.Phase.ending(gg.ginco.minigame.component.EndReason.FORCED,
                        WorldContract.ENDING_SECONDS.toFloat()))
            }
        }
    }

    override fun onDeactivate(ctx: MinigameContext) {
        ctx.world.worldMapManager.markerProviders.remove("stk_prisoners")
        Rounds.remove(ctx.world.name, ctx.controllerRef)
        removePrisoners(ctx)
    }

    private fun removePrisoners(ctx: MinigameContext) {
        for (ref in spawned) if (ref.isValid) ctx.store.removeEntity(ref, com.hypixel.hytale.component.RemoveReason.REMOVE)
        spawned.clear()
    }

    /** Puts a map marker on every cage site that still holds a prisoner. */
    private fun registerCageMarkers(ctx: MinigameContext, sites: List<Regions.RegionInfo>) {
        val centers = sites.associate { it.id to it.center() }
        val worldName = ctx.world.name
        ctx.world.worldMapManager.addMarkerProvider("stk_prisoners") { _, _, collector ->
            val snapshot = Rounds.get(worldName)?.state?.snapshot() ?: return@addMarkerProvider
            for ((siteId, center) in centers) {
                val state = snapshot[siteId] ?: continue
                if (state == RoundState.Site.SAVED) continue
                collector.add(
                    MapMarkerBuilder("stk_prisoner_$siteId", "HuntSite.png", Transform(center))
                        .withName(Message.raw("Kweebec prisoner"))
                        .build(),
                )
            }
        }
    }

    /** Stamps one cage block at the site's center-top cell, best effort. */
    private fun stampPlaceholderCage(ctx: MinigameContext, site: Regions.RegionInfo) {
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

    /**
     * Spawns the caged kweebec NPC ([WorldContract.CAGED_KWEEBEC_ROLE]) at the
     * site's center and registers it as the site's rescue target. Fails
     * loudly: a site without its kweebec can never be rescued, so the round
     * would silently be unwinnable.
     */
    private fun spawnCagedKweebec(ctx: MinigameContext, site: Regions.RegionInfo): java.util.UUID {
        val npc = NPCPlugin.get()
            ?: throw IllegalStateException("NPCPlugin not reachable — cannot spawn caged kweebecs")
        val centerX = floor((site.minX + site.maxX) / 2.0).toInt()
        val centerZ = floor((site.minZ + site.maxZ) / 2.0).toInt()
        val position = Vector3d(centerX + 0.5, site.minY + 1.0, centerZ + 0.5)
        val pair = npc.spawnNPC(
            ctx.store, WorldContract.CAGED_KWEEBEC_ROLE, null, position, Rotation3f())
            ?: throw IllegalStateException(
                "caged-kweebec spawn failed (role '${WorldContract.CAGED_KWEEBEC_ROLE}' missing?)")
        spawned.add(pair.first())
        // The base role uses a bald model. Colored variants generate random hair and facial attachments.
        val appearance = appearances[nextAppearance++ % appearances.size]
        check(com.hypixel.hytale.server.npc.components.NPCComponent.setAppearance(pair.first(), appearance, ctx.store)) {
            "Could not apply prisoner appearance '$appearance'"
        }
        val model = requireNotNull(ctx.store.getComponent(pair.first(),
            com.hypixel.hytale.server.core.modules.entity.component.ModelComponent.getComponentType())).model
        ctx.store.putComponent(pair.first(),
            com.hypixel.hytale.server.core.modules.entity.component.PersistentModel.getComponentType(),
            com.hypixel.hytale.server.core.modules.entity.component.PersistentModel(model.toReference()))
        val uuid = ctx.store.getComponent(pair.first(), UUIDComponent.getComponentType())?.uuid
            ?: throw IllegalStateException("spawned caged kweebec has no UUIDComponent")
        // Canonical NPC freeze: keeps the prisoner in place and out of the AI
        // movement/behaviour loop while leaving interaction handling alive.
        ctx.store.ensureComponent(pair.first(), Frozen.getComponentType())
        makeRescuable(ctx, pair.first())
        return uuid
    }

    /** Makes every live prisoner clickable (late joiners see them too). World thread. */
    private fun makePrisonersRescuableFor(ctx: MinigameContext) {
        // Collect first: forEachAlivePrisoner holds the store processing lock.
        val prisoners = mutableListOf<Ref<EntityStore>>()
        BlockGate.forEachAlivePrisoner(ctx.store, ctx.world.name) { npcRef, _ ->
            prisoners.add(npcRef)
        }
        for (npcRef in prisoners) makeRescuable(ctx, npcRef)
    }

    private fun makeRescuable(ctx: MinigameContext, npcRef: Ref<EntityStore>) {
        NpcInteraction.makeUsable(ctx.store, npcRef)
    }
}
