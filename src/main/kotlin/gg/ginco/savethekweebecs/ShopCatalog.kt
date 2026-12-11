package gg.ginco.savethekweebecs

/** Item quantities and prices are shared by the UI and server-side purchase validation. */
data class ShopOffer(val itemId: String, val name: String, val description: String, val cost: Int, val quantity: Int = 1) {
    val isRune: Boolean get() = itemId.startsWith("Rune_")
}

enum class ShopKind(val team: String, val title: String, val offers: List<ShopOffer>) {
    KWEEBEC(WorldContract.TEAM_KWEEBEC, "Kweebec Shop", listOf(
        ShopOffer("Rune_PoisonImbue", "Poison Imbue Rune", "Poison your weapon for 8s. Hits apply up to 3 stacks of poison damage over time.", 50),
        ShopOffer("Rune_WindStrike", "Wind Strike Rune", "Your next 3 attacks launch piercing arcs of wind through enemies.", 55),
        ShopOffer("Tool_Pickaxe_Iron", "Upgraded Pickaxe", "Open cages faster.", 35),
        ShopOffer(WorldContract.LEAF_SWORD, "Leaf Sword", "A leaf blade for close combat and more horizontal movement.", 35),
        ShopOffer(WorldContract.LEAF_SHIELD, "Kweebec Shield", "Block incoming attacks.", 30),
        ShopOffer("Potion_Health_Small", "Small Potion", "Restore some health.", 10),
        ShopOffer("Potion_Health_Large", "Big Potion", "Restore more health.", 20),
    )),
    TRORK(WorldContract.TEAM_TRORK, "Trork Shop", listOf(
        ShopOffer("Rune_GroundSlam", "Ground Slam Rune", "Slam the ground to strike nearby enemies and launch them into the air.", 40),
        ShopOffer("Rune_Enrage", "Enrage Rune", "Deal 30% more attack damage for 8s, but take 20% more weapon and elemental damage.", 35),
        ShopOffer("Weapon_Shortbow_Crude", "Bow", "A Bow for Ranged combat", 25),
        ShopOffer("Weapon_Arrow_Crude", "Arrow Bundle", "Sixteen arrows for your bow.", 8, 16),
        ShopOffer("Weapon_Battleaxe_Stone_Trork", "Battle Axe", "A heavy defender weapon.", 35),
        ShopOffer("Potion_Health_Small", "Small Potion", "Restore some health.", 10),
        ShopOffer("Potion_Health_Large", "Big Potion", "Restore more health.", 20),
        ShopOffer(WorldContract.BARRICADE_BLOCK_ID, "Blocks", "Four breakable fortification blocks.", 10, 4),
    )),
    GOBLIN(WorldContract.TEAM_GOBLIN, "Goblin Shop", listOf(
        ShopOffer("Rune_Fireball", "Fireball Rune", "Launch a fireball that explodes on impact and damages enemies around it.", 30),
        ShopOffer("Rune_ChainHook", "Chain Hook Rune", "Fire a chain that pulls the first enemy hit to you and briefly slows them.", 50),
        ShopOffer("Weapon_Bomb", "Bombs", "Two throwable bombs.", 25, 2),
        ShopOffer("Weapon_Shield_Scrap", "Scrap Shield", "Block attacks with scrap armor.", 30),
        ShopOffer("Weapon_Sword_Scrap", "Scrap Sword", "An upgraded scrap blade.", 35),
        ShopOffer("Rocket_Boots", "Rocket Boots", "Rocket-powered mobility.", 45),
    ));
    companion object {
        fun forTeam(team: String?): ShopKind? = entries.firstOrNull { it.team == team }
    }
}
