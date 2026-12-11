package gg.ginco.savethekweebecs

/** Economy tuning. The derivation of these numbers lives in docs/DESIGN.md (Economy). */
object Balance {
    /** Seconds between two defender paydays while the round is playing. */
    const val DEFENDER_INCOME_INTERVAL_SECONDS = 30

    /** Paydays in a full round. The last interval ends with the round, so it never pays. */
    const val DEFENDER_PAYDAYS = (WorldContract.ROUND_SECONDS - 1) / DEFENDER_INCOME_INTERVAL_SECONDS

    /** The share of a map's rescue coins a full-length round is expected to pay out to attackers. */
    const val EXPECTED_RESCUE_SHARE = 2.0 / 3.0

    /**
     * Coins one defender earns per payday: the average attacker's expected rescue
     * earnings over a full round, spread over its paydays. Fractions carry over
     * between paydays.
     */
    fun defenderIncomePerPayday(cages: Int, attackers: Int): Double =
        WorldContract.COINS_PER_RESCUE * cages * EXPECTED_RESCUE_SHARE /
            (DEFENDER_PAYDAYS * attackers.coerceAtLeast(1))
}
