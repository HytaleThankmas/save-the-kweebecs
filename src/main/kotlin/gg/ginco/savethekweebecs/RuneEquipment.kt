package gg.ginco.savethekweebecs

import com.hypixel.hytale.component.Ref
import com.hypixel.hytale.component.Store
import com.hypixel.hytale.server.core.asset.type.item.config.CoreItemAbility
import com.hypixel.hytale.server.core.inventory.InventoryComponent
import com.hypixel.hytale.server.core.inventory.ItemStack
import com.hypixel.hytale.server.core.universe.world.storage.EntityStore

/** Uses the same filtered AbilitySlots container as the vanilla ability bench. World thread only. */
object RuneEquipment {
    /** Clear equipped and stored runes at match boundaries. Normal respawns retain purchases. */
    fun resetForRound(store: Store<EntityStore>, ref: Ref<EntityStore>) {
        store.getComponent(ref, InventoryComponent.AbilitySlots.getComponentType())?.inventory?.clear()
        store.getComponent(ref, InventoryComponent.RuneBag.getComponentType())?.inventory?.clear()
    }

    private fun choice(container: com.hypixel.hytale.server.core.inventory.container.ItemContainer, id: String) =
        RuneSlots.choose(id, container.capacity.toInt(), InventoryComponent.ABILITIES_LINE_WIDTH.toInt()) { slot ->
            container.getItemStack(slot)?.takeUnless { it.isEmpty }?.itemId
        }

    fun isEquipped(store: Store<EntityStore>, ref: Ref<EntityStore>, id: String): Boolean {
        val slots = store.getComponent(ref, InventoryComponent.AbilitySlots.getComponentType()) ?: return false
        return choice(slots.inventory, id) == RuneSlots.Choice.Equipped
    }

    fun buy(store: Store<EntityStore>, ref: Ref<EntityStore>, session: Rounds.Session,
            player: java.util.UUID, offer: ShopOffer): String {
        val stack = ItemStack(offer.itemId, offer.quantity)
        if (stack.item.ability !is CoreItemAbility) return "That rune cannot be equipped right now."
        val slots = store.getComponent(ref, InventoryComponent.AbilitySlots.getComponentType())
            ?: InventoryComponent.AbilitySlots(InventoryComponent.DEFAULT_ABILITIES_CAPACITY).also {
                store.addComponent(ref, InventoryComponent.AbilitySlots.getComponentType(), it)
            }
        return when (val target = choice(slots.inventory, offer.itemId)) {
            RuneSlots.Choice.Equipped -> "${offer.name} is already equipped."
            RuneSlots.Choice.Full -> "Your rune slots are full. Unequip a rune before buying another."
            is RuneSlots.Choice.Empty -> {
                val equipped = session.state.purchase(player, offer.cost) {
                    slots.inventory.addItemStackToSlot(target.slot, stack, true, true).succeeded()
                }
                if (equipped) "Equipped ${offer.name} — balance: ${session.state.balance(player)}"
                else "Rune could not be equipped. No coins were charged."
            }
        }
    }
}
