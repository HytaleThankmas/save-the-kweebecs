package gg.ginco.savethekweebecs

import java.util.UUID

/** One instance's rules and ledger. Mutations belong to its world thread. */
class RoundState(private val clock: () -> Long = System::nanoTime) {
    enum class Site { INTACT, BROKEN, SAVED }
    enum class Result { KWEEBECS, TRORKS, ABANDONED }
    private val sites = linkedMapOf<String, Site>()
    private val prisoners = mutableMapOf<UUID, String>()
    private val balances = mutableMapOf<UUID, Int>()
    private var ready = false
    private var closed = false
    private var deadline: Long? = null
    var result: Result? = null
        private set
    /** True when [result] came from [forfeit] rather than the objective or the clock. */
    var forfeited = false
        private set

    @Synchronized
    fun initialize(ids: List<String>, spawn: (String) -> UUID, rollback: () -> Unit) {
        check(!ready && !closed && sites.isEmpty())
        require(ids.isNotEmpty() && ids.distinct().size == ids.size)
        try {
            for (id in ids) {
                val uuid = spawn(id)
                check(uuid !in prisoners) { "Duplicate prisoner UUID" }
                sites[id] = Site.INTACT
                prisoners[uuid] = id
            }
            ready = true
        } catch (failure: Throwable) {
            close()
            try { rollback() } catch (cleanup: Throwable) { failure.addSuppressed(cleanup) }
            throw failure
        }
    }

    @Synchronized
    fun isReady(): Boolean = ready && !closed

    @Synchronized
    fun start(seconds: Int): Boolean {
        require(seconds > 0)
        if (!ready || closed || deadline != null || result != null) return false
        deadline = clock() + seconds * 1_000_000_000L
        return true
    }

    @Synchronized
    fun expire(): Result? {
        if (!closed && result == null && deadline?.let { clock() >= it } == true) result = Result.TRORKS
        return result
    }

    /** Ends a live round because a team has no connected members left. */
    @Synchronized
    fun forfeit(winner: Result): Boolean {
        if (!playing()) return false
        result = winner
        forfeited = true
        return true
    }

    @Synchronized
    fun playing(): Boolean = ready && !closed && deadline != null && expire() == null
    @Synchronized
    fun secondsLeft(): Int = deadline?.let { ((it - clock()).coerceAtLeast(0) + 999_999_999L).div(1_000_000_000L).toInt() } ?: 0
    @Synchronized
    fun siteOf(uuid: UUID): String? = prisoners[uuid]
    @Synchronized
    fun snapshot(): Map<String, Site> = sites.toMap()
    @Synchronized
    fun remaining(): Int = sites.values.count { it != Site.SAVED }
    @Synchronized
    fun breakCage(id: String): Boolean {
        if (!playing() || sites[id] != Site.INTACT) return false
        sites[id] = Site.BROKEN
        return true
    }

    /** Called only after the adapter revalidates both entities and membership. */
    @Synchronized
    fun rescue(uuid: UUID, eligible: () -> Boolean = { true }): Boolean {
        val id = prisoners[uuid] ?: return false
        if (!playing() || sites[id] != Site.BROKEN || !eligible()) return false
        sites[id] = Site.SAVED
        if (remaining() == 0) result = Result.KWEEBECS
        return true
    }

    @Synchronized
    fun balance(uuid: UUID): Int = balances[uuid] ?: 0
    @Synchronized
    fun earn(uuid: UUID, amount: Int) {
        require(amount > 0)
        check(!closed)
        balances[uuid] = Math.addExact(balance(uuid), amount)
    }

    /** Charge only after successful synchronous inventory delivery on the world thread. */
    @Synchronized
    fun purchase(uuid: UUID, cost: Int, deliver: () -> Boolean): Boolean {
        require(cost > 0)
        if (!playing() || balance(uuid) < cost) return false
        if (!deliver()) return false
        balances[uuid] = balance(uuid) - cost
        return true
    }

    @Synchronized
    fun close() {
        closed = true
        ready = false
        sites.clear()
        prisoners.clear()
        balances.clear()
    }
}
