package gg.ginco.savethekweebecs

/** Data-only loadouts; coins and purchased gear survive normal respawns. */
object TeamKits {
    data class Item(val id: String, val quantity: Int = 1)
    fun forTeam(team: String?): List<Item> {
        val gear = when (team) {
            WorldContract.TEAM_KWEEBEC -> listOf(
                Item(WorldContract.LEAF_SWORD), Item(WorldContract.KIT_KWEEBEC_ITEM), Item(WorldContract.KIT_KWEEBEC_TOOL))
            WorldContract.TEAM_TRORK -> listOf(
                Item(WorldContract.BATTLEAXE), Item(WorldContract.KIT_TRORK_BOW), Item("Weapon_Arrow_Crude", 16),
                Item("Rubble_Stone", 16))
            WorldContract.TEAM_GOBLIN -> listOf(Item("Weapon_Club_Scrap"))
            else -> return emptyList()
        }
        return gear + Item(WorldContract.SHOP_ITEM)
    }
}
