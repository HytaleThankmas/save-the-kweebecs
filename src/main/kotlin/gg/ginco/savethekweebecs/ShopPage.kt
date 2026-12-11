package gg.ginco.savethekweebecs

import com.hypixel.hytale.codec.Codec
import com.hypixel.hytale.codec.KeyedCodec
import com.hypixel.hytale.codec.builder.BuilderCodec
import com.hypixel.hytale.component.Ref
import com.hypixel.hytale.component.Store
import com.hypixel.hytale.protocol.packets.interface_.CustomPage
import com.hypixel.hytale.protocol.packets.interface_.CustomPageLifetime
import com.hypixel.hytale.protocol.packets.interface_.CustomUIEventBindingType
import com.hypixel.hytale.server.core.Message
import com.hypixel.hytale.server.core.entity.entities.Player
import com.hypixel.hytale.server.core.entity.entities.player.pages.InteractiveCustomUIPage
import com.hypixel.hytale.server.core.ui.builder.EventData
import com.hypixel.hytale.server.core.ui.builder.UICommandBuilder
import com.hypixel.hytale.server.core.ui.builder.UIEventBuilder
import com.hypixel.hytale.server.core.universe.PlayerRef
import com.hypixel.hytale.server.core.universe.world.storage.EntityStore

/** Presentation only; PurchaseService revalidates the bound session on every purchase. */
class ShopPage(
    playerRef: PlayerRef,
    private val shop: ShopKind,
    private val session: Rounds.Session,
) : InteractiveCustomUIPage<ShopPage.ShopEventData>(
    playerRef, CustomPageLifetime.CanDismissOrCloseThroughInteraction, ShopEventData.CODEC
) {
    private var isDismissed = false

    override fun build(
        ref: Ref<EntityStore>,
        commandBuilder: UICommandBuilder,
        eventBuilder: UIEventBuilder,
        store: Store<EntityStore>,
    ) {
        commandBuilder.append("SaveTheKweebecs/ShopPage.ui")
        commandBuilder.set("#ShopTitle.Text", shop.title)
        val balance = session.state.balance(playerRef.uuid)
        commandBuilder.set("#PlayerBalance.Text", balance.toString())
        commandBuilder.set("#ShopHint.Text", if (shop.offers.any { it.isRune })
            "Click to buy. Runes equip automatically." else "Click to buy.")
        eventBuilder.addEventBinding(
            CustomUIEventBindingType.Activating,
            "#CloseButton",
            EventData(mapOf(ShopEventData.ITEM_INDEX to ShopEventData.CLOSE.toString())),
            false,
        )
        for ((section, runes) in listOf("Gear" to false, "Runes" to true)) {
            val grid = "#${section}Grid"
            commandBuilder.clear(grid)
            // Keep the catalog index in the event payload when splitting items into sections.
            val offers = shop.offers.withIndex().filter { it.value.isRune == runes }
            commandBuilder.set("#${section}Header.Visible", offers.isNotEmpty())
            for ((card, indexedOffer) in offers.withIndex()) {
                val offer = indexedOffer.value
                val selector = "$grid[$card]"
                val equipped = offer.isRune && RuneEquipment.isEquipped(store, ref, offer.itemId)
                commandBuilder.append(grid, "SaveTheKweebecs/ShopItemCard.ui")
                commandBuilder.set("$selector #ItemIcon.ItemId", offer.itemId)
                commandBuilder.set("$selector #ItemQuantity.Text", if (offer.quantity > 1) "${offer.quantity}" else "")
                commandBuilder.set("$selector #ItemName.Text", offer.name)
                commandBuilder.set("$selector #ItemDescription.Text", offer.description)
                commandBuilder.set("$selector #ItemCost.Text", if (equipped) "EQUIPPED" else offer.cost.toString())
                commandBuilder.set("$selector #ItemCost.Style.TextColor",
                    if (equipped) "#9CE06B" else if (balance >= offer.cost) "#f0c040" else "#e57373")
                commandBuilder.set("$selector #CostIcon.Visible", !equipped)
                if (equipped) commandBuilder.set("$selector #Card.Background", "#1f3324")
                commandBuilder.set("$selector #BuyButton.Disabled", equipped || balance < offer.cost)
                eventBuilder.addEventBinding(
                    CustomUIEventBindingType.Activating,
                    "$selector #BuyButton",
                    EventData(mapOf(ShopEventData.ITEM_INDEX to indexedOffer.index.toString())),
                    false,
                )
            }
        }
    }

    override fun handleDataEvent(
        ref: Ref<EntityStore>,
        store: Store<EntityStore>,
        data: ShopEventData,
    ) {
        if (isDismissed) return
        if (data.itemIndex == ShopEventData.CLOSE) {
            close()
            return
        }
        val message = PurchaseService.buy(store, ref, playerRef, session, shop, data.itemIndex)
        playerRef.sendMessage(Message.raw(message))
        refreshUI(ref, store)
    }

    private fun refreshUI(ref: Ref<EntityStore>, store: Store<EntityStore>) {
        val commandBuilder = UICommandBuilder()
        val eventBuilder = UIEventBuilder()
        build(ref, commandBuilder, eventBuilder, store)
        sendUpdate(commandBuilder, eventBuilder, true)
    }

    override fun sendUpdate(commandBuilder: UICommandBuilder?, clear: Boolean) {
        sendUpdate(commandBuilder, null, clear)
    }

    override fun sendUpdate(
        commandBuilder: UICommandBuilder?,
        eventBuilder: UIEventBuilder?,
        clear: Boolean,
    ) {
        if (isDismissed) return
        val ref = playerRef.reference ?: return
        val store = ref.store
        val world = store.externalData.world
        world.execute {
            if (!ref.isValid || isDismissed) return@execute
            val player = store.getComponent(ref, Player.getComponentType()) ?: return@execute
            if (player.pageManager.customPage !== this) return@execute
            player.pageManager.updateLegacyCustomPage(
                CustomPage(
                    javaClass.name, false, clear, lifetime,
                    commandBuilder?.commands ?: UICommandBuilder.EMPTY_COMMAND_ARRAY,
                    eventBuilder?.events ?: UIEventBuilder.EMPTY_EVENT_BINDING_ARRAY,
                )
            )
        }
    }

    override fun onDismiss(ref: Ref<EntityStore>, store: Store<EntityStore>) {
        super.onDismiss(ref, store)
        isDismissed = true
    }

    class ShopEventData {
        var itemIndex: Int = -1

        companion object {
            const val ITEM_INDEX = "ItemIndex"
            const val CLOSE = -2

            @JvmField
            val CODEC: BuilderCodec<ShopEventData> =
                BuilderCodec.builder(ShopEventData::class.java, ::ShopEventData)
                    .append(
                        KeyedCodec(ITEM_INDEX, Codec.STRING),
                        { data, s -> data.itemIndex = s?.toIntOrNull() ?: -1 },
                        { data -> data.itemIndex.toString() },
                    ).add()
                    .build()
        }
    }
}
