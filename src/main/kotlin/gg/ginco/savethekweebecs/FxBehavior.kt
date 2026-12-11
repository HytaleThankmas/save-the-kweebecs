package gg.ginco.savethekweebecs

import com.hypixel.hytale.assetstore.map.AssetMapWithIndexes
import com.hypixel.hytale.builtin.audio.components.ForcedMusicTracker
import com.hypixel.hytale.component.Ref
import com.hypixel.hytale.component.Store
import com.hypixel.hytale.logger.HytaleLogger
import com.hypixel.hytale.protocol.Color
import com.hypixel.hytale.protocol.SoundCategory
import com.hypixel.hytale.protocol.packets.interface_.EventTitleStyle
import com.hypixel.hytale.server.core.Message
import com.hypixel.hytale.server.core.asset.type.entityeffect.config.EntityEffect
import com.hypixel.hytale.server.core.asset.type.entityeffect.config.OverlapBehavior
import com.hypixel.hytale.server.core.asset.type.musiccontainer.config.MusicContainer
import com.hypixel.hytale.server.core.asset.type.soundevent.config.SoundEvent
import com.hypixel.hytale.server.core.entity.effect.EffectControllerComponent
import com.hypixel.hytale.server.core.modules.entity.component.TransformComponent
import com.hypixel.hytale.server.core.universe.PlayerRef
import com.hypixel.hytale.server.core.universe.world.ParticleUtil
import com.hypixel.hytale.server.core.universe.world.SoundUtil
import com.hypixel.hytale.server.core.universe.world.storage.EntityStore
import com.hypixel.hytale.server.core.util.EventTitleUtil
import gg.ginco.minigame.behavior.GameBehavior
import gg.ginco.minigame.behavior.MinigameContext
import gg.ginco.minigame.component.EndReason
import gg.ginco.minigame.component.Phase
import gg.ginco.minigame.component.TeamData
import gg.ginco.minigame.component.TeamRef
import gg.ginco.minigame.event.PhaseChangedEvent
import gg.ginco.minigame.event.PlayerJoinedInstanceEvent
import gg.ginco.minigame.event.PlayerLeftInstanceEvent
import gg.ginco.minigame.util.PlayerSet
import gg.ginco.minigame.util.Teams
import org.joml.Vector3d
import kotlin.math.ceil
import kotlin.random.Random

/**
 * Round presentation: titles, sounds, the looping theme, countdown ticks and
 * ending fireworks. Kill and rescue effects are triggered by the gates through
 * the companion.
 */
class FxBehavior(ctx: MinigameContext) : GameBehavior("save-the-kweebecs-fx") {

    override val displayName = "Save the Kweebecs sounds, music and effects"

    private var lastSecond = -1

    override fun onActivate(ctx: MinigameContext) {
        ctx.onEvent<PhaseChangedEvent> { e ->
            if (e.instance != ctx.controllerRef) return@onEvent
            when (e.new) {
                Phase.Kind.PLAYING -> roundStarted(ctx)
                Phase.Kind.ENDING -> roundEnded(ctx)
                Phase.Kind.CLEANUP -> for (player in ctx.players().all()) stopMusic(ctx.store, player)
                else -> {}
            }
        }
        ctx.onEvent<PlayerJoinedInstanceEvent> { e ->
            if (e.instance != ctx.controllerRef || phase(ctx)?.kind != Phase.Kind.PLAYING) return@onEvent
            val player = e.playerEntity.takeIf { it.isValid && it.store === ctx.store } ?: return@onEvent
            startMusic(ctx.store, player)
        }
        ctx.onEvent<PlayerLeftInstanceEvent> { e ->
            if (e.instance != ctx.controllerRef) return@onEvent
            val player = e.playerEntity?.takeIf { it.isValid && it.store === ctx.store } ?: return@onEvent
            stopMusic(ctx.store, player)
        }
        tick(ctx)
    }

