package gg.ginco.savethekweebecs

/**
 * The world-content contract: region types and counts the game looks up in
 * the instance world (regions are world content, so both the dev map and the
 * real world speak these). Behavior code reads these names and fails loudly
 * when a world is missing one, rather than silently running on the wrong map.
 */
object WorldContract {
    /** Bundled instance assets this plugin runs rounds in (Server/Instances/<name>). */
    val MAPS = setOf("Canyon", "Circus", "Runes", "Goblins")

    /** True for a GamesUI map that plays this game: one of [MAPS], or its Game names us. */
    fun isOurGame(instance: String, game: String): Boolean =
        instance in MAPS || game.replace(" ", "").equals("SaveTheKweebecs", ignoreCase = true)

    /** Per-team spawn tag (Regions.spawnTypeFor): `SPAWN_` + the uppercase team
     *  name, so "Kweebecs" → SPAWN_KWEEBECS, "Trorks" → SPAWN_TRORKS. Author
     *  per-team spawn markers carrying a bare `<that id>` tag key with no value,
     *  as the point tool sets keys without values. */
    const val SPAWN_KWEEBECS = "SPAWN_KWEEBECS"
    const val SPAWN_TRORKS = "SPAWN_TRORKS"
    const val SPAWN_GOBLIN = "SPAWN_GOBLIN"

    /** One per cage site: the plugin manages cage state at this anchor. */
    const val CAGE = "CAGE"

    const val TEAM_KWEEBEC = "Kweebecs"
    const val TEAM_TRORK = "Trorks"
    const val TEAM_GOBLIN = "Goblins"
    const val SHOP_ITEM = "SaveTheKweebecs_Store"
    const val LEAF_SWORD = "SaveTheKweebecs_LeafSword"
    const val LEAF_SHIELD = "SaveTheKweebecs_LeafShield"
    const val BATTLEAXE = "SaveTheKweebecs_Battleaxe"

    fun isDefender(team: String?): Boolean = team == TEAM_TRORK || team == TEAM_GOBLIN
    fun canPlace(team: String?, item: String?): Boolean = isDefender(team) && item == BARRICADE_BLOCK_ID

    // The only breakable block ids (see BlockGate): the cage bars, and
    // the fortification wall trorks place.
    /**
     * Blocks that count as cage bars — all breakable, and breaking any of
     * them opens the enclosing CAGE site. The authored Canyon cages are
     * built from the Deco_Iron_Bars family (connected variants have their
     * own ids); Deco_Trork_Cage is the dev-map placeholder stamp.
     */
    val CAGE_BLOCK_IDS = setOf(
        "Deco_Iron_Bars",
        "Deco_Iron_Bars_Corner",
        "Deco_Iron_Bars_Platforms",
        "Deco_Trork_Cage",
    )

    /** The dev-map placeholder cage stamp ([CageBehavior]). */
    const val CAGE_STAMP_BLOCK_ID = "Deco_Trork_Cage"

    /** The fortification wall trorks place (the other breakable kind). */
    const val BARRICADE_BLOCK_ID = "Wood_Village_Wall_Full"

    const val ROUND_SECONDS = 7 * 60
    const val PREPARE_SECONDS = 10
    const val ENDING_SECONDS = 10
    const val RESPAWN_SECONDS = 8

    /** GameModeType asset a dying member enters in place until [RESPAWN_SECONDS] pass. */
    const val DEATH_GAME_MODE_TYPE = "Spectator"

    /** The NPC role the caged kweebecs spawn with. Role builder ids are BARE
     *  FILENAMES of spawnable role assets under Server/NPC/Roles/…
     *  (BuilderManager.builderNameFromPath strips the directory + extension).
     *  Kweebec_Prisoner is "Type": "Abstract" — abstract roles are excluded
     *  from the spawnable builder registry; Kweebec_Sapling (a Variant) is
     *  spawnable (verified at runtime: getRoleTemplateNames hasSapling=true). */
    const val CAGED_KWEEBEC_ROLE = "Kweebec_Sapling"

    const val COINS_PER_KILL = 10
    const val COINS_PER_RESCUE = 25

    /** Basic kit items each member receives on entering the instance (vanilla item ids).
     *  Kweebecs carry a pickaxe: the cage bars are the rescue path. */
    const val KIT_KWEEBEC_ITEM = "SaveTheKweebecs_LeafSpear"
    const val KIT_KWEEBEC_TOOL = "Tool_Pickaxe_Crude"
    const val KIT_TRORK_BOW = "Weapon_Shortbow_Crude"

    /** Round stat ids double as the coin ledger (player-scoped + total). */
    const val STAT_KILLS = "kills"
    const val STAT_RESCUES = "rescues"
    const val STAT_COINS = "coins"
}
