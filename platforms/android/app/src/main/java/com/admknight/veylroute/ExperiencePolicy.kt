package com.admknight.veylroute

/** Session-only sampled counters. Native resets or counter discontinuities never create fake bytes. */
internal data class SessionTraffic(val sent: Long, val received: Long) {
    init { require(sent >= 0 && received >= 0) }
}

internal class SessionTrafficCounter {
    private var previous: SessionTraffic? = null
    private var total = SessionTraffic(0L, 0L)
    private fun add(a: Long, b: Long): Long = if (Long.MAX_VALUE - a < b) Long.MAX_VALUE else a + b
    @Synchronized fun beginTunnel() { previous = SessionTraffic(0L, 0L) }
    @Synchronized fun endTunnel() { previous = null }
    @Synchronized fun sample(raw: SessionTraffic): SessionTraffic? {
        val last = previous ?: return null
        val sent = if (raw.sent >= last.sent) raw.sent - last.sent else 0L
        val received = if (raw.received >= last.received) raw.received - last.received else 0L
        total = SessionTraffic(add(total.sent, sent), add(total.received, received))
        previous = raw
        return total
    }
}

/** Seven taps in the same short sequence; no persistent unlock or hidden setting. */
internal class NexusUnlock(private val maxGapMillis: Long = 1800L) {
    private var count = 0
    private var last: Long? = null
    init { require(maxGapMillis > 0L) }
    fun tap(now: Long): Boolean {
        require(now >= 0L)
        val earlier = last
        if (earlier == null || now < earlier || now - earlier > maxGapMillis) count = 0
        last = now
        count++
        if (count < 7) return false
        count = 0
        last = null
        return true
    }
}

/** A failed or non-Tor check never presents an unverified IP as a confirmed Tor exit. */
internal object ExitProbeDisplay {
    fun ip(result: ExitResult): String = if (result.isTor) result.ip else "Not confirmed"
    fun summary(result: ExitResult, afterCircuit: Boolean, previous: String): String =
        (if (result.isTor) "Tor check reports Tor exit." else "Tor check did not recognize this exit.") +
            (if (result.isTor && afterCircuit && previous !in setOf("Not checked","Not confirmed"))
                " Previous IP: $previous; current IP: ${result.ip}." else "") +
            " This checks the SOCKS path only, not device DNS or VPN leakage."
}
