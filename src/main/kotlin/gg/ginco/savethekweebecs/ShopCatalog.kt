package gg.ginco.savethekweebecs

/** Item quantities and prices are shared by the UI and server-side purchase validation. */
data class ShopOffer(val itemId: String, val name: String, val description: String, val cost: Int, val quantity: Int = 1) {
    val isRune: Boolean get() = itemId.startsWith("Rune_")
}

enum class ShopKind(val team: String, val title: String, val offers: List<ShopOffer>) {
    KWEEBEC(WorldContract.TEAM_KWEEBEC, "Kweebec Shop", listOf(
        ShopOffer(WorldContract.UPGRADED_PICKAXE, "Upgraded Pickaxe", "Open cages faster. Replaces your pickaxe.", 35),
        ShopOffer("SaveTheKweebecs_UpgradedLeafSword", "Upgraded Leaf Sword", "Deals 25% more damage. Replaces your starter leaf sword.", 35),
        ShopOffer(WorldContract.LEAF_SHIELD, "Kweebec Shield", "Block incoming attacks.", 30),
        ShopOffer("SaveTheKweebecs_SpeedPotion", "Speed Potion", "Move 25% faster for 8 seconds.", 15),
        ShopOffer("Potion_Health_Small", "Small Potion", "Restore some health.", 10),
        ShopOffer("Potion_Health_Large", "Large Potion", "Restore more health.", 20),
        ShopOffer("Rune_PoisonImbue", "Poison Imbue Rune", "Poison your weapon for 8s. Hits apply up to 3 stacks of poison damage over time.", 50),
        ShopOffer("Rune_WindStrike", "Wind Strike Rune", "Your next 3 attacks launch piercing arcs of wind through enemies.", 55),
    )),
    TRORK(WorldContract.TEAM_TRORK, "Trork Shop", listOf(
        ShopOffer("SaveTheKweebecs_UpgradedBattleaxe", "Upgraded Battleaxe", "Deals 25% more damage. Replaces your starter battleaxe.", 35),
        ShopOffer("Weapon_Shield_Scrap_Spiked", "Trork Shield", "Block incoming attacks with a spiked shield.", 30),
        ShopOffer("Weapon_Arrow_Crude", "Arrow Bundle", "Sixteen arrows for your crossbow.", 8, 16),
        ShopOffer(WorldContract.BARRICADE_BLOCK_ID, "Blocks", "Four breakable fortification blocks.", 10, 4),
        ShopOffer("Potion_Health_Small", "Small Potion", "Restore some health.", 10),
        ShopOffer("Potion_Health_Large", "Large Potion", "Restore more health.", 20),
        ShopOffer("Rune_GroundSlam", "Ground Slam Rune", "Slam the ground to strike nearby enemies and launch them into the air.", 40),
        ShopOffer("Rune_Enrage", "Enrage Rune", "Deal 30% more attack damage for 8s, but take 20% more weapon and elemental damage.", 35),
    )),
    GOBLIN(WorldContract.TEAM_GOBLIN, "Goblin Shop", listOf(
        ShopOffer(WorldContract.FLAMETHROWER, "Flamethrower", "Includes 3 Flame Essence. Uses 1 essence per second of fire.", 45),
        ShopOffer("Ingredient_Fire_Essence", "Flame Essence", "Three seconds of flamethrower fuel: 1 essence powers a 1-second burst.", 8, 3),
        ShopOffer(WorldContract.UPGRADED_SCRAP_SWORD, "Upgraded Scrap Sword", "Deals 25% more damage. Replaces your starter scrap sword.", 35),
        ShopOffer("Rocket_Boots", "Rocket Boots", "Rocket-powered mobility.", 45),
        ShopOffer("Potion_Health_Small", "Small Potion", "Restore some health.", 10),
        ShopOffer("Potion_Health_Large", "Large Potion", "Restore more health.", 20),
        ShopOffer("Rune_Fireball", "Fireball Rune", "Launch a fireball that damages enemies around the impact.", 40),
        ShopOffer("Rune_PoisonImbue", "Poison Imbue Rune", "Poison your weapon for 8s. Hits apply up to 3 stacks of poison damage over time.", 50),
    )),
    FERAN(WorldContract.TEAM_FERAN, "Feran Shop", listOf(
        ShopOffer("SaveTheKweebecs_UpgradedBoneSword", "Upgraded Bone Sword", "Deals 25% more damage. Replaces your starter bone sword.", 35),
        ShopOffer("SaveTheKweebecs_UpgradedBoneSpear", "Upgraded Bone Spear", "Replaces your spear. Stabs deal 10 damage and throws deal 28.", 35),
        ShopOffer("SaveTheKweebecs_SpeedPotion", "Speed Potion", "Move 25% faster for 8 seconds.", 15),
        ShopOffer(WorldContract.BARRICADE_BLOCK_ID, "Blocks", "Four breakable fortification blocks.", 10, 4),
        ShopOffer("Potion_Health_Small", "Small Potion", "Restore some health.", 10),
        ShopOffer("Potion_Health_Large", "Large Potion", "Restore more health.", 20),
        ShopOffer("Rune_ChainHook", "Chain Hook Rune", "Fire a chain that pulls the first enemy hit to you and briefly slows them.", 35),
        ShopOffer("Rune_WindStrike", "Wind Strike Rune", "Your next 3 attacks launch piercing arcs of wind through enemies.", 45),
    )),
    OUTLANDER(WorldContract.TEAM_OUTLANDER, "Outlander Shop", listOf(
        ShopOffer("Weapon_Sword_Doomed", "Doomed Sword", "A cursed outlander blade.", 35),
        ShopOffer("Weapon_Shield_Doomed", "Doomed Shield", "Block incoming attacks.", 30),
        ShopOffer("Weapon_Arrow_Crude", "Arrow Bundle", "Sixteen arrows for your bow.", 8, 16),
        ShopOffer(WorldContract.BARRICADE_BLOCK_ID, "Blocks", "Four breakable fortification blocks.", 10, 4),
        ShopOffer("Potion_Health_Small", "Small Potion", "Restore some health.", 10),
        ShopOffer("Potion_Health_Large", "Large Potion", "Restore more health.", 20),
        ShopOffer("Rune_ChargedShot", "Charged Shot Rune", "Hold to charge a freezing bolt that chills and can freeze the target.", 40),
        ShopOffer("Rune_ChainHook", "Chain Hook Rune", "Fire a chain that pulls the first enemy hit to you and briefly slows them.", 35),
    ));
    companion object {
        fun forTeam(team: String?): ShopKind? = entries.firstOrNull { it.team == team }
    }
}
