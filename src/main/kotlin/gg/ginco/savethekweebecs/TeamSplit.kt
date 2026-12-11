package gg.ginco.savethekweebecs

import java.util.UUID
import kotlin.random.Random

/**
 * Splits a starting roster into two teams that differ by at most one player. Parties stay on one
 * team when the sizes allow it; a party larger than half the roster is cut into team sized pieces.
 * Group order is shuffled, so the same lobby does not get the same teams every round.
 */
object TeamSplit {
    fun split(players: List<UUID>, parties: List<List<UUID>>, random: Random = Random.Default): List<List<UUID>> {
        val roster = players.distinct()
        if (roster.isEmpty()) return listOf(emptyList(), emptyList())
        val inRoster = roster.toHashSet()
        val cap = (roster.size + 1) / 2
        val grouped = HashSet<UUID>()
        val groups = ArrayList<List<UUID>>()
        for (party in parties) {
            val members = party.filter { it in inRoster && grouped.add(it) }
            if (members.isNotEmpty()) groups += members.chunked(cap)
        }
        roster.filter { it !in grouped }.forEach { groups += listOf(it) }
        groups.shuffle(random)
        groups.sortByDescending { it.size }

        val groupOf = HashMap<UUID, Int>()
        groups.forEachIndexed { index, group -> group.forEach { groupOf[it] = index } }
        val teams = listOf(ArrayList<UUID>(), ArrayList())
        for (group in groups) {
            val (a, b) = teams
            val target = when {
                a.size < b.size -> a
                b.size < a.size -> b
                random.nextBoolean() -> a
                else -> b
            }
            target += group
        }
        while (true) {
            val larger = teams.maxBy { it.size }
            val smaller = teams.minBy { it.size }
            if (larger.size - smaller.size <= 1) break
            val onLarger = larger.groupingBy { groupOf.getValue(it) }.eachCount()
            val moved = larger.minBy { onLarger.getValue(groupOf.getValue(it)) }
            larger -= moved
            smaller += moved
        }
        return teams
    }
}
