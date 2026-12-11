package gg.ginco.savethekweebecs

import com.hypixel.hytale.component.Ref
import com.hypixel.hytale.component.Store
import com.hypixel.hytale.server.core.asset.type.item.config.Item
import com.hypixel.hytale.server.core.entity.entities.Player
import com.hypixel.hytale.server.core.inventory.InventoryComponent
import com.hypixel.hytale.server.core.inventory.ItemStack
import com.hypixel.hytale.server.core.inventory.container.ItemContainer
import com.hypixel.hytale.server.core.universe.PlayerRef
import com.hypixel.hytale.server.core.universe.world.storage.EntityStore

/** Every purchase is authorized against the session that opened the page. World thread only. */
object PurchaseService {
    /**
     * Weapon and tool kinds by the item's PlayerAnimationsId, which items inherit from their
     * template (a Leaf Sword animates as a Sword). Buying gear of a kind the player already
     * carries replaces it in place. Arrows, bombs, potions and blocks animate as none of these
     * and stack as usual.
     */
    private val GEAR_KINDS = setOf(
        "Sword", "Longsword", "Spear", "Battleaxe", "Axe", "Club", "Club_Flail", "Mace", "Daggers",
        "Daggers_Claw", "Shield", "Bow", "Shortbow", "Crossbow", "Crossbow_Heavy", "Staff",
        "Pickaxe", "Hatchet", "Shovel",
    )

    fun buy(store: Store<EntityStore>, ref: Ref<EntityStore>, player: PlayerRef,
            session: Rounds.Session, shop: ShopKind, index: Int): String {
        if (!Rounds.playing(store, session) || !Rounds.member(store, session, ref) ||
            Rounds.team(store, ref) != shop.team) return "This shop is no longer available."
        val offer = shop.offers.getOrNull(index) ?: return "Unknown item."
        if (session.state.balance(player.uuid) < offer.cost) return "You cannot afford ${offer.name}."
        if (offer.isRune) return RuneEquipment.buy(store, ref, session, player.uuid, offer)
        val stack = ItemStack(offer.itemId, offer.quantity)
        val everything = InventoryComponent.getCombined(store, ref, *InventoryComponent.EVERYTHING)
        val replaced = gearKind(stack.item)?.let { kind -> slotOfKind(everything, kind) }
        val old = replaced?.let(everything::getItemStack)
        if (old?.itemId == offer.itemId) return "You already have ${offer.name}."
        val bought = session.state.purchase(player.uuid, offer.cost) {
            if (replaced != null && old != null) {
                everything.replaceItemStackInSlot(replaced, old, stack).succeeded()
            } else {
                // allOrNothing prevents partial delivery and avoids dropping purchases into the world.
                InventoryComponent.getCombined(store, ref, *InventoryComponent.HOTBAR_FIRST)
                    .addItemStack(stack, true, false, true).succeeded()
            }
        }
        if (!bought) return "Purchase failed. Check your inventory space; no coins were charged."
        Player.notifyPickupItem(ref, stack, null, store)
        val balance = session.state.balance(player.uuid)
        return if (old != null) "Upgraded to ${offer.name} for ${offer.cost} coins. Balance: $balance"
        else "Bought ${offer.name} for ${offer.cost} coins. Balance: $balance"
    }

    private fun gearKind(item: Item): String? = item.playerAnimationsId?.takeIf { it in GEAR_KINDS }

    private fun slotOfKind(container: ItemContainer, kind: String): Short? =
        (0 until container.capacity.toInt()).map { it.toShort() }.firstOrNull { slot ->
            val held = container.getItemStack(slot)
            held != null && !held.isEmpty && gearKind(held.item) == kind
        }
}
