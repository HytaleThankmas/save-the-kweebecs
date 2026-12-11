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
    private var selectedIndex = 0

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
        commandBuilder.clear("#ItemsGrid")

        val offers = shop.offers
        selectedIndex = selectedIndex.coerceIn(0, maxOf(0, offers.size - 1))
        commandBuilder.set("#ItemInfoContainer.Visible", offers.isNotEmpty())

        eventBuilder.addEventBinding(
            CustomUIEventBindingType.Activating,
            "#Close",
            EventData.of(ShopEventData.ACTION, "close"),
            false,
        )
        eventBuilder.addEventBinding(
            CustomUIEventBindingType.Activating,
            "#ItemInfoContainer #DetailBuy",
            EventData.of(ShopEventData.ACTION, "buy"),
            false,
        )

        for (i in offers.indices) {
            val offer = offers[i]
            val selector = "#ItemsGrid[$i]"
            val equipped = offer.isRune && RuneEquipment.isEquipped(store, ref, offer.itemId)

            commandBuilder.append("#ItemsGrid", "SaveTheKweebecs/ShopItemCard.ui")
            if (i == selectedIndex) {
                commandBuilder.set("$selector #Selected.Visible", true)
                updateItemInfoPreview(commandBuilder, offer, equipped, balance)
            }

            commandBuilder.set("$selector #ItemIcon.Visible", true)
            commandBuilder.set("$selector #CosmeticIcon.Visible", false)
            commandBuilder.set("$selector #ItemIcon.ItemId", offer.itemId)
            commandBuilder.set("$selector #ItemQuantity.Text", if (offer.quantity > 1) offer.quantity.toString() else "")
            commandBuilder.set("$selector #ItemName.Text", offer.name)

            if (equipped) {
                commandBuilder.set("$selector #ItemCost.Text", "Equipped")
                commandBuilder.set("$selector #ItemCost.Style.TextColor", COLOR_OWNED)
            } else {
                commandBuilder.set("$selector #ItemCost.Text", "${offer.cost} Coins")
                commandBuilder.set("$selector #ItemCost.Style.TextColor", if (balance >= offer.cost) COLOR_GOLD else COLOR_BAD)
            }

            eventBuilder.addEventBinding(
                CustomUIEventBindingType.Activating,
                "$selector #CardButton",
                EventData(mapOf(
                    ShopEventData.ITEM_INDEX to i.toString(),
                    ShopEventData.ACTION to "select",
                    ShopEventData.SELECTOR to selector,
                )),
                false,
            )
        }
    }

    private fun updateItemInfoPreview(
        commandBuilder: UICommandBuilder,
        offer: ShopOffer,
        equipped: Boolean,
        balance: Int,
    ) {
        commandBuilder.set("#ItemInfoContainer #ItemIcon.Visible", true)
        commandBuilder.set("#ItemInfoContainer #CosmeticIcon.Visible", false)
        commandBuilder.set("#ItemInfoContainer #ItemIcon.ItemId", offer.itemId)
        commandBuilder.set("#ItemInfoContainer #ItemName.Text", offer.name)
        commandBuilder.set("#ItemInfoContainer #ItemCost.Text", offer.cost.toString())
        commandBuilder.set("#ItemInfoContainer #ItemDescription.Text", offer.description)

        val (status, color) = when {
            equipped -> "Equipped" to COLOR_OWNED
            balance >= offer.cost -> "You can afford this" to COLOR_OWNED
            else -> "Not enough coins" to COLOR_BAD
        }
        val buttonText = if (equipped) "EQUIPPED" else "BUY"

        commandBuilder.set("#ItemInfoContainer #ItemStatus.Text", status)
        commandBuilder.set("#ItemInfoContainer #ItemStatus.Style.TextColor", color)
        commandBuilder.set("#ItemInfoContainer #DetailBuy.Text", buttonText)
        commandBuilder.set("#ItemInfoContainer #DetailBuy.Disabled", equipped || balance < offer.cost)
    }

    override fun handleDataEvent(
        ref: Ref<EntityStore>,
        store: Store<EntityStore>,
        data: ShopEventData,
    ) {
        if (isDismissed) return
        when (data.action) {
            "close" -> close()
            "buy" -> {
                if (selectedIndex !in shop.offers.indices) return
                val message = PurchaseService.buy(store, ref, playerRef, session, shop, selectedIndex)
                playerRef.sendMessage(Message.raw(message))
                refreshUI(ref, store)
            }
            "select" -> handleSelect(ref, store, data.itemIndex)
        }
    }

    private fun handleSelect(ref: Ref<EntityStore>, store: Store<EntityStore>, index: Int) {
        val offer = shop.offers.getOrNull(index) ?: return
        val commandBuilder = UICommandBuilder()
        commandBuilder.set("#ItemsGrid[$selectedIndex] #Selected.Visible", false)
        selectedIndex = index
        commandBuilder.set("#ItemsGrid[$index] #Selected.Visible", true)
        val equipped = offer.isRune && RuneEquipment.isEquipped(store, ref, offer.itemId)
        val balance = session.state.balance(playerRef.uuid)
        updateItemInfoPreview(commandBuilder, offer, equipped, balance)
        sendUpdate(commandBuilder, false)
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
        var action: String = ""
        var selector: String = ""

        companion object {
            const val ITEM_INDEX = "ItemIndex"
            const val ACTION = "Action"
            const val SELECTOR = "Selector"

            @JvmField
            val CODEC: BuilderCodec<ShopEventData> =
                BuilderCodec.builder(ShopEventData::class.java, ::ShopEventData)
                    .append(
                        KeyedCodec(ITEM_INDEX, Codec.STRING),
                        { data, s -> data.itemIndex = s?.toIntOrNull() ?: -1 },
                        { data -> data.itemIndex.toString() },
                    ).add()
                    .append(
                        KeyedCodec(ACTION, Codec.STRING),
                        { data, s -> data.action = s ?: "" },
                        { data -> data.action },
                    ).add()
                    .append(
                        KeyedCodec(SELECTOR, Codec.STRING),
                        { data, s -> data.selector = s ?: "" },
                        { data -> data.selector },
                    ).add()
                    .build()
        }
    }

    companion object {
        private const val COLOR_OWNED = "#7FD08F"
        private const val COLOR_BAD = "#FF7B72"
        private const val COLOR_GOLD = "#FFE08A"
    }
}
