package gg.ginco.savethekweebecs

import com.hypixel.hytale.codec.builder.BuilderCodec
import com.hypixel.hytale.protocol.InteractionType
import com.hypixel.hytale.protocol.WaitForDataFrom
import com.hypixel.hytale.server.core.entity.InteractionContext
import com.hypixel.hytale.server.core.entity.entities.Player
import com.hypixel.hytale.server.core.modules.interaction.interaction.CooldownHandler
import com.hypixel.hytale.server.core.modules.interaction.interaction.config.SimpleInstantInteraction
import com.hypixel.hytale.server.core.universe.PlayerRef

/** Item-owned interaction, following the SimpleInstantInteraction pattern used by AcornicRunes. */
class OpenStoreInteraction : SimpleInstantInteraction() {
    companion object {
        @JvmField val CODEC: BuilderCodec<OpenStoreInteraction> = BuilderCodec.builder(
            OpenStoreInteraction::class.java, ::OpenStoreInteraction, SimpleInstantInteraction.CODEC).build()
    }
    override fun getWaitForDataFrom(): WaitForDataFrom = WaitForDataFrom.Server
    override fun simulateFirstRun(type: InteractionType, context: InteractionContext, cooldown: CooldownHandler) {}
    override fun firstRun(type: InteractionType, context: InteractionContext, cooldown: CooldownHandler) {
        if (context.heldItem?.itemId != WorldContract.SHOP_ITEM) return
        val ref = context.entity
        val store = ref.store
        val world = store.externalData.world
        val session = Rounds.get(world.name) ?: return
        world.execute {
            if (!Rounds.playing(store, session) || !Rounds.member(store, session, ref)) return@execute
            val shop = ShopKind.forTeam(Rounds.team(store, ref)) ?: return@execute
            val playerRef = store.getComponent(ref, PlayerRef.getComponentType()) ?: return@execute
            val player = store.getComponent(ref, Player.getComponentType()) ?: return@execute
            player.pageManager.openCustomPage(ref, store, ShopPage(playerRef, shop, session))
        }
    }
}
