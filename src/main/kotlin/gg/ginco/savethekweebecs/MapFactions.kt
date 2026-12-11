package gg.ginco.savethekweebecs

/**
 * A defending faction. Kits, shops and looks are keyed by [team] (TeamKits, ShopKind, AppearanceBehavior).
 * [memory] names the vanilla Memories category icon used as the faction's crest.
 */
enum class Faction(val team: String, val color: Int, val member: String, val memory: String) {
    TRORKS(WorldContract.TEAM_TRORK, 0xC62828, "a Trork", "Trork"),
    GOBLINS(WorldContract.TEAM_GOBLIN, 0x83B84D, "a Goblin", "Goblin"),
    FERANS(WorldContract.TEAM_FERAN, 0xE0A040, "a Feran", "Feran"),
    OUTLANDERS(WorldContract.TEAM_OUTLANDER, 0x7E57C2, "an Outlander", "Outlander");

    companion object {
        fun of(team: String?): Faction? = entries.firstOrNull { it.team == team }

        fun crestPath(memory: String): String = "UI/Custom/Pages/Memories/categories/$memory.png"
    }
}

/** Kweebecs attack on every map; the defenders and the tag their spawn points carry depend on the map. */
object MapFactions {
    class Defenders(val faction: Faction, val spawnTag: String)

    private val DEFAULT = Defenders(Faction.TRORKS, WorldContract.SPAWN_TRORKS)

    /** Keyed by instance name. Canyon and Circus reuse their SPAWN_TRORKS points for the new factions. */
    private val BY_MAP = mapOf(
        "Runes" to DEFAULT,
        "Goblins" to Defenders(Faction.GOBLINS, WorldContract.SPAWN_GOBLIN),
        "Canyon" to Defenders(Faction.FERANS, WorldContract.SPAWN_TRORKS),
        "Circus" to Defenders(Faction.OUTLANDERS, WorldContract.SPAWN_TRORKS),
    )

    fun defendersFor(map: String): Defenders = BY_MAP[map] ?: DEFAULT

    /** The round's defending team name. */
    fun configure(ctx: RoundContext): String = ctx.round.defenders.faction.team

    fun spawnTag(round: Round, team: String): String =
        if (team == WorldContract.TEAM_KWEEBEC) WorldContract.SPAWN_KWEEBECS else round.defenders.spawnTag
}
