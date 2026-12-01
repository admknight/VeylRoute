package com.admknight.veylroute

import org.junit.Assert.*
import org.junit.Test

class RoutingPolicyTest {
    @Test fun startupFailureReportsStageAndRequiresExplicitStop() {
        val message = RoutingPolicy.startupFailureLabel("IPv4 country database", "NotFoundException")
        assertTrue(message.contains("IPv4 country database"))
        assertTrue(message.contains("NotFoundException"))
        assertTrue(message.contains("Captured traffic remains blocked"))
        assertTrue(message.contains("Stop VPN before retrying"))
    }
    @Test fun neverTreatDevelopmentAsQualified() {
        assertFalse(RoutingPolicy.VPN_QUALIFIED)
    }
    @Test fun normalizeCountriesAndRejectConfigInjection() {
        assertEquals(setOf("US", "DE"), RoutingPolicy.countries("us, DE us"))
        assertTrue(RoutingPolicy.countries("").isEmpty())
        assertThrows(IllegalArgumentException::class.java) { RoutingPolicy.countries("US\nSocksPort 0") }
        assertThrows(IllegalArgumentException::class.java) { RoutingPolicy.countries("ZZ") }
    }
    @Test fun countryConfigurationRequiresGeoip() {
        assertThrows(IllegalArgumentException::class.java) { RoutingPolicy.torConfig(setOf("US"), null, null) }
        val cfg = RoutingPolicy.torConfig(setOf("US", "DE"), "/data/geoip", "/data/geoip6")
        assertTrue(cfg.contains("ExitNodes {de},{us}"))
        assertTrue(cfg.contains("SocksPort auto"))
        assertTrue(cfg.contains("HTTPTunnelPort 0"))
        assertFalse(RoutingPolicy.torConfig(emptySet(), null, null).contains("ExitNodes"))
        assertTrue(RoutingPolicy.torConfig(emptySet(), null, null).contains("MaxCircuitDirtiness 600\n"))
        assertTrue(RoutingPolicy.torConfig(emptySet(), null, null, BridgePolicy.DIRECT, emptyList(), emptyMap(), 60).contains("MaxCircuitDirtiness 3600\n"))
        assertEquals(10, ExitHoldPolicy.validate(7))
    }
    @Test fun requiresCircuitBootstrapAndLoopbackPort() {
        assertTrue(RoutingPolicy.torReady("NOTICE BOOTSTRAP PROGRESS=100 TAG=done", "1", 9050))
        assertFalse(RoutingPolicy.torReady("NOTICE BOOTSTRAP PROGRESS=10 TAG=conn", "1", 9050))
        assertFalse(RoutingPolicy.torReady("NOTICE BOOTSTRAP PROGRESS=100", "0", 9050))
        assertFalse(RoutingPolicy.torReady("PROGRESS=1000", "1", 9050))
        assertFalse(RoutingPolicy.torReady("PROGRESS=100", "1", null))
        assertEquals(9050, RoutingPolicy.loopbackPort("\"127.0.0.1:9050\""))
        assertNull(RoutingPolicy.loopbackPort("0.0.0.0:9050"))
        assertNull(RoutingPolicy.loopbackPort("\"127.0.0.1:9050\" \"0.0.0.0:9050\""))
    }
    @Test fun validatesBypassAndOwnUid() {
        assertEquals(setOf("com.example.app"), RoutingPolicy.validateBypass(setOf("com.example.app"), "com.admknight.veylroute"))
        assertThrows(IllegalArgumentException::class.java) { RoutingPolicy.validateBypass(setOf("com.admknight.veylroute"), "com.admknight.veylroute") }
        assertThrows(IllegalArgumentException::class.java) { RoutingPolicy.validateBypass(setOf("bad\nvalue"), "com.admknight.veylroute") }
    }
    @Test fun tunnelIsLocalAndUsesMappedDns() {
        val config = RoutingPolicy.tunnelConfig(9050)
        assertTrue(config.contains("address: 127.0.0.1"))
        assertTrue(config.contains("port: 9050"))
        assertTrue(config.contains("address: ${RoutingPolicy.DNS_IPV4}"))
        assertTrue(config.contains(RoutingPolicy.TUN_IPV6))
        assertThrows(IllegalArgumentException::class.java) { RoutingPolicy.tunnelConfig(0) }
    }
}
