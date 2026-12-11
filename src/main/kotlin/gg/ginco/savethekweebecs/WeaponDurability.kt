package gg.ginco.savethekweebecs

import com.hypixel.hytale.component.Ref
import com.hypixel.hytale.component.Store
import com.hypixel.hytale.server.core.inventory.InventoryComponent
import com.hypixel.hytale.server.core.universe.world.storage.EntityStore

/** Restore retained weapons on respawn, including purchased weapons stored outside the hotbar. */
object WeaponDurability {
    fun restore(store: Store<EntityStore>, player: Ref<EntityStore>) {
        val inventory = InventoryComponent.getCombined(store, player, *InventoryComponent.EVERYTHING)
        for (slot in 0 until inventory.capacity.toInt()) {
            val index = slot.toShort()
            val stack = inventory.getItemStack(index) ?: continue
            if (stack.isEmpty || stack.item.weapon == null || stack.maxDurability <= 0 ||
                stack.durability >= stack.maxDurability) continue
            inventory.setItemStackForSlot(index, stack.withDurability(stack.maxDurability))
        }
    }
}
