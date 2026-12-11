package gg.ginco.savethekweebecs

/** Phase protection applies to every damage source, including falls, fire and lingering projectiles. */
object CombatRules {
    fun blocksDamage(playing: Boolean, attackerTeam: String? = null, victimTeam: String? = null): Boolean =
        !playing || (attackerTeam != null && attackerTeam == victimTeam)
}
