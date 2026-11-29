package com.admknight.veylroute

import java.io.ByteArrayInputStream
import java.io.DataInputStream

/** Conservative exact-SNI admission. No direct DNS before validation. Not URL or virtual-host isolation. */
object TlsHostPolicy {
    fun readApprovedHello(input: DataInputStream, expected: String): ByteArray {
        val header = ByteArray(5).also { input.readFully(it) }
        require(header[0].toInt() and 255 == 22 && header[1].toInt() and 255 == 3)
        val length = ((header[3].toInt() and 255) shl 8) or (header[4].toInt() and 255)
        require(length in 4..16384)
        val body = ByteArray(length).also { input.readFully(it) }
        val d = DataInputStream(ByteArrayInputStream(body))
        require(d.readUnsignedByte() == 1)
        val size = (d.readUnsignedByte() shl 16) or (d.readUnsignedByte() shl 8) or d.readUnsignedByte()
        require(size == d.available())
        require(d.readUnsignedShort() in 0x0301..0x0303)
        d.readFully(ByteArray(32))
        val session = d.readUnsignedByte(); require(session <= 32); d.readFully(ByteArray(session))
        val suites = d.readUnsignedShort(); require(suites >= 2 && suites % 2 == 0 && suites <= d.available())
        d.readFully(ByteArray(suites))
        val compression = d.readUnsignedByte(); require(compression >= 1); d.readFully(ByteArray(compression))
        require(d.readUnsignedShort() == d.available())
        val seen = mutableSetOf<Int>()
        var sni: String? = null
        while (d.available() > 0) {
            val type = d.readUnsignedShort(); val n = d.readUnsignedShort()
            require(seen.add(type) && n <= d.available())
            require(type !in setOf(0xfe0d,0xffce,42))
            val value = ByteArray(n).also { d.readFully(it) }
            if (type == 0) {
                val names = DataInputStream(ByteArrayInputStream(value))
                require(names.readUnsignedShort() == names.available())
                require(names.readUnsignedByte() == 0)
                val count = names.readUnsignedShort()
                require(count in 1..253 && count == names.available())
                val name = ByteArray(count).also { names.readFully(it) }
                require(name.all { (it.toInt() and 255) in 33..126 })
                sni = NetworkPolicy.host(name.toString(Charsets.US_ASCII))
            }
        }
        require(sni == NetworkPolicy.host(expected))
        return header + body
    }
}
