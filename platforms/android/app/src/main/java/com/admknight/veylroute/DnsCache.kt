package com.admknight.veylroute

/**
 * Small in-memory cache for DNS-over-HTTPS answers fetched through Tor.
 *
 * Each uncached lookup costs a Tor stream plus a TLS handshake, so repeated lookups
 * (pages, ads, CDNs) dominate browsing latency in DoH mode. Only successful answers
 * with records are cached, for at most [MAX_TTL_SECONDS], and every returned TTL is
 * counted down so clients never see a value older than the original record allows.
 * The cache lives only for one PolicyProxy (one forwarding session) and is never persisted.
 */
class DnsCache(
    private val clock: () -> Long = { System.nanoTime() },
    private val maxEntries: Int = 512,
) {
    companion object {
        const val MAX_TTL_SECONDS = 300L

        /** Returns the offset just past a (possibly compressed) DNS name, or -1 if malformed. */
        internal fun skipName(buf: ByteArray, start: Int): Int {
            var pos = start
            var labels = 0
            while (pos < buf.size) {
                val len = buf[pos].toInt() and 0xFF
                when {
                    len == 0 -> return pos + 1
                    len and 0xC0 == 0xC0 -> return if (pos + 1 < buf.size) pos + 2 else -1
                    len and 0xC0 != 0 -> return -1
                    else -> { pos += 1 + len; if (++labels > 127) return -1 }
                }
            }
            return -1
        }

        private fun u16(buf: ByteArray, at: Int) = ((buf[at].toInt() and 0xFF) shl 8) or (buf[at + 1].toInt() and 0xFF)
        private fun u32(buf: ByteArray, at: Int): Long =
            ((buf[at].toLong() and 0xFF) shl 24) or ((buf[at + 1].toLong() and 0xFF) shl 16) or
                ((buf[at + 2].toLong() and 0xFF) shl 8) or (buf[at + 3].toLong() and 0xFF)

        /** The queried name of a single-question query, or null if malformed. */
        fun questionName(query: ByteArray): String? {
            if (query.size < 17 || u16(query, 4) != 1) return null
            val labels = ArrayList<String>()
            var pos = 12
            while (pos < query.size) {
                val len = query[pos].toInt() and 0xFF
                if (len == 0) return labels.joinToString(".").takeIf { it.isNotEmpty() }
                if (len and 0xC0 != 0 || pos + 1 + len > query.size || labels.size > 127) return null
                labels.add(String(query, pos + 1, len, Charsets.US_ASCII))
                pos += 1 + len
            }
            return null
        }

        /** NXDOMAIN answer to [query]: same ID and question, no records. */
        fun nxdomain(query: ByteArray): ByteArray {
            val end = skipName(query, 12)
            require(end > 0 && end + 4 <= query.size)
            val out = query.copyOf(end + 4)
            out[2] = ((query[2].toInt() and 0x79) or 0x80).toByte() // QR=1, keep opcode and RD, clear AA/TC
            out[3] = 0x83.toByte() // RA=1, RCODE=3 (name does not exist)
            out[4] = 0; out[5] = 1
            for (i in 6..11) out[i] = 0
            return out
        }

        /** Cache key: the single question (name, type, class) plus the RD and CD flags. */
        internal fun key(query: ByteArray): String? {
            if (query.size < 17 || u16(query, 4) != 1) return null
            val end = skipName(query, 12)
            if (end < 0 || end + 4 > query.size) return null
            val flags = (query[2].toInt() and 0x01) or (query[3].toInt() and 0x10)
            val question = query.copyOfRange(12, end + 4)
            // Names are case-insensitive; normalise ASCII letters only.
            for (i in question.indices) { val c = question[i].toInt(); if (c in 65..90) question[i] = (c + 32).toByte() }
            return flags.toString() + ":" + question.joinToString("") { "%02x".format(it) }
        }

        /** TTL field offsets of answer and authority records, or null if the response must not be cached. */
        internal fun ttlOffsets(response: ByteArray): List<Int>? {
            if (response.size < 12) return null
            if (response[2].toInt() and 0x80 == 0 || response[2].toInt() and 0x02 != 0) return null // not a response / truncated
            if (response[3].toInt() and 0x0F != 0) return null // only NOERROR
            val qd = u16(response, 4); val an = u16(response, 6); val ns = u16(response, 8)
            if (qd != 1 || an == 0) return null
            var pos = skipName(response, 12)
            if (pos < 0 || pos + 4 > response.size) return null
            pos += 4
            val offsets = ArrayList<Int>(an + ns)
            repeat(an + ns) {
                pos = skipName(response, pos)
                if (pos < 0 || pos + 10 > response.size) return null
                offsets.add(pos + 4)
                val rdLength = u16(response, pos + 8)
                pos += 10 + rdLength
                if (pos > response.size) return null
            }
            return offsets
        }
    }

    private class Entry(val response: ByteArray, val ttlOffsets: List<Int>, val storedAt: Long, val ttlSeconds: Long)

    private val entries = object : LinkedHashMap<String, Entry>(64, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, Entry>?) = size > maxEntries
    }

    fun put(query: ByteArray, response: ByteArray) {
        val k = key(query) ?: return
        val offsets = ttlOffsets(response) ?: return
        val ttl = offsets.minOf { u32(response, it) }.coerceAtMost(MAX_TTL_SECONDS)
        if (ttl <= 0) return
        synchronized(entries) { entries[k] = Entry(response.copyOf(), offsets, clock(), ttl) }
    }

    /** A copy of the cached answer with the caller's query ID and counted-down TTLs, or null. */
    fun get(query: ByteArray): ByteArray? {
        val k = key(query) ?: return null
        val entry = synchronized(entries) { entries[k] } ?: return null
        val elapsed = (clock() - entry.storedAt) / 1_000_000_000L
        if (elapsed >= entry.ttlSeconds) { synchronized(entries) { entries.remove(k) }; return null }
        val out = entry.response.copyOf()
        out[0] = query[0]; out[1] = query[1]
        for (at in entry.ttlOffsets) {
            val remaining = (u32(out, at) - elapsed).coerceIn(1, MAX_TTL_SECONDS)
            out[at] = (remaining shr 24).toByte(); out[at + 1] = (remaining shr 16).toByte()
            out[at + 2] = (remaining shr 8).toByte(); out[at + 3] = remaining.toByte()
        }
        return out
    }

    fun size(): Int = synchronized(entries) { entries.size }
}
