package gg.ginco.savethekweebecs

import com.hypixel.hytale.component.Holder
import com.hypixel.hytale.component.Ref
import com.hypixel.hytale.component.Store
import com.hypixel.hytale.math.shape.Box
import com.hypixel.hytale.server.core.asset.type.model.config.Model
import com.hypixel.hytale.server.core.asset.type.model.config.ModelAsset
import com.hypixel.hytale.server.core.cosmetics.CosmeticsModule
import com.hypixel.hytale.server.core.event.events.player.AddPlayerToWorldEvent
import com.hypixel.hytale.server.core.modules.entity.component.ModelComponent
import com.hypixel.hytale.server.core.modules.entity.player.PlayerSkinComponent
import com.hypixel.hytale.server.core.universe.PlayerRef
import com.hypixel.hytale.server.core.universe.world.storage.EntityStore
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap

/**
 * Dresses each member as their faction: a random model from the team's pool,
 * picked once per round and reapplied whenever something else replaces it.
 * Members get their own skin model back when they leave or the instance ends.
 */
class AppearanceBehavior : GameBehavior("save-the-kweebecs-appearance") {

    override val displayName = "Save the Kweebecs team appearance"

    private class Look(val team: String, val model: Model)

    private val looks = HashMap<UUID, Look>()
    private var active = false

    override fun onActivate(ctx: RoundContext) {
        active = true
        ctx.onEvent<PlayerJoinedRoundEvent> { e ->
            dress(ctx, e.playerEntity)
        }
        ctx.onEvent<PlayerLeftRoundEvent> { e -> looks.remove(e.uuid) }
        ctx.onEvent<PhaseChangedEvent> { e ->
            if (e.new != Phase.Kind.PREPARING && e.new != Phase.Kind.PLAYING) return@onEvent
            // Phase events can fire during ECS processing, where store writes are rejected.
            ctx.world.execute { if (active) for (player in ctx.players().all()) dress(ctx, player) }
        }
        scheduleCheck(ctx)
    }

    override fun onDeactivate(ctx: RoundContext) {
        active = false
        for (player in ctx.players().all()) undress(ctx.store, player)
        looks.clear()
    }

    /** Respawn, effects and reconnects can all swap the model, so members are re-checked every second. */
    private fun scheduleCheck(ctx: RoundContext) {
        ctx.runLater(CHECK_TICKS) {
            if (!active) return@runLater
            for (player in ctx.players().all()) dress(ctx, player)
            scheduleCheck(ctx)
        }
    }

    private fun dress(ctx: RoundContext, player: Ref<EntityStore>) {
        if (!player.isValid) return
        val store = ctx.store
        val uuid = store.getComponent(player, PlayerRef.getComponentType())?.uuid ?: return
        val team = teamOf(store, player) ?: return
        val pool = POOLS[team] ?: return
        val look = looks[uuid]?.takeIf { it.team == team }
            ?: Look(team, createModel(pool.random(), if (team == WorldContract.TEAM_KWEEBEC) KWEEBEC_SCALE else 1f))
                .also { looks[uuid] = it }
        val current = store.getComponent(player, ModelComponent.getComponentType())?.model
        if (current != null && current.modelAssetId == look.model.modelAssetId && current.scale == look.model.scale) return
        store.putComponent(player, ModelComponent.getComponentType(), ModelComponent(look.model))
        disguised[uuid] = ctx.world.name
    }

    private fun undress(store: Store<EntityStore>, player: Ref<EntityStore>) {
        if (!player.isValid) return
        val uuid = store.getComponent(player, PlayerRef.getComponentType())?.uuid ?: return
        looks.remove(uuid)
        if (disguised.remove(uuid) == null) return
        val skin = store.getComponent(player, PlayerSkinComponent.getComponentType()) ?: return
        val model = CosmeticsModule.get().createModel(skin.playerSkin) ?: return
        store.putComponent(player, ModelComponent.getComponentType(), ModelComponent(model))
        skin.setNetworkOutdated()
    }

