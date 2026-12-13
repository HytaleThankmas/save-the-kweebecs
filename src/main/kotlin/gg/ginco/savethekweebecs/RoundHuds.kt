package gg.ginco.savethekweebecs

import com.hypixel.hytale.server.core.entity.entities.player.hud.CustomUIHud
import com.hypixel.hytale.server.core.ui.builder.UICommandBuilder
import com.hypixel.hytale.server.core.universe.PlayerRef
import java.util.UUID

/** Team colours and crests shared by the round HUDs. */
private object TeamLook {
    const val KWEEBEC_COLOR = 0x7CB342

    fun color(kweebec: Boolean, defenders: String): Int =
        if (kweebec) KWEEBEC_COLOR else (Faction.of(defenders) ?: Faction.TRORKS).color

    fun crest(kweebec: Boolean, defenders: String): String =
        Faction.crestPath(if (kweebec) "Kweebec" else (Faction.of(defenders) ?: Faction.TRORKS).memory)

    fun hex(rgb: Int): String = "#%06X".format(rgb and 0xFFFFFF)

    /** [rgb] mixed 40% toward white, so dark team colours stay readable as text on the dark HUD panels. */
    fun text(rgb: Int): String {
        fun lift(shift: Int) = (rgb shr shift and 0xFF).let { it + (0xFF - it) * 2 / 5 } shl shift
        return hex(lift(16) or lift(8) or lift(0))
    }
}

class CountdownHud(playerRef: PlayerRef, private val kweebec: Boolean, private var shown: Int, private val defenders: String = WorldContract.TEAM_TRORK) :
    CustomUIHud(playerRef, UUID.randomUUID().toString()) {

    override fun build(ui: UICommandBuilder) {
        ui.append("SaveTheKweebecs/CountdownHud.ui")
        val color = TeamLook.color(kweebec, defenders)
        ui.set("#TeamAccent.Background", TeamLook.hex(color))
        ui.set("#Crest.AssetPath", TeamLook.crest(kweebec, defenders))
        ui.set("#TeamName.Text", if (kweebec) "You are a Kweebec" else "You are ${Faction.of(defenders)?.member ?: "a defender"}")
        ui.set("#TeamName.Style.TextColor", TeamLook.text(color))
        ui.set("#TeamHint.Text", if (kweebec) "Free the caged kweebecs!" else "Keep the cages shut!")
        show(ui, shown)
    }

    /** 1..[MAX] shows that number, 0 shows "Go!". */
    fun set(n: Int) {
        if (n == shown) return
        shown = n
        val ui = UICommandBuilder()
        show(ui, n)
        update(false, ui)
    }

    private fun show(ui: UICommandBuilder, n: Int) {
        for (i in 1..MAX) ui.set("#Count$i.Visible", i == n)
        ui.set("#CountGo.Visible", n == 0)
        ui.set("#Caption.Visible", n != 0)
    }

    companion object {
        // One baked image per number; the art stops at 10.
        const val MAX = 10
    }
}

class GameHud(
    playerRef: PlayerRef,
    private val kweebec: Boolean,
    private val defenders: String,
    private var state: State,
) : CustomUIHud(playerRef, UUID.randomUUID().toString()) {

    /** [cages] holds one entry per cage site. [gain] is the recent coin increase shown next to the balance, 0 for none. */
    data class State(val cages: List<RoundState.Site>, val secondsLeft: Int, val coins: Int, val gain: Int = 0)

    override fun build(ui: UICommandBuilder) {
        ui.append("SaveTheKweebecs/GameHud.ui")
        val color = TeamLook.color(kweebec, defenders)
        ui.set("#TeamAccent.Background", TeamLook.hex(color))
        ui.set("#TeamName.Text", if (kweebec) WorldContract.TEAM_KWEEBEC else defenders)
        ui.set("#TeamName.Style.TextColor", TeamLook.text(color))
        values(ui, state)
    }

    fun set(next: State) {
        if (next == state) return
        state = next
        val ui = UICommandBuilder()
        values(ui, next)
        update(false, ui)
    }

    private fun values(ui: UICommandBuilder, s: State) {
        ui.set("#Kweebecs.Text", "${s.cages.count { it != RoundState.Site.SAVED }}/${s.cages.size}")
        // Saved cages first, so the pips fill up like a progress bar.
        val pips = if (s.cages.size <= PIPS) s.cages.sortedDescending() else emptyList()
        for (i in 1..PIPS) {
            val site = pips.getOrNull(i - 1)
            ui.set("#Pip$i.Visible", site != null)
            if (site != null) ui.set("#Pip$i.Background", PIP_COLORS.getValue(site))
        }
        ui.set("#Time.Text", "%d:%02d".format(s.secondsLeft / 60, s.secondsLeft % 60))
        ui.set("#Time.Style.TextColor", if (s.secondsLeft <= FINAL_SECONDS) "#FF6B5B" else "#FFFFFF")
        ui.set("#Coins.Text", s.coins.toString())
        ui.set("#CoinGain.Text", if (s.gain > 0) "+${s.gain}" else "")
        ui.set("#CoinGain.Visible", s.gain > 0)
    }

    private companion object {
        /** Pip elements in GameHud.ui. Rounds with more cages show the count alone. */
        const val PIPS = 12
        const val FINAL_SECONDS = 30
        val PIP_COLORS = mapOf(
            RoundState.Site.INTACT to "#5B6573",
            RoundState.Site.BROKEN to "#FFD54F",
            RoundState.Site.SAVED to TeamLook.hex(TeamLook.KWEEBEC_COLOR),
        )
    }
}

class WinHud(
    playerRef: PlayerRef,
    private val kweebec: Boolean,
    private val kweebecsWon: Boolean,
    private val kills: Int,
    private val rescues: Int,
    private val coins: Int,
    private val defenders: String = WorldContract.TEAM_TRORK,
    private val forfeited: Boolean = false,
) : CustomUIHud(playerRef, UUID.randomUUID().toString()) {

    override fun build(ui: UICommandBuilder) {
        ui.append("SaveTheKweebecs/WinHud.ui")
        val color = TeamLook.color(kweebecsWon, defenders)
        ui.set("#Accent.Background", TeamLook.hex(color))
        ui.set("#Crest.AssetPath", TeamLook.crest(kweebecsWon, defenders))
        ui.set("#Title.Text", "${if (kweebecsWon) WorldContract.TEAM_KWEEBEC else defenders} win!")
        ui.set("#Title.Style.TextColor", TeamLook.text(color))
        ui.set("#Reason.Text", when {
            forfeited -> "The opposing team left the round."
            kweebecsWon -> "Every caged kweebec was rescued!"
            else -> "Time ran out with kweebecs still caged."
        })
        ui.set("#Kills.Text", kills.toString())
        ui.set("#Rescues.Text", rescues.toString())
        ui.set("#Earned.Text", coins.toString())
        ui.set("#RescuesStat.Visible", kweebec)
    }
}
