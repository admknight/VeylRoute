package com.admknight.veylroute

import org.junit.Assert.*
import org.junit.Test

class AdBlockListTest {
    private val list = AdBlockList.parse(sequenceOf("# comment", "doubleclick.net", "ads.example.com", "", "Tracker.Example.org"))

    @Test fun blocksListedDomainsAndTheirSubdomainsOnly() {
        assertTrue(list.blocks("doubleclick.net"))
        assertTrue(list.blocks("stats.g.doubleclick.net."))
        assertTrue(list.blocks("ADS.example.com"))
        assertTrue(list.blocks("tracker.example.org"))
        assertFalse(list.blocks("example.com"))
        assertFalse(list.blocks("notdoubleclick.net"))
        assertFalse(list.blocks("net"))
        assertFalse(list.blocks(null))
        assertFalse(list.blocks("192.0.2.1"))
        assertFalse(list.blocks("2001:db8::1"))
        assertEquals(3, list.size)
    }

    @Test fun dnsQuestionAndNxdomainAnswer() {
        val query = byteArrayOf(0x12, 0x34, 0x01, 0x00, 0, 1, 0, 0, 0, 0, 0, 1) +
            byteArrayOf(3) + "ads".toByteArray() + byteArrayOf(7) + "example".toByteArray() + byteArrayOf(3) + "com".toByteArray() + byteArrayOf(0, 0, 1, 0, 1) +
            byteArrayOf(0, 0, 41, 16, 0, 0, 0, 0, 0, 0, 0) // EDNS OPT record, dropped from the answer
        assertEquals("ads.example.com", DnsCache.questionName(query))
        val answer = DnsCache.nxdomain(query)
        assertEquals(0x12, answer[0].toInt()); assertEquals(0x34, answer[1].toInt())
        assertEquals(0x81, answer[2].toInt() and 0xFF) // response, recursion desired kept
        assertEquals(3, answer[3].toInt() and 0x0F) // NXDOMAIN
        assertEquals(1, answer[5].toInt()); assertEquals(0, answer[7].toInt()); assertEquals(0, answer[11].toInt())
        assertEquals(12 + 17 + 4, answer.size)
        assertNull(DnsCache.questionName(ByteArray(12)))
    }
}
