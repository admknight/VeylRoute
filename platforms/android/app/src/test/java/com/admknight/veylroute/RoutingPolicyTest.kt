package com.admknight.veylroute

import org.junit.Assert.*
import org.junit.Test

class RoutingPolicyTest {
    @Test fun unsafeConnectionIsAlwaysBlocked() {
        for (engine in listOf(false, true)) for (consent in listOf(false, true))
            for (tunnel in listOf(false, true))
                assertFalse(RoutingPolicy.canConnect(engine, consent, tunnel))
    }

    @Test fun falseReadinessIsNeverPresented() {
        assertFalse(RoutingPolicy.ENGINE_AVAILABLE)
        assertFalse(RoutingPolicy.VPN_QUALIFIED)
        assertFalse(RoutingPolicy.UPDATES_ENABLED)
        assertFalse(RoutingPolicy.appSelectionAvailable())
        assertTrue(RoutingPolicy.stateLabel(false).contains("unavailable"))
    }
}
