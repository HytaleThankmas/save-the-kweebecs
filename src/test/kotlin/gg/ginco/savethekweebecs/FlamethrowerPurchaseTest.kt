package gg.ginco.savethekweebecs

import com.hypixel.hytale.server.core.asset.type.item.config.Item
import com.hypixel.hytale.server.core.inventory.ItemStack
import com.hypixel.hytale.server.core.inventory.container.SimpleItemContainer
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class FlamethrowerPurchaseTest {
    private val weapon = ShopKind.GOBLIN.offers.single { it.itemId == WorldContract.FLAMETHROWER }
    private val fuel = "Ingredient_Fire_Essence"
    private val bundle = listOf(Stack(weapon.itemId, weapon.quantity), Stack(fuel, 3))

    @Test fun purchaseAddsExactlyOneWeaponAndThreeFuel() {
        val hotbar = SimpleItemContainer(5)
        assertTrue(PurchaseService.addBundle(listOf(hotbar), bundle))
        assertEquals(1, hotbar.countItemStacks { it.itemId == weapon.itemId })
        assertEquals(3, hotbar.countItemStacks { it.itemId == fuel })
    }

    @Test fun singleEmptySlotCannotBeUsedForBothItems() {
        val hotbar = SimpleItemContainer(1)
        assertFalse(PurchaseService.addBundle(listOf(hotbar), bundle))
        assertTrue(hotbar.isEmpty)
    }

    @Test fun existingFuelInStorageLeavesTheLastHotbarSlotForTheWeapon() {
        val hotbar = SimpleItemContainer(1)
        val storage = SimpleItemContainer(1)
        storage.addItemStack(Stack(fuel, 2))
        assertTrue(PurchaseService.addBundle(listOf(hotbar, storage), bundle))
        assertEquals(weapon.itemId, hotbar.getItemStack(0)?.itemId)
        assertEquals(5, storage.countItemStacks { it.itemId == fuel })
    }

    private class Stack(id: String, count: Int) : ItemStack() {
        init {
            itemId = id
            quantity = count
        }

        override fun getItem() = object : Item(itemId) {
            override fun getMaxStack() = if (itemId == WorldContract.FLAMETHROWER) 1 else 100
        }

        override fun withQuantity(quantity: Int): ItemStack? =
            if (quantity == 0) null else Stack(itemId, quantity)
    }
}
