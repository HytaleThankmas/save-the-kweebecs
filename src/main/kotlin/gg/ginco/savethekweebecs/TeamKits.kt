package gg.ginco.savethekweebecs

/** Data-only loadouts; coins and purchased gear survive normal respawns. */
object TeamKits {
    data class Item(val id: String, val quantity: Int = 1)
    fun forTeam(team: String?): List<Item> {
        val gear = when (team) {
            WorldContract.TEAM_KWEEBEC -> listOf(
                Item(WorldContract.LEAF_SWORD), Item(WorldContract.LEAF_SPEAR), Item(WorldContract.STARTER_PICKAXE))
            WorldContract.TEAM_TRORK -> listOf(
                Item(WorldContract.BATTLEAXE), Item(WorldContract.CROSSBOW), Item("Weapon_Arrow_Crude", 16),
                Item("Rubble_Stone", 16))
            WorldContract.TEAM_GOBLIN -> listOf(
                Item("Weapon_Sword_Scrap"), Item(WorldContract.FLAMETHROWER), Item("Weapon_Bomb", 6))
            WorldContract.TEAM_FERAN -> listOf(Item("Weapon_Sword_Bone"), Item(WorldContract.BONE_SPEAR))
            WorldContract.TEAM_OUTLANDER -> listOf(
                Item(WorldContract.OUTLANDER_BATTLEAXE), Item("Weapon_Shortbow_Doomed"), Item("Weapon_Arrow_Crude", 16))
            else -> return emptyList()
        }
        return gear + Item(WorldContract.SHOP_ITEM)
    }
}
