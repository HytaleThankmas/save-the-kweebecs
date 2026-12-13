package gg.ginco.savethekweebecs

import com.hypixel.hytale.event.EventPriority
import com.hypixel.hytale.protocol.packets.stream.StreamType
import com.hypixel.hytale.protocol.packets.voice.RelayedVoiceData
import com.hypixel.hytale.registry.Registration
import com.hypixel.hytale.server.core.modules.voice.PlayerVoiceFrame
import com.hypixel.hytale.server.core.modules.voice.VoiceModule
import com.hypixel.hytale.server.core.universe.Universe

/**
 * Team voice for rounds: a member's voice reaches every teammate in the round's world at full volume whatever the
 * distance, and no one else. Relayed frames carry no speaker position, which the client plays unattenuated, and they
 * skip the engine's proximity listener cap. The entity id keeps the speaking indicator above the speaker.
 *
 * Frames from admin-muted speakers, or with voice off server-wide, never reach the interceptor. The engine's death
 * rules are kept here: silenced speakers are not heard, and silenced listeners hear only when the server lets dead
 * players hear. Listeners who turned voice off, or muted or blocked the speaker, discard the frame in the client.
 */
object TeamVoice {
    private var registration: Registration? = null

    fun start() {
        registration = VoiceModule.get().addPlayerVoiceInterceptor(EventPriority.LAST, ::intercept)
    }

    fun stop() {
        registration?.unregister()
        registration = null
    }

    private fun intercept(frame: PlayerVoiceFrame) {
        val speaker = frame.speaker()
        val worldId = frame.worldId() ?: return
        val round = Round.of(Universe.get().getWorld(worldId) ?: return) ?: return
        if (!round.live) return
        val team = round.voiceTeamOf(speaker.uuid) ?: return
        frame.drop()
        if (frame.speakerDead()) return
        val voice = VoiceModule.get()
        val deadCanHear = voice.isDeadPlayersCanHear
        val relay = RelayedVoiceData().apply {
            speakerId = speaker.uuid
            entityId = frame.entityNetworkId()
            sequenceNumber = frame.sequenceNumber()
            timestamp = frame.timestamp()
            opusData = frame.opus()
        }
        for (listener in Universe.get().players) {
            if (listener.uuid == speaker.uuid || listener.worldUuid != worldId) continue
            if (round.voiceTeamOf(listener.uuid) !== team) continue
            if (!deadCanHear && voice.getPlayerState(listener.uuid)?.isSilenced == true) continue
            val channel = listener.packetHandler.getChannel(StreamType.Voice) ?: continue
            if (channel.isActive) channel.writeAndFlush(relay)
        }
    }
}
