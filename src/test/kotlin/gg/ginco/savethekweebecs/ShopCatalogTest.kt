package gg.ginco.savethekweebecs

import org.bson.BsonDocument
import org.bson.BsonInt32
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class ShopCatalogTest {
    @Test fun everyBlockOfferGivesThreeForTenCoins() {
        for (shop in listOf(ShopKind.TRORK, ShopKind.FERAN, ShopKind.OUTLANDER)) {
            val blocks = shop.offers.single { it.itemId == WorldContract.BARRICADE_BLOCK_ID }
            assertEquals(3, blocks.quantity)
            assertEquals(10, blocks.cost)
        }
    }

    @Test fun trorksStartWithTheOriginalCrossbowAndCanBuyTheUpgrade() {
        val kit = TeamKits.forTeam(ShopKind.TRORK.team)
        assertTrue(kit.any { it.id == WorldContract.CROSSBOW })
        assertFalse(kit.any { it.id == WorldContract.UPGRADED_CROSSBOW })
        val offers = ShopKind.TRORK.offers
        assertFalse(offers.any { it.itemId == "Weapon_Shield_Scrap_Spiked" })
        assertEquals(35, offers.single { it.itemId == WorldContract.UPGRADED_CROSSBOW }.cost)
        assertEquals(35, offers.single { it.itemId == "Rune_Enrage" }.cost)
    }

    @Test fun crossbowUpgradeInheritsDamageAndOnlyChangesCapacity() {
        val starter = item(WorldContract.CROSSBOW)
        val upgrade = item(WorldContract.UPGRADED_CROSSBOW)
        assertEquals(WorldContract.CROSSBOW, upgrade.getString("Parent").value)
        assertFalse(upgrade.containsKey("InteractionVars"))
        val expected = starter.getDocument("Weapon")
        val ammo = expected.getDocument("StatModifiers").getArray("Ammo").single().asDocument()
        assertEquals(1, ammo.getInt32("Amount").value)
        ammo["Amount"] = BsonInt32(3)
        assertEquals(expected, upgrade.getDocument("Weapon"))
    }

    private fun item(id: String): BsonDocument {
        val path = "/Server/Item/Items/SaveTheKweebecs/$id.json"
        val json = requireNotNull(javaClass.getResourceAsStream(path)) { path }
        return json.bufferedReader().use { BsonDocument.parse(it.readText()) }
    }
}
