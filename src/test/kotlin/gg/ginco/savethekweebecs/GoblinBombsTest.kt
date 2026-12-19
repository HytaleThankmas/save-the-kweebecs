package gg.ginco.savethekweebecs

import com.hypixel.hytale.server.core.asset.type.item.config.Item
import com.hypixel.hytale.server.core.inventory.ItemStack
import com.hypixel.hytale.server.core.inventory.container.CombinedItemContainer
import com.hypixel.hytale.server.core.inventory.container.SimpleItemContainer
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class GoblinBombsTest {
    @Test fun onlyGoblinsStartWithTwelveBombs() {
        for (shop in ShopKind.entries) {
            val kit = TeamKits.forTeam(shop.team)
            if (shop == ShopKind.GOBLIN) {
                assertEquals(12, kit.single { it.id == "Weapon_Bomb" }.quantity)
            } else {
                assertFalse(kit.any { it.id == "Weapon_Bomb" })
            }
        }
    }

    @Test fun respawnRestoresTwelveAcrossStacksAndLeavesOtherItemsAlone() {
        val bombs = TeamKits.goblinBombs
        val supply = Stack(bombs.id, bombs.quantity)
        for (remaining in listOf(0, 1, 7, 10, 11, 12, 15)) {
            val inventory = SimpleItemContainer(5)
            inventory.addItemStack(Stack(WorldContract.UPGRADED_SCRAP_SWORD, 1))
            if (remaining > 0) inventory.addItemStack(Stack(bombs.id, remaining))
            repeat(2) {
                assertTrue(TeamRespawnController.restoreBombs(inventory, supply))
                assertEquals(12, inventory.countItemStacks { it.itemId == bombs.id })
                assertEquals(WorldContract.UPGRADED_SCRAP_SWORD, inventory.getItemStack(0)?.itemId)
            }
        }
    }

    @Test fun fullHotbarAndStorageCanMergeSplitSuppliesToFitBothBombStacks() {
        val hotbar = SimpleItemContainer(2)
        val storage = SimpleItemContainer(1)
        val inventory = CombinedItemContainer(hotbar, storage)
        val bombs = TeamKits.goblinBombs
        hotbar.addItemStack(Stack(bombs.id, 3))
        hotbar.addItemStack(Stack("Ingredient_Fire_Essence", 2))
        storage.addItemStack(Stack("Ingredient_Fire_Essence", 3))
        assertTrue(TeamRespawnController.restoreBombs(inventory, Stack(bombs.id, bombs.quantity)))
        assertEquals(12, inventory.countItemStacks { it.itemId == bombs.id })
        assertEquals(5, inventory.countItemStacks { it.itemId == "Ingredient_Fire_Essence" })
    }

    @Test fun noRoomForBombsNeverDiscardsPurchasedGear() {
        val inventory = SimpleItemContainer(1)
        inventory.addItemStack(Stack(WorldContract.UPGRADED_SCRAP_SWORD, 1))
        assertFalse(TeamRespawnController.restoreBombs(inventory, Stack("Weapon_Bomb", 12)))
        assertEquals(WorldContract.UPGRADED_SCRAP_SWORD, inventory.getItemStack(0)?.itemId)
    }

    /** Mimic the ten-bomb stack limit without loading game assets. */
    private class Stack(id: String, count: Int) : ItemStack() {
        init {
            itemId = id
            quantity = count
        }

        override fun getItem() = object : Item(itemId) {
            override fun getMaxStack() = 10
        }

        override fun withQuantity(quantity: Int): ItemStack? =
            if (quantity == 0) null else Stack(itemId, quantity)
    }
}
