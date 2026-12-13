package gg.ginco.savethekweebecs

import com.hypixel.hytale.event.IBaseEvent
import com.hypixel.hytale.server.core.plugin.JavaPlugin
import com.hypixel.hytale.server.core.universe.PlayerRef
import com.hypixel.hytale.server.core.universe.world.World
import java.util.UUID
import java.util.function.Consumer
import java.util.logging.Level

/**
 * Starts rounds from GamesUI (plugin Melodic:ThankmasGames, an optional dependency). Its
 * GameStartEvent is resolved by name through the plugin class loader, so this plugin builds
 * and loads without GamesUI. The event fires on the host server once every launched player has
 * arrived in the map's instance, or at the launch deadline with enough of them. Until then
 * [WaitingRoom] holds the arrivals.
 */
object GamesUi {
    private const val EVENT_CLASS = "com.melodic.thankmasgames.GameStartEvent"

    /** Returns false when GamesUI is not installed. */
    fun register(plugin: JavaPlugin): Boolean {
        val eventClass = try {
            Class.forName(EVENT_CLASS, true, plugin.javaClass.classLoader)
        } catch (_: ClassNotFoundException) {
            return false
        } catch (_: LinkageError) {
            return false
        }
        val getMap = eventClass.getMethod("getMap")
        val getWorld = eventClass.getMethod("getWorld")
        val getPlayers = eventClass.getMethod("getPlayers")
        val getInstance = getMap.returnType.getMethod("getInstance")
        val getGame = getMap.returnType.getMethod("getGame")
        val getParties = eventClass.methods.firstOrNull { it.name == "getParties" && it.parameterCount == 0 }

        @Suppress("UNCHECKED_CAST")
        plugin.eventRegistry.registerGlobal(eventClass as Class<in IBaseEvent<Void>>, Consumer<IBaseEvent<Void>> { event ->
            try {
                val map = getMap.invoke(event)
                val instance = getInstance.invoke(map) as String
                if (!WorldContract.isOurGame(instance, getGame.invoke(map) as String)) return@Consumer
                val world = getWorld.invoke(event) as World
                val players = (getPlayers.invoke(event) as List<*>).filterIsInstance<PlayerRef>()
                val parties = (getParties?.invoke(event) as? List<*>).orEmpty()
                    .map { party -> (party as? List<*>).orEmpty().filterIsInstance<UUID>() }
                world.execute {
                    if (Round.start(world, instance, players, parties) == null) {
                        plugin.logger.at(Level.WARNING).log("%s already runs a round; ignoring the GamesUI start", world.name)
                    }
                }
            } catch (failure: Exception) {
                plugin.logger.at(Level.SEVERE).withCause(failure).log("Could not start a round from GamesUI")
            }
        })
        return true
    }
}
