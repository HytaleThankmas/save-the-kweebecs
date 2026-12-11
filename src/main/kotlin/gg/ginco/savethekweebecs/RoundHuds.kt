package gg.ginco.savethekweebecs

import com.hypixel.hytale.server.core.entity.entities.player.hud.CustomUIHud
import com.hypixel.hytale.server.core.ui.Anchor
import com.hypixel.hytale.server.core.ui.Value
import com.hypixel.hytale.server.core.ui.builder.UICommandBuilder
import com.hypixel.hytale.server.core.universe.PlayerRef
import java.util.UUID

class CountdownHud(playerRef: PlayerRef, private val kweebec: Boolean, private var shown: Int, private val defenders: String = WorldContract.TEAM_TRORK) :
    CustomUIHud(playerRef, UUID.randomUUID().toString()) {

    override fun build(ui: UICommandBuilder) {
        ui.append("SaveTheKweebecs/CountdownHud.ui")
        ui.set("#CrestKweebecs.Visible", kweebec)
        ui.set("#CrestTrorks.Visible", !kweebec && defenders == WorldContract.TEAM_TRORK)
        ui.set("#TeamName.Text", if (kweebec) "YOU ARE A KWEEBEC" else "YOU ARE ${Faction.of(defenders)?.member ?: "a defender"}".uppercase())
        ui.set("#TeamName.Style.TextColor", if (kweebec) "#B8F28A" else "#FF9A6B")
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

class GameHud(playerRef: PlayerRef, private var state: State) :
    CustomUIHud(playerRef, UUID.randomUUID().toString()) {

    /** [gain] is the recent coin increase shown under the balance, 0 for none. */
    data class State(val left: Int, val total: Int, val secondsLeft: Int, val coins: Int, val gain: Int = 0)

    override fun build(ui: UICommandBuilder) {
        ui.append("SaveTheKweebecs/GameHud.ui")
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
        ui.set("#Kweebecs.Text", "${s.left} / ${s.total}")
        ui.set("#Time.Text", "%d:%02d".format(s.secondsLeft / 60, s.secondsLeft % 60))
        ui.set("#Coins.Text", s.coins.toString())
        ui.set("#CoinsCaption.Text", if (s.gain > 0) "+${s.gain} COINS" else "COINS")
        ui.set("#CoinsCaption.Style.TextColor", if (s.gain > 0) "#FFD54F" else "#9FB0C4")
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
) : CustomUIHud(playerRef, UUID.randomUUID().toString()) {

    override fun build(ui: UICommandBuilder) {
        ui.append("SaveTheKweebecs/WinHud.ui")
        ui.set("#Crest.AssetPath",
            Faction.crestPath(if (kweebecsWon) "Kweebec" else Faction.of(defenders)?.memory ?: "Trork"))
        ui.set("#TitleKweebecs.Visible", kweebecsWon)
        ui.set("#TitleTrorks.Visible", !kweebecsWon && defenders == WorldContract.TEAM_TRORK)
        ui.set("#TitleGoblins.Visible", !kweebecsWon && defenders != WorldContract.TEAM_TRORK)
        ui.set("#TitleGoblins.Text", "${defenders.uppercase()} WIN!")
        ui.set("#Reason.Text",
            if (kweebecsWon) "Every caged kweebec was rescued!" else "Time ran out with kweebecs still caged.")
        ui.set("#Kills.Text", kills.toString())
        ui.set("#Rescues.Text", rescues.toString())
        ui.set("#Earned.Text", coins.toString())
        if (!kweebec) {
            ui.set("#RescuesStat.Visible", false)
            ui.setObject("#KillsStat.Anchor", statAnchor(130))
            ui.setObject("#EarnedStat.Anchor", statAnchor(390))
        }
    }

    private fun statAnchor(left: Int) = Anchor().apply {
        setTop(Value.of(0))
        setLeft(Value.of(left))
        setWidth(Value.of(260))
        setHeight(Value.of(120))
    }
}
