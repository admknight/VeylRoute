package com.admknight.veylroute

import org.junit.Test

class ExperiencePolicyTest {
    @Test fun samplesAccumulateWithoutDoubleCounting() {
        val c = SessionTrafficCounter(); c.beginTunnel()
        check(c.sample(SessionTraffic(20, 40)) == SessionTraffic(20, 40))
        check(c.sample(SessionTraffic(20, 40)) == SessionTraffic(20, 40))
        check(c.sample(SessionTraffic(35, 55)) == SessionTraffic(35, 55))
    }
    @Test fun newTunnelDoesNotDiscardSessionTotals() {
        val c = SessionTrafficCounter(); c.beginTunnel(); c.sample(SessionTraffic(10,20)); c.endTunnel()
        check(c.sample(SessionTraffic(200,300)) == null)
        c.beginTunnel()
        check(c.sample(SessionTraffic(7,9)) == SessionTraffic(17,29))
    }
    @Test fun counterDiscontinuityNeverFabricatesBytes() {
        val c = SessionTrafficCounter(); c.beginTunnel(); c.sample(SessionTraffic(100,200))
        check(c.sample(SessionTraffic(5,210)) == SessionTraffic(100,210))
        check(c.sample(SessionTraffic(7,215)) == SessionTraffic(102,215))
    }
    @Test fun saturatedTotalsDoNotOverflow() {
        val c = SessionTrafficCounter(); c.beginTunnel(); c.sample(SessionTraffic(Long.MAX_VALUE,Long.MAX_VALUE))
        c.endTunnel(); c.beginTunnel()
        check(c.sample(SessionTraffic(1,1)) == SessionTraffic(Long.MAX_VALUE,Long.MAX_VALUE))
    }
    @Test fun sevenVersionTapsUnlockExactlyOnce() {
        val unlock = NexusUnlock()
        repeat(6) { check(!unlock.tap(it * 100L)) }
        check(unlock.tap(600L))
        check(!unlock.tap(700L))
    }
    @Test fun pausedSequenceDoesNotUnlock() {
        val unlock = NexusUnlock()
        repeat(6) { check(!unlock.tap(it * 100L)) }
        check(!unlock.tap(5000L))
        repeat(5) { check(!unlock.tap(5100L + it * 100L)) }
        check(unlock.tap(5600L))
    }
}
