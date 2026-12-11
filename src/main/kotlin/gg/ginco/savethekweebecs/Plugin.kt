package gg.ginco.savethekweebecs

import com.hypixel.hytale.server.core.plugin.JavaPlugin
import com.hypixel.hytale.server.core.plugin.JavaPluginInit
import gg.ginco.minigame.behavior.GameBehaviors
import java.util.logging.Level

class Plugin(init: JavaPluginInit) : JavaPlugin(init) {

    override fun setup() {
        logger.at(Level.INFO).log("Save the Kweebecs set up")
        com.hypixel.hytale.server.core.asset.type.gameplay.respawn.RespawnController.CODEC.register(
            "SaveTheKweebecs", TeamRespawnController::class.java, TeamRespawnController.CODEC)
        getCodecRegistry(com.hypixel.hytale.server.core.modules.interaction.interaction.config.Interaction.CODEC)
            .register("SaveTheKweebecs_OpenStore", OpenStoreInteraction::class.java, OpenStoreInteraction.CODEC)
        // Behaviors activate by id; the save-the-kweebecs- prefix namespaces them against other plugins.
        GameBehaviors.register("save-the-kweebecs-cages") { ctx -> CageBehavior(ctx) }
        GameBehaviors.register("save-the-kweebecs-economy") { ctx -> EconomyBehavior(ctx) }
        GameBehaviors.register("save-the-kweebecs-round") { ctx -> RoundBehavior(ctx) }
        GameBehaviors.register("save-the-kweebecs-kits") { ctx -> KitBehavior(ctx) }
        GameBehaviors.register("save-the-kweebecs-respawn") { ctx -> RespawnBehavior(ctx) }
        GameBehaviors.register("save-the-kweebecs-nameplates") { ctx -> NameplateBehavior(ctx) }
        GameBehaviors.register("save-the-kweebecs-hud") { ctx -> HudBehavior(ctx) }
        GameBehaviors.register("save-the-kweebecs-appearance") { ctx -> AppearanceBehavior(ctx) }
        eventRegistry.registerGlobal(com.hypixel.hytale.server.core.event.events.player.AddPlayerToWorldEvent::class.java,
            AppearanceBehavior::restoreOnWorldChange)
        GameBehaviors.register("save-the-kweebecs-fx") { ctx -> FxBehavior(ctx) }
        // Round-critical ECS gates — see BlockGate.
        entityStoreRegistry.registerSystem(BlockGate.DamageGate())
        entityStoreRegistry.registerSystem(BlockGate.BreakGate())
        entityStoreRegistry.registerSystem(BlockGate.PlaceGate())
        entityStoreRegistry.registerSystem(RescueGate())
        entityStoreRegistry.registerSystem(KillCoinGate())
        entityStoreRegistry.registerSystem(RescueNpcShield())
        entityStoreRegistry.registerSystem(TeamDamageGate())
        logger.at(Level.INFO).log("behaviors registered: %s", GameBehaviors.ids())
    }

    override fun start() {
        logger.at(Level.INFO).log("Save the Kweebecs started")
        commandRegistry.registerCommand(ShopCommand())
        logger.at(Level.INFO).log("Minigame framework reachable: no instance world(s) expected at boot")
    }

    override fun shutdown() {
        logger.at(Level.INFO).log("Save the Kweebecs shut down")
    }
}
