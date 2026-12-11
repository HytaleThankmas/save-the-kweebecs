package gg.ginco.savethekweebecs

import com.hypixel.hytale.component.Ref
import com.hypixel.hytale.component.Store
import com.hypixel.hytale.server.core.entity.entities.Player
import com.hypixel.hytale.server.core.inventory.InventoryComponent
import com.hypixel.hytale.server.core.inventory.ItemStack
import com.hypixel.hytale.server.core.universe.PlayerRef
import com.hypixel.hytale.server.core.universe.world.storage.EntityStore

/** Every purchase is authorized against the session that opened the page. World thread only. */
object PurchaseService {
    fun buy(store: Store<EntityStore>, ref: Ref<EntityStore>, player: PlayerRef,
            session: Rounds.Session, shop: ShopKind, index: Int): String {
        if (!Rounds.playing(store, session) || !Rounds.member(store, session, ref) ||
            Rounds.team(store, ref) != shop.team) return "This shop is no longer available."
        val offer = shop.offers.getOrNull(index) ?: return "Unknown item."
        if (session.state.balance(player.uuid) < offer.cost) return "You cannot afford ${offer.name}."
        if (offer.isRune) return RuneEquipment.buy(store, ref, session, player.uuid, offer)
        val stack = ItemStack(offer.itemId, offer.quantity)
        val inventory = InventoryComponent.getCombined(store, ref, *InventoryComponent.HOTBAR_FIRST)
        val bought = session.state.purchase(player.uuid, offer.cost) {
            // allOrNothing prevents partial delivery and avoids dropping purchases into the world.
            inventory.addItemStack(stack, true, false, true).succeeded()
        }
        if (!bought) return "Purchase failed — check your inventory space."
        Player.notifyPickupItem(ref, stack, null, store)
        return "Bought ${offer.name} for ${offer.cost} coins — balance: ${session.state.balance(player.uuid)}"
    }
}