    private fun teamOf(store: Store<EntityStore>, player: Ref<EntityStore>): String? {
        return Rounds.team(store, player)
    }

    companion object {
        const val KWEEBEC_SCALE = 1.2f
        private const val CHECK_TICKS = 20L

        private val POOLS = mapOf(
            WorldContract.TEAM_KWEEBEC to listOf(
                "Kweebec_Sapling", "Kweebec_Sapling_Brown", "Kweebec_Sapling_Green", "Kweebec_Sapling_Orange",
                "Kweebec_Sapling_Pink", "Kweebec_Sapling_Red", "Kweebec_Sapling_Yellow", "Kweebec_Sapling_HardHat",
                "Kweebec_Sapling_Razorleaf", "Kweebec_Sapling_Treesinger", "Kweebec_Sapling_Christmas_Blue",
                "Kweebec_Sapling_Christmas_Green", "Kweebec_Sapling_Christmas_Pink",
            ),
            WorldContract.TEAM_TRORK to listOf(
                "Trork", "Trork_Brawler", "Trork_Guard", "Trork_Hunter", "Trork_Mauler",
                "Trork_Sentry", "Trork_Shaman", "Trork_Warrior", "Trork_Christmas",
            ),
            WorldContract.TEAM_GOBLIN to listOf(
                "Goblin_Scrapper", "Goblin_Miner", "Goblin_Thief", "Goblin_Guardian",
            ),
            WorldContract.TEAM_FERAN to listOf(
                "Feran", "Feran_Burrower", "Feran_Longtooth", "Feran_Sharptooth", "Feran_Windwalker",
            ),
            WorldContract.TEAM_OUTLANDER to listOf(
                "Outlander", "Outlander_Berserker", "Outlander_Cultist", "Outlander_Hunter", "Outlander_Marauder",
                "Outlander_Peon", "Outlander_Priest", "Outlander_Sorcerer", "Outlander_Stalker",
            ),
        )

        /**
         * The client mantles only when a probe half a block ahead of the player's centre lands inside
         * the ledge (MantlingState.AdjustMantlingPosition), so wider hitboxes, such as the Trork's
         * 0.5 half-width, are narrowed to this.
         */
        private const val MAX_HALF_WIDTH = 0.4

        /** Player uuid to the instance world they were dressed in. Survives the behavior so a player who leaves the world any other way is still caught. */
        private val disguised = ConcurrentHashMap<UUID, String>()

        private fun createModel(id: String, scale: Float): Model {
            val asset = requireNotNull(ModelAsset.getAssetMap().getAsset(id)) { "Unknown team model $id" }
            val box = asset.boundingBox
            val limit = MAX_HALF_WIDTH / scale
            val hitbox = if (maxOf(-box.min.x, box.max.x, -box.min.z, box.max.z) <= limit) null
                else Box(-limit, box.min.y, -limit, limit, box.max.y, limit)
            return Model.createScaledModel(
                asset, scale, asset.generateRandomAttachmentIds(), asset.generateConditionalAttachmentIds(), hitbox, false)
        }

        /** Moving worlds keeps the current model, so a player still dressed when arriving elsewhere is restored to their skin. */
        fun restoreOnWorldChange(event: AddPlayerToWorldEvent) {
            val holder: Holder<EntityStore> = event.holder
            val uuid = holder.getComponent(PlayerRef.getComponentType())?.uuid ?: return
            val instanceWorld = disguised[uuid] ?: return
            if (instanceWorld == event.world.name) return
            disguised.remove(uuid)
            val skin = holder.getComponent(PlayerSkinComponent.getComponentType()) ?: return
            val model = CosmeticsModule.get().createModel(skin.playerSkin) ?: return
            holder.putComponent(ModelComponent.getComponentType(), ModelComponent(model))
            skin.setNetworkOutdated()
        }
    }
}
