package com.admknight.veylroute

import org.junit.Assert.*
import org.junit.Test

class ConsolidatedPolicyTest {
    private val cert = java.util.Base64.getEncoder().withoutPadding().encodeToString(ByteArray(52))
    private val fp = "A".repeat(40)
    private val obfs = "obfs4 192.0.2.1:443 $fp cert=$cert iat-mode=0"
    private val web = "webtunnel 192.0.2.2:443 $fp url=https://example.org/path ver=0.0.1"

    @Test fun parsesAndSeparatesPrivateTransports() {
        val lines = BridgePolicy.parse("$obfs\n$web")
        assertEquals(listOf(obfs), BridgePolicy.activeLines(BridgePolicy.OBFS4, lines))
        assertEquals(listOf(web), BridgePolicy.activeLines(BridgePolicy.WEBTUNNEL, lines))
        assertThrows(IllegalArgumentException::class.java) { BridgePolicy.parse(web.replace("https:", "http:")) }
        assertThrows(IllegalArgumentException::class.java) { BridgePolicy.parse(web + "\nSocksPort 0") }
        assertThrows(IllegalArgumentException::class.java) { BridgePolicy.activeLines(BridgePolicy.WEBTUNNEL, listOf(obfs)) }
    }
    @Test fun automaticBridgeModeCannotUseDirectOrMissingListener() {
        val lines = listOf(obfs, web)
        val ports = mapOf("obfs4" to 9001, "webtunnel" to 9002, "snowflake" to 9003)
        val config = BridgePolicy.torLines(BridgePolicy.AUTO, lines, ports)
        assertTrue(config.contains("UseBridges 1"))
        assertFalse(config.contains("UseBridges 0"))
        assertTrue(config.contains("ClientTransportPlugin webtunnel socks5 127.0.0.1:9002"))
        assertTrue(config.any { it.startsWith("Bridge snowflake ") })
        val fallback = BridgePolicy.torLines(BridgePolicy.AUTO, lines, ports - "snowflake")
        assertTrue(fallback.contains("UseBridges 1"))
        assertFalse(fallback.any { it.startsWith("Bridge snowflake ") })
        assertThrows(IllegalArgumentException::class.java) { BridgePolicy.torLines(BridgePolicy.AUTO, lines, emptyMap<String,Int>()) }
    }
    @Test fun randomExitAlwaysStaysInSelectedPool() {
        val pool = setOf("DE", "US")
        assertEquals(pool, RoutingPolicy.chooseExits(pool, false))
        assertEquals(setOf("US"), RoutingPolicy.chooseExits(pool, true) { "US" })
        assertThrows(IllegalArgumentException::class.java) { RoutingPolicy.chooseExits(pool, true) { "GB" } }
        assertEquals(emptySet<String>(), RoutingPolicy.chooseExits(emptySet(), true))
    }
}
