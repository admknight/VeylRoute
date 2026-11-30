package com.admknight.veylroute

import org.junit.Assert.*
import org.junit.Test

class DnsCacheTest {
    private fun name(vararg labels: String): ByteArray =
        labels.flatMap { l -> listOf(l.length.toByte()) + l.toByteArray().toList() }.toByteArray() + byteArrayOf(0)

    private fun query(id: Int, host: Array<String>, type: Int = 1): ByteArray =
        byteArrayOf((id shr 8).toByte(), id.toByte(), 0x01, 0x00, 0, 1, 0, 0, 0, 0, 0, 0) +
            name(*host) + byteArrayOf(0, type.toByte(), 0, 1)

    /** Response with one A record (compressed name pointer) and the given TTL and RCODE. */
    private fun response(id: Int, host: Array<String>, ttl: Long, rcode: Int = 0, answers: Int = 1): ByteArray {
        val header = byteArrayOf((id shr 8).toByte(), id.toByte(), 0x81.toByte(), (0x80 or rcode).toByte(), 0, 1, 0, answers.toByte(), 0, 0, 0, 0)
        val question = name(*host) + byteArrayOf(0, 1, 0, 1)
        val rr = if (answers == 0) ByteArray(0) else byteArrayOf(0xC0.toByte(), 12, 0, 1, 0, 1,
            (ttl shr 24).toByte(), (ttl shr 16).toByte(), (ttl shr 8).toByte(), ttl.toByte(), 0, 4, 93.toByte(), 184.toByte(), 216.toByte(), 34)
        return header + question + rr
    }

    private fun ttlOf(response: ByteArray): Long {
        val at = DnsCache.ttlOffsets(response)!!.single()
        return ((response[at].toLong() and 0xFF) shl 24) or ((response[at + 1].toLong() and 0xFF) shl 16) or
            ((response[at + 2].toLong() and 0xFF) shl 8) or (response[at + 3].toLong() and 0xFF)
    }

    @Test fun cachesAnswerRewritesIdAndCountsDownTtl() {
        var now = 0L
        val cache = DnsCache(clock = { now })
        val host = arrayOf("example", "com")
        cache.put(query(0x1111, host), response(0x1111, host, 120))
        now = 30_000_000_000L
        val hit = cache.get(query(0x2222, host))!!
        assertEquals(0x22, hit[0].toInt() and 0xFF); assertEquals(0x22, hit[1].toInt() and 0xFF)
        assertEquals(90L, ttlOf(hit))
        now = 121_000_000_000L
        assertNull(cache.get(query(0x3333, host)))
    }

    @Test fun keyIsCaseInsensitiveButTypeSpecific() {
        val cache = DnsCache(clock = { 0L })
        cache.put(query(1, arrayOf("Example", "COM")), response(1, arrayOf("Example", "COM"), 60))
        assertNotNull(cache.get(query(2, arrayOf("example", "com"))))
        assertNull(cache.get(query(3, arrayOf("example", "com"), type = 28)))
    }

    @Test fun neverCachesFailuresEmptyOrZeroTtlAnswers() {
        val cache = DnsCache(clock = { 0L })
        val host = arrayOf("a", "example")
        cache.put(query(1, host), response(1, host, 60, rcode = 3))
        cache.put(query(1, host), response(1, host, 60, answers = 0))
        cache.put(query(1, host), response(1, host, 0))
        assertEquals(0, cache.size())
    }

    @Test fun capsTtlAndBoundsEntries() {
        var now = 0L
        val cache = DnsCache(clock = { now }, maxEntries = 2)
        for (i in 0 until 3) cache.put(query(i, arrayOf("h$i", "example")), response(i, arrayOf("h$i", "example"), 86_400))
        assertEquals(2, cache.size())
        assertTrue(ttlOf(cache.get(query(9, arrayOf("h2", "example")))!!) <= DnsCache.MAX_TTL_SECONDS)
        now = (DnsCache.MAX_TTL_SECONDS + 1) * 1_000_000_000L
        assertNull(cache.get(query(9, arrayOf("h2", "example"))))
    }

    @Test fun rejectsMalformedInput() {
        assertNull(DnsCache.key(ByteArray(12)))
        assertEquals(-1, DnsCache.skipName(byteArrayOf(5, 'a'.code.toByte()), 0))
        assertEquals(-1, DnsCache.skipName(byteArrayOf(0x80.toByte(), 0), 0))
        val truncated = response(1, arrayOf("example", "com"), 60).copyOf(30)
        assertNull(DnsCache.ttlOffsets(truncated))
    }
}
