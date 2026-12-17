package gg.ginco.savethekweebecs

import org.bson.BsonDocument
import org.bson.BsonInt32
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class ShopCatalogTest {
    @Test fun everyBlockOfferGivesTwoForTenCoins() {
        for (shop in listOf(ShopKind.TRORK, ShopKind.FERAN, ShopKind.OUTLANDER)) {
            val blocks = shop.offers.single { it.itemId == WorldContract.BARRICADE_BLOCK_ID }
            assertEquals(2, blocks.quantity)
            assertEquals(10, blocks.cost)
        }
    }

    @Test fun specialtyGearHasTheIntendedPrices() {
        fun cost(shop: ShopKind, id: String) = shop.offers.single { it.itemId == id }.cost
        assertEquals(45, cost(ShopKind.KWEEBEC, WorldContract.UPGRADED_PICKAXE))
        assertEquals(30, cost(ShopKind.GOBLIN, WorldContract.FLAMETHROWER))
        assertEquals(35, cost(ShopKind.GOBLIN, "Rocket_Boots"))
        assertEquals(40, cost(ShopKind.FERAN, "SaveTheKweebecs_UpgradedBoneSpear"))
    }

    @Test fun allShopsUseTheSameDiscountedRunePrices() {
        val prices = mapOf(
            "Rune_ChainHook" to 25, "Rune_Fireball" to 25, "Rune_WindStrike" to 30,
            "Rune_GroundSlam" to 30, "Rune_Enrage" to 30, "Rune_ChargedShot" to 30,
            "Rune_PoisonImbue" to 35,
        )
        for (shop in ShopKind.entries) {
            val runes = shop.offers.filter { it.isRune }
            assertEquals(2, runes.size)
            for (rune in runes) assertEquals(prices.getValue(rune.itemId), rune.cost, rune.name)
        }
    }

    @Test fun upgradedSwordsMatchOnEveryAttackAndImproveOnStartersByOneQuarter() {
        fun damage(id: String) = item(id).getDocument("InteractionVars").entries
            .filter { it.key.endsWith("_Damage") }
            .associate { (name, value) ->
                val attack = value.asDocument().getArray("Interactions").single().asDocument()
                name to attack.getDocument("DamageCalculator").getDocument("BaseDamage").getNumber("Physical").doubleValue()
            }
        val upgraded = damage("SaveTheKweebecs_UpgradedLeafSword")
        assertEquals(6, upgraded.size)
        assertEquals(upgraded, damage("SaveTheKweebecs_UpgradedBoneSword"))
        for (starter in listOf(WorldContract.LEAF_SWORD, WorldContract.BONE_SWORD)) {
            assertEquals(damage(starter).mapValues { it.value * 1.25 }, upgraded)
        }
    }

    @Test fun trorksStartWithTheOriginalCrossbowAndCanBuyTheUpgrade() {
        val kit = TeamKits.forTeam(ShopKind.TRORK.team)
        assertTrue(kit.any { it.id == WorldContract.CROSSBOW })
        assertFalse(kit.any { it.id == WorldContract.UPGRADED_CROSSBOW })
        val offers = ShopKind.TRORK.offers
        assertFalse(offers.any { it.itemId == "Weapon_Shield_Scrap_Spiked" })
        assertEquals(35, offers.single { it.itemId == WorldContract.UPGRADED_CROSSBOW }.cost)
        assertEquals(30, offers.single { it.itemId == "Rune_Enrage" }.cost)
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

    @Test fun outlandersCanUpgradeTheirStarterBowInsteadOfBuyingAShield() {
        val shop = ShopKind.OUTLANDER
        val kit = TeamKits.forTeam(shop.team)
        assertTrue(kit.any { it.id == WorldContract.DOOMED_SHORTBOW })
        assertFalse(kit.any { it.id == WorldContract.UPGRADED_DOOMED_SHORTBOW })
        assertFalse(shop.offers.any { it.itemId == "Weapon_Shield_Doomed" })
        assertEquals(40, shop.offers.single { it.itemId == WorldContract.UPGRADED_DOOMED_SHORTBOW }.cost)
    }

    @Test fun shortbowDrawsFasterAtEveryStrengthAndInheritsDamage() {
        val upgrade = item(WorldContract.UPGRADED_DOOMED_SHORTBOW)
        assertEquals(WorldContract.DOOMED_SHORTBOW, upgrade.getString("Parent").value)
        val vars = upgrade.getDocument("InteractionVars")
        assertEquals(setOf("Primary_Shoot_Charge"), vars.keys)
        val charge = vars.getDocument("Primary_Shoot_Charge").getArray("Interactions").single().asDocument()
        val stages = charge.getDocument("Next")
        assertEquals(6, stages.size)
        assertFalse(stages.getDocument("0.0").containsKey("Next"))
        listOf(0.1, 0.3, 0.6, 0.9, 1.2).forEachIndexed { strength, seconds ->
            val stage = stages.getDocument((seconds / 1.25).toString())
            assertEquals("Primary_Shoot_Strength_$strength", stage.getDocument("Next").getString("Var").value)
        }
    }

    private fun item(id: String): BsonDocument {
        val path = "/Server/Item/Items/SaveTheKweebecs/$id.json"
        val json = requireNotNull(javaClass.getResourceAsStream(path)) { path }
        return json.bufferedReader().use { BsonDocument.parse(it.readText()) }
    }
}
