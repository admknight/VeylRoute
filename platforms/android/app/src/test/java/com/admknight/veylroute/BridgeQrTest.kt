package com.admknight.veylroute

import org.junit.Assert.*
import org.junit.Test

class BridgeQrTest {
    private val cert = "A".repeat(70)
    private val a = "obfs4 192.0.2.10:443 ${"0123456789abcdef".repeat(2)}01234567 cert=$cert iat-mode=0"
    private val b = "obfs4 192.0.2.11:8443 ${"89abcdef01234567".repeat(2)}89abcdef cert=$cert iat-mode=2"
    @Test fun readsTorProjectListFormatAndPlainLines() {
        assertEquals(listOf(a, b), BridgeQr.extract("['$a', '$b']"))
        assertEquals(listOf(a, b), BridgeQr.extract("$a\n$b\n"))
        assertEquals(listOf(a), BridgeQr.extract("Bridge $a"))
    }
    @Test fun rejectsAnythingElse() {
        assertThrows(IllegalArgumentException::class.java) { BridgeQr.extract("https://example.org") }
        assertThrows(IllegalArgumentException::class.java) { BridgeQr.extract("obfs4 1.2.3.4:5 nothex cert=x iat-mode=0") }
    }
}
