package gg.ginco.savethekweebecs

import com.hypixel.hytale.component.Ref
import com.hypixel.hytale.component.Store
import com.hypixel.hytale.server.core.asset.type.item.config.CoreItemAbility
import com.hypixel.hytale.server.core.inventory.InventoryComponent
import com.hypixel.hytale.server.core.inventory.ItemStack
import com.hypixel.hytale.server.core.inventory.container.ItemContainer
import com.hypixel.hytale.server.core.universe.world.storage.EntityStore

/** Uses the same filtered AbilitySlots container as the vanilla ability bench. World thread only. */
object RuneEquipment {
    /** Clear equipped and stored runes at match boundaries. Normal respawns retain purchases. */
    fun resetForRound(store: Store<EntityStore>, ref: Ref<EntityStore>) {
        store.getComponent(ref, InventoryComponent.AbilitySlots.getComponentType())?.inventory?.clear()
        store.getComponent(ref, InventoryComponent.RuneBag.getComponentType())?.inventory?.clear()
    }

    private fun primaryRunes(container: ItemContainer): Map<Short, String> =
        RuneSlots.primary(container.capacity.toInt(), InventoryComponent.ABILITIES_LINE_WIDTH.toInt())
            .mapNotNull { slot -> container.getItemStack(slot)?.takeUnless { it.isEmpty }?.let { slot to it.itemId } }
            .toMap()

    fun isEquipped(store: Store<EntityStore>, ref: Ref<EntityStore>, id: String): Boolean {
        val slots = store.getComponent(ref, InventoryComponent.AbilitySlots.getComponentType()) ?: return false
        return id in primaryRunes(slots.inventory).values
    }

    /** One rune is active at a time: buying a different rune replaces the equipped one. */
    fun buy(store: Store<EntityStore>, ref: Ref<EntityStore>, session: Rounds.Session,
            player: java.util.UUID, offer: ShopOffer): String {
        val stack = ItemStack(offer.itemId, offer.quantity)
        if (stack.item.ability !is CoreItemAbility) return "That rune cannot be equipped right now."
        val slots = store.getComponent(ref, InventoryComponent.AbilitySlots.getComponentType())
            ?: InventoryComponent.AbilitySlots(InventoryComponent.DEFAULT_ABILITIES_CAPACITY).also {
                store.addComponent(ref, InventoryComponent.AbilitySlots.getComponentType(), it)
            }
        val container = slots.inventory
        val current = primaryRunes(container)
        if (offer.itemId in current.values) return "${offer.name} is already equipped."
        val target = RuneSlots.primary(container.capacity.toInt(), InventoryComponent.ABILITIES_LINE_WIDTH.toInt())
            .first()
        val equipped = session.state.purchase(player, offer.cost) {
            container.setItemStackForSlot(target, stack, true).succeeded().also { placed ->
                if (placed) current.keys.filter { it != target }.forEach { container.removeItemStackFromSlot(it, true) }
            }
        }
        if (!equipped) return "Rune could not be equipped. No coins were charged."
        val balance = session.state.balance(player)
        return if (current.isEmpty()) "Equipped ${offer.name}. Balance: $balance"
        else "Swapped your rune for ${offer.name}. Balance: $balance"
    }
}
