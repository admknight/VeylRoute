package com.admknight.veylroute

/** Single-worker, bounded automatic bridge selection. The VPN must remain established
 * during every transition; this policy neither owns sockets nor enables forwarding. */
class AutomaticBridgeAttempts(
    available: Set<String>, previous: String?,
    private val attemptMillis: Long = 120_000L,
    private val drainMillis: Long = 15_000L
) {
    enum class Decision { WAIT, ADVANCE, EXHAUSTED, DRAIN_TIMEOUT }
    private val methods = TransportSelection.order(available, previous)
    private var index = 0
    private var deadline: Long? = null
    private var drainDeadline: Long? = null
    private var exhausted = false
    init { require(methods.isNotEmpty() && attemptMillis > 0 && drainMillis > 0) }
    val current: String get() = methods[index]
    val position: Int get() = index + 1
    val total: Int get() = methods.size
    val draining: Boolean get() = drainDeadline != null
    val canForward: Boolean get() = !draining && !exhausted

    fun initialConfig(config: String): String {
        val lines = config.lines()
        require(lines.count { it == "UseBridges 1" } == 1 && lines.none { it == "UseBridges 0" })
        val chosen = lines.filter { it.startsWith("Bridge $current ") }
        require(chosen.isNotEmpty())
        // Retain all previously validated local transport plugin listeners, but start Tor
        // with only the selected family's bridge lines.
        return lines.filter { !it.startsWith("Bridge ") || it.startsWith("Bridge $current ") }.joinToString("\n")
    }
    fun bridgeCommands(lines: List<String>): List<String> {
        val chosen = lines.filter { it.startsWith("$current ") }
        require(chosen.isNotEmpty())
        return listOf("UseBridges 1") + chosen.map { "Bridge $it" }
    }
    /** Pause the bootstrap budget during an observed underlying-network outage. */
    fun poll(now: Long, networkAvailable: Boolean, ready: Boolean): Decision {
        require(now >= 0)
        if (exhausted) return Decision.EXHAUSTED
        drainDeadline?.let { return if (now >= it) Decision.DRAIN_TIMEOUT else Decision.WAIT }
        if (!networkAvailable || ready) { deadline = null; return Decision.WAIT }
        val due = deadline ?: Math.addExact(now, attemptMillis).also { deadline = it }
        if (now < due) return Decision.WAIT
        if (index + 1 == methods.size) { exhausted = true; return Decision.EXHAUSTED }
        return Decision.ADVANCE
    }
    /** Called only after forwarding has stopped and Tor has accepted DisableNetwork=1. */
    fun beginAdvance(now: Long) {
        require(now >= 0 && !exhausted && !draining && index + 1 < methods.size)
        index++
        deadline = null
        drainDeadline = Math.addExact(now, drainMillis)
    }
    /** Called only after control reports zero circuits, then accepts DisableNetwork=0. */
    fun finishDrain() { check(draining && !exhausted); drainDeadline = null; deadline = null }
    fun fail() { exhausted = true; deadline = null; drainDeadline = null }
}
