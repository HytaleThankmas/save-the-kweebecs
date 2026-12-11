package gg.ginco.savethekweebecs

import com.hypixel.hytale.component.Ref
import com.hypixel.hytale.component.Store
import com.hypixel.hytale.protocol.GameMode
import com.hypixel.hytale.server.core.asset.type.gameplay.DeathConfig
import com.hypixel.hytale.server.core.asset.type.gameplay.MutableDeathConfig
import com.hypixel.hytale.server.core.entity.effect.EffectControllerComponent
import com.hypixel.hytale.server.core.entity.entities.Player
import com.hypixel.hytale.server.core.inventory.InventoryUtils
import com.hypixel.hytale.server.core.inventory.ItemStack
import com.hypixel.hytale.server.core.modules.entitystats.EntityStatMap
import com.hypixel.hytale.server.core.modules.physics.component.Velocity
import com.hypixel.hytale.server.core.universe.world.storage.EntityStore
import gg.ginco.minigame.behavior.GameBehavior
import gg.ginco.minigame.behavior.MinigameContext
import gg.ginco.minigame.component.TeamData
import gg.ginco.minigame.component.TeamRef
import gg.ginco.minigame.event.PlayerJoinedInstanceEvent
import gg.ginco.minigame.event.PlayerLeftInstanceEvent

/**
 * Round gear: every member receives their team's basic kit when their
 * membership is established ([PlayerJoinedInstanceEvent] — first join and
 * reconnect alike), replacing whatever they carried in. The instance world's
 * death config is pinned to [DeathConfig.ItemsLossMode.NONE] so kits are
 * never dropped on death — items are score, not stakes.
 */
class KitBehavior(ctx: MinigameContext) : GameBehavior("save-the-kweebecs-kits") {

    override val displayName = "Save the Kweebecs team kits"

    override fun onActivate(ctx: MinigameContext) {
        val worldConfig = ctx.world.worldConfig
        val death = MutableDeathConfig(worldConfig.deathConfigOverride ?: ctx.world.deathConfig)
        death.respawnController = TeamRespawnController()
        death.itemsLossMode = DeathConfig.ItemsLossMode.NONE
        // Vanilla revives a dying player in place into this type instead of opening the respawn page.
        // RespawnBehavior runs the delayed respawn from there.
        death.gameModeTypeOnDeath = WorldContract.DEATH_GAME_MODE_TYPE
        worldConfig.deathConfigOverride = death
        ctx.world.resendGameplayConfig()

        ctx.onEvent<PlayerJoinedInstanceEvent> { e ->
            if (e.instance != ctx.controllerRef) return@onEvent
            resetPlayer(ctx, e.playerEntity)
            // Pin the round's gamemode: players keep whatever mode they had in
            // the lobby (survival building, creative testing), and the round
            // expects Adventure movement + no block breaking outside the gates.
            Player.setGameMode(e.playerEntity, GameMode.Adventure, ctx.store)
            giveKit(ctx, e.playerEntity)
        }
        ctx.onEvent<gg.ginco.minigame.event.PhaseChangedEvent> { e ->
            if (e.instance != ctx.controllerRef) return@onEvent
            if (e.instance == ctx.controllerRef && e.new == gg.ginco.minigame.component.Phase.Kind.COUNTDOWN) {
                // The framework may assign teams after initial membership was established.
                for (player in ctx.players().all()) giveKit(ctx, player)
            }
            if (e.new == gg.ginco.minigame.component.Phase.Kind.ENDING) finishRound(ctx)
            if (e.new == gg.ginco.minigame.component.Phase.Kind.PLAYING) {
                // Reset at the start of play so members joining during countdown are included.
                for (player in ctx.players().all()) RuneEquipment.resetForRound(ctx.store, player)
            }
        }
        // Voluntary leave: go home with an empty inventory, not the kit.
        ctx.onEvent<PlayerLeftInstanceEvent> { e ->
            if (e.instance == ctx.controllerRef) {
                e.playerEntity?.let { InventoryUtils.clear(it, ctx.store) }
            }
        }
    }

