package gg.ginco.savethekweebecs

/** Item quantities and prices are shared by the UI and server-side purchase validation. */
data class ShopOffer(val itemId: String, val name: String, val description: String, val cost: Int, val quantity: Int = 1) {
    val isRune: Boolean get() = itemId.startsWith("Rune_")
}

enum class ShopKind(val team: String, val title: String, val offers: List<ShopOffer>) {
    KWEEBEC(WorldContract.TEAM_KWEEBEC, "Kweebec Shop", listOf(
        ShopOffer("Rune_PoisonImbue", "Poison Imbue Rune", "Imbue your attacks with poison.", 50),
        ShopOffer("Rune_WindStrike", "Wind Strike Rune", "A ranged wind ability.", 55),
        ShopOffer("Tool_Pickaxe_Iron", "Upgraded Pickaxe", "Open cages faster.", 35),
        ShopOffer(WorldContract.LEAF_SWORD, "Leaf Sword", "A leaf blade for close combat.", 35),
        ShopOffer(WorldContract.LEAF_SHIELD, "Kweebec Shield", "Block incoming attacks.", 30),
        ShopOffer("Potion_Health_Small", "Small Potion", "Restore some health.", 10),
        ShopOffer("Potion_Health_Large", "Big Potion", "Restore more health.", 20),
    )),
    TRORK(WorldContract.TEAM_TRORK, "Trork Shop", listOf(
        ShopOffer("Rune_GroundSlam", "Ground Slam Rune", "Hold the line with an area attack.", 40),
        ShopOffer("Rune_Enrage", "Enrage Rune", "Power up for close combat.", 35),
        ShopOffer("Weapon_Shortbow_Crude", "Bow", "Defend the fort from range.", 25),
        ShopOffer("Weapon_Arrow_Crude", "Arrow Bundle", "Sixteen arrows for your bow.", 8, 16),
        ShopOffer("Weapon_Battleaxe_Stone_Trork", "Battle Axe", "A heavy defender weapon.", 35),
        ShopOffer("Potion_Health_Small", "Small Potion", "Restore some health.", 10),
        ShopOffer("Potion_Health_Large", "Big Potion", "Restore more health.", 20),
        ShopOffer(WorldContract.BARRICADE_BLOCK_ID, "Blocks", "Four breakable fortification blocks.", 10, 4),
    )),
    GOBLIN(WorldContract.TEAM_GOBLIN, "Goblin Shop", listOf(
        ShopOffer("Rune_Fireball", "Fireball Rune", "An explosive ranged ability.", 30),
        ShopOffer("Rune_ChainHook", "Chain Hook Rune", "Pull enemies out of position.", 50),
        ShopOffer("Weapon_Bomb", "Bombs", "Two throwable bombs.", 25, 2),
        ShopOffer("Weapon_Shield_Scrap", "Scrap Shield", "Block attacks with scrap armor.", 30),
        ShopOffer("Weapon_Sword_Scrap", "Scrap Sword", "An upgraded scrap blade.", 35),
        ShopOffer("Rocket_Boots", "Rocket Boots", "Rocket-powered mobility.", 45),
    ));
    companion object {
        fun forTeam(team: String?): ShopKind? = entries.firstOrNull { it.team == team }
    }
}
