package gg.ginco.savethekweebecs

import com.hypixel.hytale.builtin.points.PointsPlugin

/** Keep two teams: a map with SPAWN_GOBLIN points replaces its Trork defenders. */
object MapFactions {
    fun configure(ctx: RoundContext): String {
        val points = ctx.store.getResource(PointsPlugin.get().managerResourceType)
        val goblinSpawns = points.getPointsWithTags(WorldContract.SPAWN_GOBLIN).filter { it.isEnabled }
        if (goblinSpawns.isEmpty()) return WorldContract.TEAM_TRORK
        val data = requireNotNull(ctx.round.team(WorldContract.TEAM_TRORK)) { "Goblin map is missing the defender team" }
        data.name = WorldContract.TEAM_GOBLIN
        data.color = 0x83B84D
        return data.name
    }
}
