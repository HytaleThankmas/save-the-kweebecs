package gg.ginco.savethekweebecs

import com.hypixel.hytale.component.Ref
import com.hypixel.hytale.component.Store
import com.hypixel.hytale.server.core.asset.type.item.config.Item
import com.hypixel.hytale.server.core.entity.entities.Player
import com.hypixel.hytale.server.core.inventory.InventoryComponent
import com.hypixel.hytale.server.core.inventory.ItemStack
import com.hypixel.hytale.server.core.inventory.container.CombinedItemContainer
import com.hypixel.hytale.server.core.inventory.container.ItemContainer
import com.hypixel.hytale.server.core.inventory.container.SimpleItemContainer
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
        "Pickaxe", "Hatchet", "Shovel", "Goblin_Flamethrower",
    )

    /** Use the same gear slot and duplicate check as buy, independent of the player's balance. */
    fun isPurchased(store: Store<EntityStore>, ref: Ref<EntityStore>, offer: ShopOffer): Boolean {
        val item = Item.getAssetMap().getAsset(offer.itemId) ?: return false
        val kind = gearKind(item) ?: return false
        val inventory = InventoryComponent.getCombined(store, ref, *InventoryComponent.EVERYTHING)
        val slot = slotOfKind(inventory, kind) ?: return false
        return alreadyOwned(offer, inventory.getItemStack(slot))
    }

    private fun alreadyOwned(offer: ShopOffer, held: ItemStack?): Boolean =
        held != null && (held.itemId == offer.itemId || offer.itemId == WorldContract.FLAMETHROWER)

    fun buy(store: Store<EntityStore>, ref: Ref<EntityStore>, player: PlayerRef,
            session: Rounds.Session, shop: ShopKind, index: Int): String {
        if (!Rounds.playing(store, session) || !Rounds.member(store, session, ref) ||
            Rounds.team(store, ref) != shop.team) return "This shop is no longer available."
        val offer = shop.offers.getOrNull(index) ?: return "Unknown item."
        if (session.state.balance(player.uuid) < offer.cost) return "You cannot afford ${offer.name}."
        if (offer.isRune) return RuneEquipment.buy(store, ref, session, player.uuid, offer)
        val stack = ItemStack(offer.itemId, offer.quantity)
        val starterFuel = if (offer.itemId == WorldContract.FLAMETHROWER)
            ItemStack("Ingredient_Fire_Essence", 3) else null
        val everything = InventoryComponent.getCombined(store, ref, *InventoryComponent.EVERYTHING)
        val replaced = gearKind(stack.item)?.let { kind -> slotOfKind(everything, kind) }
        val old = replaced?.let(everything::getItemStack)
        if (alreadyOwned(offer, old)) return "You already have ${offer.name}."
        val bought = session.state.purchase(player.uuid, offer.cost) {
            if (starterFuel != null) {
                // getCombined wraps each section in a FetchedItemContainer whose clone still
                // writes to the player's inventory. Take the backing sections instead.
                val sections = InventoryComponent.HOTBAR_FIRST.mapNotNull {
                    store.getComponent(ref, it)?.inventory as? SimpleItemContainer
                }
                addBundle(sections, listOf(stack, starterFuel))
            } else if (replaced != null && old != null) {
                everything.replaceItemStackInSlot(replaced, old, stack).succeeded()
            } else {
                // allOrNothing prevents partial delivery and avoids dropping purchases into the world.
                InventoryComponent.getCombined(store, ref, *InventoryComponent.HOTBAR_FIRST)
                    .addItemStack(stack, true, false, true).succeeded()
            }
        }
        if (!bought) return "Purchase failed. Check your inventory space; no coins were charged."
        Player.notifyPickupItem(ref, stack, null, store)
        if (starterFuel != null) Player.notifyPickupItem(ref, starterFuel, null, store)
        val balance = session.state.balance(player.uuid)
        return if (old != null) "Upgraded to ${offer.name} for ${offer.cost} coins. Balance: $balance"
        else "Bought ${offer.name} for ${offer.cost} coins. Balance: $balance"
    }

    /** World thread only: reserve space for the whole bundle before changing the live inventory. */
    internal fun addBundle(sections: List<SimpleItemContainer>, stacks: List<ItemStack>): Boolean {
        val preview = CombinedItemContainer(*sections.map { SimpleItemContainer(it) }.toTypedArray())
        // Bulk add prechecks each stack separately, so two items can both count the same empty slot.
        // Adding sequentially to the copy accounts for space used by earlier items and slot filters.
        if (stacks.any { !preview.addItemStack(it, true, false, true).succeeded() }) return false
        val inventory = CombinedItemContainer(*sections.toTypedArray())
        return inventory.addItemStacks(stacks, true, false, true).list.all { it.succeeded() }
    }

    private fun gearKind(item: Item): String? = when (val animations = item.playerAnimationsId) {
        WorldContract.UPGRADED_DOOMED_SHORTBOW -> "Bow"
        else -> animations?.takeIf { it in GEAR_KINDS }
    }

    private fun slotOfKind(container: ItemContainer, kind: String): Short? {
        for (index in 0 until container.capacity.toInt()) {
            val slot = index.toShort()
            val held = container.getItemStack(slot) ?: continue
            if (!held.isEmpty && gearKind(held.item) == kind) return slot
        }
        return null
    }
}
