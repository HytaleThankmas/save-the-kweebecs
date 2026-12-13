package gg.ginco.savethekweebecs

import com.hypixel.hytale.builtin.points.PointsPlugin
import com.hypixel.hytale.builtin.triggervolumes.TriggerVolumesPlugin
import com.hypixel.hytale.builtin.triggervolumes.manager.VolumeEntry
import com.hypixel.hytale.builtin.triggervolumes.shape.BoxShape
import com.hypixel.hytale.math.vector.Rotation3f
import com.hypixel.hytale.server.core.universe.world.World
import org.joml.Vector3d
import kotlin.math.floor

/**
 * World-contract markers read from the map itself: box trigger volumes (builtin TriggerVolumes)
 * and points (builtin Points). A marker's type is a bare tag key with no value (`{"CAGE": ""}`);
 * the older `{"minigame": "CAGE"}` form is still read. See docs/MAP_AUTHORING.md.
 */
object Regions {
    private const val LEGACY_TAG = "minigame"

    data class RegionInfo(
        val id: String,
        val type: String,
        val minX: Double, val minY: Double, val minZ: Double,
        val maxX: Double, val maxY: Double, val maxZ: Double,
    ) {
        fun containsBlockCenter(x: Int, y: Int, z: Int): Boolean =
            x + 0.5 in minX..maxX && y + 0.5 in minY..maxY && z + 0.5 in minZ..maxZ

        // The volume bottom can sit in the floor block or at its surface.
        fun floorCells(): IntProgression = floor(minY).toInt().let { it downTo it - 1 }
        fun cageLoadCells(): IntRange = floorCells().let { it.last..it.first + 1 }

        fun center(): Vector3d = Vector3d((minX + maxX) * 0.5, (minY + maxY) * 0.5, (minZ + maxZ) * 0.5)
    }

    data class SpawnPoint(val position: Vector3d, val rotation: Rotation3f?)

    /** Box volumes of [type] in [world], sorted by id. */
    fun regionsOf(world: World, type: String): List<RegionInfo> {
        val manager = world.entityStore.store.getResource(TriggerVolumesPlugin.get().managerResourceType)
        return manager.getVolumes()
            .filter { typeOf(it) == type }
            .mapNotNull { entry ->
                val box = entry.shape as? BoxShape ?: return@mapNotNull null
                val origin = entry.position
                RegionInfo(
                    entry.id, type,
                    origin.x + box.min.x, origin.y + box.min.y, origin.z + box.min.z,
                    origin.x + box.max.x, origin.y + box.max.y, origin.z + box.max.z,
                )
            }
            .sortedBy { it.id }
    }

    /** Spawn targets tagged [type]: volume centers first, then points with their facing, each by id. */
    fun spawnPointsOf(world: World, type: String): List<SpawnPoint> {
        val out = regionsOf(world, type).mapTo(mutableListOf()) { SpawnPoint(it.center(), null) }
        val points = world.entityStore.store.getResource(PointsPlugin.get().managerResourceType)
        points.getPointsWithTags(type).sortedBy { it.id }
            .forEach { out.add(SpawnPoint(Vector3d(it.position), it.transform.rotation)) }
        return out
    }

    /** The builtin persists a valueless tag as the literal "Empty". */
    private fun typeOf(volume: VolumeEntry): String? {
        volume.rawTags[LEGACY_TAG]?.takeUnless(::isNoValue)?.let { return it }
        return volume.rawTags.entries.firstOrNull { it.key != LEGACY_TAG && isNoValue(it.value) }?.key
    }

    private fun isNoValue(value: String): Boolean = value.isBlank() || value.equals("Empty", ignoreCase = true)
}
