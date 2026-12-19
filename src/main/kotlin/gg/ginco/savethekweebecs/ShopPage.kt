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
import com.hypixel.hytale.server.core.ui.Anchor
import com.hypixel.hytale.server.core.ui.Value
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

        // Two cards per row, with enough height for every section and no scrolling.
        val gearCount = shop.offers.count { !it.isRune }
        val runeCount = shop.offers.count { it.isRune }
        val rows = (gearCount + 1) / 2 + (runeCount + 1) / 2
        val frameHeight = 170 + 24 + (if (gearCount > 0) 24 else 0) +
            (if (runeCount > 0) 32 else 0) + rows * 104 + 40
        // Anchor is a markup object: update the whole property, not a nested selector.
        commandBuilder.setObject("#Frame.Anchor", Anchor().apply {
            setTop(Value.of(40))
            setLeft(Value.of(50))
            setWidth(Value.of(900))
            setHeight(Value.of(frameHeight))
        })
        commandBuilder.setObject("#Stage.Anchor", Anchor().apply {
            setWidth(Value.of(1000))
            setHeight(Value.of(frameHeight + 80))
        })

        eventBuilder.addEventBinding(
            CustomUIEventBindingType.Activating,
            "#Close",
            EventData.of(ShopEventData.ACTION, "close"),
            false,
        )
        for ((section, runes) in listOf("Gear" to false, "Runes" to true)) {
            val grid = "#${section}Grid"
            commandBuilder.clear(grid)
            // Preserve catalog indices when partitioning cards into display sections.
            val offers = shop.offers.withIndex().filter { it.value.isRune == runes }
            commandBuilder.set("#${section}Header.Visible", offers.isNotEmpty())
            for ((card, indexedOffer) in offers.withIndex()) {
                val offer = indexedOffer.value
                val selector = "$grid[$card]"
                val equipped = offer.isRune && RuneEquipment.isEquipped(store, ref, offer.itemId)
                val status = when {
                    equipped -> "EQUIPPED"
                    !offer.isRune && PurchaseService.isPurchased(store, ref, offer) -> "Purchased"
                    else -> null
                }
                commandBuilder.append(grid, "SaveTheKweebecs/ShopItemCard.ui")
                commandBuilder.set("$selector #ItemIcon.ItemId", offer.itemId)
                commandBuilder.set("$selector #ItemQuantity.Text", if (offer.quantity > 1) offer.quantity.toString() else "")
                commandBuilder.set("$selector #ItemName.Text", offer.name)
                commandBuilder.set("$selector #ItemDescription.Text", offer.description)
                commandBuilder.set("$selector #ItemCost.Text", status ?: offer.cost.toString())
                commandBuilder.set("$selector #ItemCost.Style.TextColor",
                    if (status != null) COLOR_OWNED else if (balance >= offer.cost) COLOR_GOLD else COLOR_BAD)
                commandBuilder.set("$selector #CostIcon.Visible", status == null)
                commandBuilder.set("$selector #Equipped.Visible", equipped)
                commandBuilder.set("$selector #BuyButton.Disabled", status != null || balance < offer.cost)
                eventBuilder.addEventBinding(
                    CustomUIEventBindingType.Activating,
                    "$selector #BuyButton",
                    EventData(mapOf(
                        ShopEventData.ITEM_INDEX to indexedOffer.index.toString(),
                        ShopEventData.ACTION to "buy",
                    )),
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
        when (data.action) {
            "close" -> close()
            "buy" -> {
                val message = PurchaseService.buy(store, ref, playerRef, session, shop, data.itemIndex)
                playerRef.sendMessage(Message.raw(message))
                refreshUI(ref, store)
            }
        }
    }

    internal fun refreshUI(ref: Ref<EntityStore>, store: Store<EntityStore>) {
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

        companion object {
            const val ITEM_INDEX = "ItemIndex"
            const val ACTION = "Action"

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
                    .build()
        }
    }

    companion object {
        private const val COLOR_OWNED = "#7FD08F"
        private const val COLOR_BAD = "#FF7B72"
        private const val COLOR_GOLD = "#FFE08A"
    }
}
