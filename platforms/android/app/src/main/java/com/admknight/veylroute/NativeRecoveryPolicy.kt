package com.admknight.veylroute

/** Pure bounded supervisor. A replacement is never authorized without retirement proof. */
internal class NativeRecoveryPolicy(
    private val delays: List<Long> = listOf(1_000L, 3_000L, 9_000L),
    private val retirementTimeout: Long = 15_000L
) {
    enum class State { ACTIVE, RETIRING, BACKOFF, TERMINAL }
    enum class Decision { WAIT, RESTART, DISABLED, EXHAUSTED, RETIREMENT_UNCONFIRMED }
    var state = State.ACTIVE
        private set
    var restarts = 0
        private set
    private var deadline = 0L
    private var retryAllowed = false
    init { require(delays.isNotEmpty() && delays.all { it > 0 } && retirementTimeout > 0) }

    fun fail(now: Long, allowed: Boolean): Boolean {
        require(now >= 0)
        if (state != State.ACTIVE) return false
        retryAllowed = allowed
        deadline = Math.addExact(now, retirementTimeout)
        state = State.RETIRING
        return true
    }

    fun poll(now: Long, retired: Boolean, forwardingStopped: Boolean, networkAvailable: Boolean): Decision {
        require(now >= 0)
        if (state == State.RETIRING) {
            if (!retired || !forwardingStopped) {
                if (now >= deadline) {
                    state = State.TERMINAL
                    return Decision.RETIREMENT_UNCONFIRMED
                }
                return Decision.WAIT
            }
            if (!retryAllowed || restarts >= delays.size) {
                state = State.TERMINAL
                return if (!retryAllowed) Decision.DISABLED else Decision.EXHAUSTED
            }
            deadline = Math.addExact(now, delays[restarts])
            state = State.BACKOFF
        }
        if (state == State.BACKOFF && now >= deadline && networkAvailable && retired && forwardingStopped) {
            restarts++
            state = State.ACTIVE
            return Decision.RESTART
        }
        return Decision.WAIT
    }
}
