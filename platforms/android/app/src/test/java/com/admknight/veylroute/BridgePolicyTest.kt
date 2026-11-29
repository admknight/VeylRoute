package com.admknight.veylroute

import org.junit.Assert.*
import org.junit.Test

class BridgePolicyTest {
    private val cert = java.util.Base64.getEncoder().withoutPadding().encodeToString(ByteArray(52))
    private val fp = "A".repeat(40)
    private val line = "obfs4 192.0.2.1:443 $fp cert=$cert iat-mode=0"

    @Test fun acceptsFullLineAndOptionalBridgePrefix() {
        assertEquals(listOf(line), BridgePolicy.parse("$line\nBridge $line"))
    }
    @Test fun rejectsInjectionBadAddressAndIncompleteLines() {
        assertThrows(IllegalArgumentException::class.java) { BridgePolicy.parse("$line\nSocksPort 0") }
        assertThrows(IllegalArgumentException::class.java) { BridgePolicy.parse(line.replace("192.0.2.1", "192.0.2.999")) }
        assertThrows(IllegalArgumentException::class.java) { BridgePolicy.parse(line.replace("iat-mode=0", "iat-mode=9")) }
        assertThrows(IllegalArgumentException::class.java) { BridgePolicy.parse("obfs4 192.0.2.1:443") }
    }
    @Test fun bridgeModeCannotFallbackToDirect() {
        assertThrows(IllegalArgumentException::class.java) { BridgePolicy.torLines(BridgePolicy.OBFS4, listOf(line), null) }
        assertThrows(IllegalArgumentException::class.java) { BridgePolicy.torLines(BridgePolicy.OBFS4, emptyList(), 9001) }
        val config = RoutingPolicy.torConfig(emptySet(), null, null, BridgePolicy.OBFS4, listOf(line), 9001)
        assertTrue(config.contains("UseBridges 1"))
        assertTrue(config.contains("ClientTransportPlugin obfs4 socks5 127.0.0.1:9001"))
        assertTrue(config.contains("Bridge $line"))
        assertFalse(config.contains("UseBridges 0"))
        assertEquals(listOf("UseBridges 0"), BridgePolicy.torLines(BridgePolicy.DIRECT, emptyList(), null))
    }
    @Test fun selectedAppsModeCannotBeEmptyOrIncludeEngine() {
        assertThrows(IllegalArgumentException::class.java) { RoutingPolicy.routedPackages(RoutingPolicy.SELECTED_APPS, emptySet(), "com.admknight.veylroute") }
        assertThrows(IllegalArgumentException::class.java) { RoutingPolicy.routedPackages(RoutingPolicy.SELECTED_APPS, setOf("com.admknight.veylroute"), "com.admknight.veylroute") }
        assertEquals(setOf("com.example.app"), RoutingPolicy.routedPackages(RoutingPolicy.SELECTED_APPS, setOf("com.example.app"), "com.admknight.veylroute"))
        assertEquals(emptySet<String>(), RoutingPolicy.routedPackages(RoutingPolicy.SYSTEM_WIDE, emptySet(), "com.admknight.veylroute"))
    }
}
