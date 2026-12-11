package gg.ginco.savethekweebecs

import com.hypixel.hytale.builtin.points.PointsPlugin
import gg.ginco.minigame.behavior.MinigameContext
import gg.ginco.minigame.component.TeamData
import gg.ginco.minigame.util.Regions
import gg.ginco.minigame.util.Teams

/** Keep two teams: a map with SPAWN_GOBLIN points replaces its Trork defenders. */
object MapFactions {
    fun configure(ctx: MinigameContext): String {
        val points = ctx.store.getResource(PointsPlugin.get().managerResourceType)
        val goblinSpawns = points.getPointsWithTags(WorldContract.SPAWN_GOBLIN).filter { it.isEnabled }
        if (goblinSpawns.isEmpty()) return WorldContract.TEAM_TRORK
        // Framework initial spawning derives SPAWN_GOBLINS from the team name.
        // Alias the author-facing singular tag through PointManager so its tag index stays current.
        for (point in goblinSpawns) points.setTag(point.id, Regions.spawnTypeFor(WorldContract.TEAM_GOBLIN), "")
        val defenders = requireNotNull(Teams.findByName(ctx.store, ctx.controllerRef, WorldContract.TEAM_TRORK)) {
            "Goblin map is missing the defender team"
        }
        val data = requireNotNull(ctx.store.getComponent(defenders.ref, TeamData.componentType))
        data.name = WorldContract.TEAM_GOBLIN
        data.color = 0x83B84D
        return data.name
    }
}
