package com.admknight.veylroute

/** Freshness is separate from relay count; a stale/missing snapshot never means zero. */
data class ExitAvailability(val counts: Map<String, Int>, val publishedAt: Long, val fetchedAt: Long) {
    init { require(publishedAt > 0 && fetchedAt > 0 && counts.values.all { it >= 0 }) }
    fun fresh(now: Long): Boolean = publishedAt <= now + 300_000L && fetchedAt <= now + 300_000L && now - publishedAt <= 6 * 3_600_000L && now - fetchedAt <= 6 * 3_600_000L
    fun count(code: String, now: Long): Int? = if (fresh(now)) counts[code] ?: 0 else null
    fun unavailable(codes: Set<String>, now: Long): Set<String> = codes.filterTo(mutableSetOf()) { count(it, now) == 0 }
}
