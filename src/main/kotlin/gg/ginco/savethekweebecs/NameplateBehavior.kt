package gg.ginco.savethekweebecs

import com.hypixel.hytale.component.Ref
import com.hypixel.hytale.component.Store
import com.hypixel.hytale.protocol.Color
import com.hypixel.hytale.server.core.entity.nameplate.Nameplate
import com.hypixel.hytale.server.core.universe.PlayerRef
import com.hypixel.hytale.server.core.universe.world.storage.EntityStore

/**
 * Shows a player's team in their nameplate: `[Kweebecs] Name` in the team's
 * colour, painted as each member joins the round and again when it starts.
 */
class NameplateBehavior : GameBehavior("save-the-kweebecs-nameplates") {

    override val displayName = "Save the Kweebecs team nameplates"

    override fun onActivate(ctx: RoundContext) {
        ctx.onEvent<PlayerJoinedRoundEvent> { e -> paint(ctx.store, e.playerEntity) }
        ctx.onEvent<PhaseChangedEvent> { e ->
            if (e.new != Phase.Kind.PREPARING && e.new != Phase.Kind.PLAYING) return@onEvent
            for (player in ctx.players().all()) paint(ctx.store, player)
        }
    }

    override fun onDeactivate(ctx: RoundContext) {
        for (player in ctx.players().all()) clear(ctx.store, player)
    }

    private fun paint(store: Store<EntityStore>, player: Ref<EntityStore>) {
        val playerRef = store.getComponent(player, PlayerRef.getComponentType()) ?: return
        val team = Rounds.teamData(store, player)
        if (team == null) {
            setNameplate(store, player, playerRef.username, null)
            return
        }
        val color = Color((team.color shr 16).toByte(), (team.color shr 8).toByte(), team.color.toByte())
        setNameplate(store, player, "[${team.name}] ${playerRef.username}", color)
    }

    private fun clear(store: Store<EntityStore>, player: Ref<EntityStore>) {
        val playerRef = store.getComponent(player, PlayerRef.getComponentType()) ?: return
        setNameplate(store, player, playerRef.username, null)
    }

    private fun setNameplate(store: Store<EntityStore>, player: Ref<EntityStore>, text: String, color: Color?) {
        val nameplate = store.getComponent(player, Nameplate.getComponentType())
        if (nameplate == null) {
            store.addComponent(player, Nameplate.getComponentType(), Nameplate(text).apply { setColor(color) })
        } else {
            nameplate.setText(text)
            nameplate.setColor(color)
        }
    }
}