    override fun onDeactivate(ctx: MinigameContext) {
        // Instance teardown deactivates behaviors before sending players home.
        for (player in ctx.players().all()) InventoryUtils.clear(player, ctx.store)
    }

    private fun finishRound(ctx: MinigameContext) {
        val session = Rounds.get(ctx.world.name) ?: return
        // An admin stop can emit the phase event during ECS processing. Defer structural changes.
        ctx.world.execute {
            if (!Rounds.current(ctx.store, session)) return@execute
            for (player in ctx.players().all()) {
                if (!Rounds.member(ctx.store, session, player)) continue
                cleanAndHeal(ctx, player)
                if (ctx.store.getComponent(player,
                        com.hypixel.hytale.server.core.modules.entity.damage.DeathComponent.getComponentType()) != null) {
                    // Revive dead members through the normal pipeline, then heal once respawn has completed.
                    com.hypixel.hytale.server.core.modules.entity.damage.DeathComponent.respawn(ctx.store, player)
                        ?.thenRun {
                            ctx.world.execute {
                                if (Rounds.member(ctx.store, session, player) && !Rounds.playing(ctx.store, session)) {
                                    cleanAndHeal(ctx, player)
                                }
                            }
                        }
                }
            }
        }
    }

    private fun cleanAndHeal(ctx: MinigameContext, player: Ref<EntityStore>) {
        InventoryUtils.clear(player, ctx.store)
        // Hytale's EVERYTHING inventory group excludes tools and rune containers.
        ctx.store.getComponent(player,
            com.hypixel.hytale.server.core.inventory.InventoryComponent.Tool.getComponentType())?.inventory?.clear()
        RuneEquipment.resetForRound(ctx.store, player)
        ctx.store.getComponent(player, EffectControllerComponent.getComponentType())?.clearEffects(player, ctx.store)
        ctx.store.getComponent(player, EntityStatMap.getComponentType())?.maximizeStatValue(
            com.hypixel.hytale.server.core.modules.entitystats.asset.DefaultEntityStatTypes.getHealth())
    }

    /** Fresh round state: full stats, no effects, no leftover momentum. */
    private fun resetPlayer(ctx: MinigameContext, player: Ref<EntityStore>) {
        val stats = ctx.store.getComponent(player, EntityStatMap.getComponentType())
        if (stats != null) {
            for (index in 0 until stats.size()) stats.resetStatValue(index)
        }
        ctx.store.getComponent(player, EffectControllerComponent.getComponentType())
            ?.clearEffects(player, ctx.store)
        ctx.store.getComponent(player, Velocity.getComponentType())?.setZero()
    }

    private fun giveKit(ctx: MinigameContext, playerRef: Ref<EntityStore>) {
        InventoryUtils.clear(playerRef, ctx.store)
        for (stack in kitFor(teamNameOf(ctx.store, playerRef))) {
            if (stack.itemId == WorldContract.SHOP_ITEM) {
                val hotbar = requireNotNull(ctx.store.getComponent(playerRef,
                    com.hypixel.hytale.server.core.inventory.InventoryComponent.Hotbar.getComponentType()))
                check(hotbar.inventory.setItemStackForSlot(8.toShort(), stack).succeeded()) {
                    "Could not place the Team Store gift in hotbar slot 9"
                }
            } else {
                Player.giveItem(stack, playerRef, ctx.store)
            }
        }
    }

    private fun kitFor(team: String?): List<ItemStack> =
        TeamKits.forTeam(team).map { ItemStack(it.id, it.quantity) }

    private fun teamNameOf(store: Store<EntityStore>, playerRef: Ref<EntityStore>): String? {
        val teamRef = store.getComponent(playerRef, TeamRef.componentType)?.teamRef ?: return null
        return store.getComponent(teamRef, TeamData.componentType)?.name
    }
}
