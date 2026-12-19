package gg.ginco.savethekweebecs

import com.hypixel.hytale.builtin.instances.removal.RemovalCondition
import com.hypixel.hytale.server.core.event.events.player.AddPlayerToWorldEvent
import com.hypixel.hytale.server.core.event.events.player.PlayerReadyEvent
import com.hypixel.hytale.server.core.plugin.JavaPlugin
import com.hypixel.hytale.server.core.plugin.JavaPluginInit
import com.hypixel.hytale.server.core.universe.world.events.RemoveWorldEvent
import java.util.logging.Level

class Plugin(init: JavaPluginInit) : JavaPlugin(init) {

    override fun setup() {
        logger.at(Level.INFO).log("Save the Kweebecs set up")
        getCodecRegistry(RemovalCondition.CODEC)
            .register("SaveTheKweebecs_RoundEmpty", RoundEmptyCondition::class.java, RoundEmptyCondition.CODEC)
        com.hypixel.hytale.server.core.asset.type.gameplay.respawn.RespawnController.CODEC.register(
            "SaveTheKweebecs", TeamRespawnController::class.java, TeamRespawnController.CODEC)
        getCodecRegistry(com.hypixel.hytale.server.core.modules.interaction.interaction.config.Interaction.CODEC)
            .register("SaveTheKweebecs_OpenStore", OpenStoreInteraction::class.java, OpenStoreInteraction.CODEC)
        getCodecRegistry(com.hypixel.hytale.server.core.modules.interaction.interaction.config.Interaction.CODEC)
            .register("SaveTheKweebecs_SpectateTeam", SpectateTeamInteraction::class.java, SpectateTeamInteraction.CODEC)
        eventRegistry.registerGlobal(AddPlayerToWorldEvent::class.java, AppearanceBehavior::restoreOnWorldChange)
        eventRegistry.registerGlobal(AddPlayerToWorldEvent::class.java, WaitingRoom::onJoin)
        eventRegistry.registerGlobal(PlayerReadyEvent::class.java) { e ->
            val ref = e.playerRef
            if (!ref.isValid) return@registerGlobal
            val world = ref.store.externalData.world
            val ready = Runnable {
                if (!ref.isValid) return@Runnable
                RoundExit.onReady(ref)
                Round.of(world)?.onReady(ref)
                WaitingRoom.hold(ref)
            }
            if (world.isInThread) ready.run() else world.execute(ready)
        }
        eventRegistry.registerGlobal(RemoveWorldEvent::class.java) { e -> Round.of(e.world)?.abandon() }
        // Round-critical ECS gates — see BlockGate.
        entityStoreRegistry.registerSystem(BlockGate.DamageGate())
        entityStoreRegistry.registerSystem(BlockGate.BreakGate())
        entityStoreRegistry.registerSystem(BlockGate.PlaceGate())
        entityStoreRegistry.registerSystem(BlockGate.HarvestGate())
        entityStoreRegistry.registerSystem(BlockGate.DropGate())
        entityStoreRegistry.registerSystem(BlockGate.PickupGate())
        entityStoreRegistry.registerSystem(RescueGate())
        entityStoreRegistry.registerSystem(KillCoinGate())
        entityStoreRegistry.registerSystem(RescueNpcShield())
        entityStoreRegistry.registerSystem(TeamDamageGate())
        entityStoreRegistry.registerSystem(RoundExit())
        entityStoreRegistry.registerSystem(WeaponDurability.Gate())
        entityStoreRegistry.registerSystem(WaitingRoom.Refresh())
    }

    override fun start() {
        logger.at(Level.INFO).log("Save the Kweebecs started")
        commandRegistry.registerCommand(ShopCommand())
        commandRegistry.registerCommand(StkCommand())
        TeamVoice.start()
        if (!GamesUi.register(this)) {
            logger.at(Level.WARNING).log("GamesUI (Melodic:ThankmasGames) is not installed, so rounds start only through /stk start")
        }
    }

    override fun shutdown() {
        TeamVoice.stop()
        for (round in Round.all().toList()) round.abandon()
        logger.at(Level.INFO).log("Save the Kweebecs shut down")
    }
}
