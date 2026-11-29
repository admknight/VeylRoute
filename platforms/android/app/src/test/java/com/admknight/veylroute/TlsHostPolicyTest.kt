package com.admknight.veylroute

import org.junit.Assert.*
import org.junit.Test
import java.io.*

class TlsHostPolicyTest {
    private fun hello(host:String, ech:Boolean=false): ByteArray {
        fun bytes(block:DataOutputStream.()->Unit):ByteArray = ByteArrayOutputStream().also { b -> DataOutputStream(b).use { block(it) } }.toByteArray()
        val name=host.toByteArray(Charsets.US_ASCII)
        val extension=bytes { writeShort(3+name.size); writeByte(0); writeShort(name.size); write(name) }
        val extensions=bytes { writeShort(0); writeShort(extension.size); write(extension); if(ech){writeShort(0xfe0d);writeShort(0)} }
        val handshake=bytes { writeShort(0x0303);write(ByteArray(32));writeByte(0);writeShort(2);writeShort(0x1301);writeByte(1);writeByte(0);writeShort(extensions.size);write(extensions) }
        val body=bytes { writeByte(1);writeByte(0);writeShort(handshake.size);write(handshake) }
        return bytes { writeByte(22);writeShort(0x0301);writeShort(body.size);write(body) }
    }
    private fun read(data:ByteArray, name:String)=TlsHostPolicy.readApprovedHello(DataInputStream(data.inputStream()),name)
    @Test fun matchingClientHelloIsPreserved() { val h=hello("example.org"); assertArrayEquals(h,read(h,"example.org")) }
    @Test fun mismatchEchAndTruncationAreDenied() {
        assertThrows(IllegalArgumentException::class.java) { read(hello("other.example.org"),"example.org") }
        assertThrows(IllegalArgumentException::class.java) { read(hello("example.org",true),"example.org") }
        assertThrows(EOFException::class.java) { read(hello("example.org").dropLast(1).toByteArray(),"example.org") }
    }
    @Test fun mappedDnsIsARealYamlSection() {
        val cfg=RoutingPolicy.tunnelConfig(9001)
        assertTrue(cfg.lines().contains("mapdns:"))
        assertTrue(cfg.lines().contains("  address: 198.18.0.2"))
        assertFalse(cfg.contains("\\nmapdns:"))
        assertFalse(RoutingPolicy.tunnelConfig(9001,NetworkPolicy(DnsMode.GOOGLE,emptySet()),"a".repeat(32),"b".repeat(32)).lines().contains("mapdns:"))
    }
}