    override fun onDeactivate(ctx: MinigameContext) {
        for (player in ctx.players().all()) stopMusic(ctx.store, player)
    }

    // runLater drops the task once the behavior is deactivated, ending the loop.
    private fun tick(ctx: MinigameContext) {
        ctx.runLater(5L) {
            onClock(ctx)
            tick(ctx)
        }
    }

    private fun onClock(ctx: MinigameContext) {
        val phase = phase(ctx)
        if (phase == null || (phase.kind != Phase.Kind.COUNTDOWN && phase.kind != Phase.Kind.ENDING)) {
            lastSecond = -1
            return
        }
        val second = ceil(phase.seconds).toInt()
        if (second == lastSecond) return
        lastSecond = second
        if (phase.kind == Phase.Kind.COUNTDOWN) {
            if (second in 1..5 || (second > 0 && second % 10 == 0)) {
                forEachMember(ctx.store, ctx.controllerRef) { _, playerRef -> sound(playerRef, COUNTDOWN_TICK, SoundCategory.UI) }
            }
        } else {
            launchFireworks(ctx, phase)
        }
    }

    private fun roundStarted(ctx: MinigameContext) {
        forEachMember(ctx.store, ctx.controllerRef) { player, playerRef ->
            startMusic(ctx.store, player)
            val team = Rounds.team(ctx.store, player) ?: return@forEachMember
            val color = teamColor(ctx.store, player) ?: WHITE
            val (title, subtitle) = if (team == WorldContract.TEAM_KWEEBEC) {
                "Save the Kweebecs!" to "Break the cages and rescue every kweebec"
            } else {
                "Defend the cages!" to "Keep the kweebecs caged until time runs out"
            }
            EventTitleUtil.showEventTitleToPlayer(
                playerRef, Message.raw(title).color(color), Message.raw(subtitle),
                EventTitleStyle.Major, null, 4f, 0.5f, 1f)
            sound(playerRef, ROUND_START)
        }
    }

    private fun roundEnded(ctx: MinigameContext) {
        for (player in ctx.players().all()) stopMusic(ctx.store, player)
        val phase = phase(ctx) ?: return
        val kweebecsWon = kweebecsWon(phase) ?: return
        val winner = winningTeam(ctx, kweebecsWon)
        val winnerColor = teamHex(ctx, winner)
        forEachMember(ctx.store, ctx.controllerRef) { player, playerRef ->
            val team = Rounds.team(ctx.store, player) ?: return@forEachMember
            val subtitle = Message.raw("The $winner win!").color(winnerColor)
            if (team == winner) {
                EventTitleUtil.showEventTitleToPlayer(
                    playerRef, Message.raw("Victory!").color(GOLD).bold(true), subtitle,
                    EventTitleStyle.Major, null, 5f, 0.3f, 1f)
                sound(playerRef, VICTORY)
            } else {
                EventTitleUtil.showEventTitleToPlayer(
                    playerRef, Message.raw("Defeat").color(RED).bold(true), subtitle,
                    EventTitleStyle.Major, null, 5f, 0.3f, 1f)
                sound(playerRef, DEFEAT)
            }
        }
    }

    private fun launchFireworks(ctx: MinigameContext, phase: Phase) {
        val kweebecsWon = kweebecsWon(phase) ?: return
        val winner = winningTeam(ctx, kweebecsWon)
        val members = ctx.players().all()
        val winners = members.filter { Rounds.team(ctx.store, it) == winner }.shuffled().take(FIREWORKS_PER_SECOND)
        for (player in winners) {
            val position = ctx.store.getComponent(player, TransformComponent.getComponentType())?.position ?: continue
            val at = Vector3d(position.x + Random.nextDouble(-3.0, 3.0), position.y + 1.0, position.z + Random.nextDouble(-3.0, 3.0))
            val system = FIREWORKS.random()
            if (system == FIREWORK_TINTED) {
                ParticleUtil.spawnParticleEffect(system, at, 0f, 0f, 0f, 1f, FIREWORK_COLORS.random(), members, ctx.store)
            } else {
                ParticleUtil.spawnParticleEffect(system, at, members, ctx.store)
            }
        }
    }

    private fun phase(ctx: MinigameContext): Phase? =
        ctx.controllerRef.takeIf { it.isValid }?.let { ctx.store.getComponent(it, Phase.componentType) }

    private fun winningTeam(ctx: MinigameContext, kweebecsWon: Boolean): String =
        if (kweebecsWon) WorldContract.TEAM_KWEEBEC else Rounds.get(ctx.world.name)?.defenders ?: WorldContract.TEAM_TRORK

    private fun teamHex(ctx: MinigameContext, name: String): String =
        Teams.findByName(ctx.store, ctx.controllerRef, name)?.data?.let { hex(it.color) } ?: WHITE

    companion object {
        private val LOGGER = HytaleLogger.forEnclosingClass()

        private const val THEME = "Track_SaveTheKweebecs_Theme"
        private const val KILL = "SFX_SaveTheKweebecs_Kill"
        private const val KWEEBEC_SAVED = "SFX_SaveTheKweebecs_KweebecSaved"
        private const val VICTORY = "SFX_SaveTheKweebecs_Victory"
        private const val COUNTDOWN_TICK = "SFX_SaveTheKweebecs_CountdownTick"
        private const val ROUND_START = "SFX_Event_Goblin_Title"
        private const val DEFEAT = "SFX_Sleep_Fail"
        private const val PRISONER_GLOW = "SaveTheKweebecs_PrisonerGlow"
        private const val PRISONER_GLOW_SECONDS = 5f

        private const val FIREWORK_TINTED = "Firework_GS"
        private val FIREWORKS = listOf("Firework_Mix2", "Firework_Mix3", "Firework_Mix4", FIREWORK_TINTED)
        private val FIREWORK_COLORS = listOf(0xFF5252, 0xFFD740, 0x69F0AE, 0x40C4FF, 0xE040FB).map(::color)
        private const val FIREWORKS_PER_SECOND = 2
        private val LEAF_GREEN = color(0x6FBF3A)

        private const val GOLD = "#FFD54F"
        private const val RED = "#FF5252"
        private const val GRAY = "#BDBDBD"
        private const val WHITE = "#FFFFFF"

        /** Kill sound and title for the killer. Called by [KillCoinGate] on the world thread. */
        fun killed(store: Store<EntityStore>, killer: PlayerRef, victimRef: Ref<EntityStore>, victim: PlayerRef) {
            sound(killer, KILL)
            EventTitleUtil.showEventTitleToPlayer(
                killer, Message.raw("Kill!").color(RED).bold(true),
                Message.raw(victim.username).color(teamColor(store, victimRef) ?: WHITE),
                EventTitleStyle.Default, null, 1.5f, 0.1f, 0.4f)
        }

        /**
         * Rescue sound, a leaf puff at the prisoner, a chat line and a short glow on every
         * prisoner still caged. Called by [RescueGate] on the world thread before
         * [prisonerRef] is removed. Never throws: presentation must not block the rescue.
         */
        fun rescued(store: Store<EntityStore>, session: Rounds.Session, rescuerRef: Ref<EntityStore>, prisonerRef: Ref<EntityStore>) {
            try {
                val members = PlayerSet(store, session.controller).all()
                val rescuer = store.getComponent(rescuerRef, PlayerRef.getComponentType())
                if (rescuer != null) sound(rescuer, KWEEBEC_SAVED)
                store.getComponent(prisonerRef, TransformComponent.getComponentType())?.position?.let { position ->
                    val at = Vector3d(position.x, position.y + 0.8, position.z)
                    ParticleUtil.spawnParticleEffect("Block_Break_Leaves", at, 0f, 0f, 0f, 1.5f, LEAF_GREEN, members, store)
                    ParticleUtil.spawnParticleEffect("Teleport", at, members, store)
                }
                glowRemaining(store, prisonerRef)
                val left = session.state.remaining()
                val name = rescuer?.username ?: "Someone"
                PlayerSet(store, session.controller).sendMessage(Message.join(
                    Message.raw(name).color(teamColor(store, rescuerRef) ?: WHITE).bold(true),
                    Message.raw(" rescued a kweebec! ").color(GOLD),
                    Message.raw(if (left == 1) "1 kweebec left." else "$left kweebecs left.").color(GRAY),
                ))
            } catch (failure: Exception) {
                LOGGER.atWarning().withCause(failure).log("Rescue effects failed")
            }
        }

        /** The player's team color as a chat hex, or null without a team. */
        fun teamColor(store: Store<EntityStore>, player: Ref<EntityStore>): String? {
            if (!player.isValid || player.store !== store) return null
            val teamRef = store.getComponent(player, TeamRef.componentType)?.teamRef?.takeIf { it.isValid } ?: return null
            return store.getComponent(teamRef, TeamData.componentType)?.let { hex(it.color) }
        }

        private fun glowRemaining(store: Store<EntityStore>, rescued: Ref<EntityStore>) {
            val effect = EntityEffect.getAssetMap().getAsset(PRISONER_GLOW) ?: return
            val prisoners = mutableListOf<Ref<EntityStore>>()
            BlockGate.forEachAlivePrisoner(store, store.externalData.world.name) { npcRef, _ ->
                if (npcRef != rescued) prisoners.add(npcRef)
            }
            for (npcRef in prisoners) {
                if (!npcRef.isValid) continue
                store.getComponent(npcRef, EffectControllerComponent.getComponentType())
                    ?.addEffect(npcRef, effect, PRISONER_GLOW_SECONDS, OverlapBehavior.OVERWRITE, store)
            }
        }

        private fun startMusic(store: Store<EntityStore>, player: Ref<EntityStore>) {
            val index = MusicContainer.getAssetMap().getIndex(THEME)
            if (index == AssetMapWithIndexes.NOT_FOUND) return
            store.getComponent(player, ForcedMusicTracker.getComponentType())?.currentContainerIndex = index
        }

        private fun stopMusic(store: Store<EntityStore>, player: Ref<EntityStore>) {
            if (!player.isValid || player.store !== store) return
            val tracker = store.getComponent(player, ForcedMusicTracker.getComponentType()) ?: return
            if (tracker.currentContainerIndex == MusicContainer.getAssetMap().getIndex(THEME)) {
                tracker.currentContainerIndex = MusicContainer.EMPTY_ID
            }
        }

        private fun sound(playerRef: PlayerRef, id: String, category: SoundCategory = SoundCategory.SFX) {
            val index = SoundEvent.getAssetMap().getIndex(id)
            if (index == AssetMapWithIndexes.NOT_FOUND) return
            SoundUtil.playSoundEvent2dToPlayer(playerRef, index, category)
        }

        private fun forEachMember(store: Store<EntityStore>, controller: Ref<EntityStore>, action: (Ref<EntityStore>, PlayerRef) -> Unit) {
            for (player in PlayerSet(store, controller).all()) {
                val playerRef = store.getComponent(player, PlayerRef.getComponentType()) ?: continue
                action(player, playerRef)
            }
        }

        private fun kweebecsWon(phase: Phase): Boolean? = when (phase.reason) {
            EndReason.WIN_CONDITION -> true
            EndReason.TIMEOUT -> false
            else -> null
        }

        private fun hex(rgb: Int): String = "#%06X".format(rgb and 0xFFFFFF)

        private fun color(rgb: Int): Color =
            Color((rgb shr 16 and 0xFF).toByte(), (rgb shr 8 and 0xFF).toByte(), (rgb and 0xFF).toByte())
    }
}
