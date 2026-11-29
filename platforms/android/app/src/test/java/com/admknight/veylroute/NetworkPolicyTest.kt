package com.admknight.veylroute

import org.junit.Assert.*
import org.junit.Test

class NetworkPolicyTest {
    @Test fun exactHostOnlyAndNoBroadFallback() {
        val policy = NetworkPolicy(DnsMode.MAPPED, NetworkPolicy.hosts("Example.org."))
        assertTrue(policy.direct("example.org",443))
        assertFalse(policy.direct("www.example.org",443))
        assertFalse(policy.direct("example.org",80))
        assertFalse(policy.direct("93.184.216.34",443))
        assertFalse(policy.direct(null,443))
        assertThrows(IllegalArgumentException::class.java) { NetworkPolicy.hosts("*.example.org") }
        assertThrows(IllegalArgumentException::class.java) { NetworkPolicy.hosts("secret.onion") }
        assertThrows(IllegalArgumentException::class.java) { NetworkPolicy(DnsMode.GOOGLE, setOf("example.org")) }
    }
    @Test fun directPublicOnly() {
        fun ip(a:Int,b:Int,c:Int,d:Int)=byteArrayOf(a.toByte(),b.toByte(),c.toByte(),d.toByte())
        assertTrue(NetworkPolicy.publicV4(ip(8,8,8,8)))
        assertFalse(NetworkPolicy.publicV4(ip(127,0,0,1)))
        assertFalse(NetworkPolicy.publicV4(ip(100,64,0,1)))
        assertFalse(NetworkPolicy.publicV4(ip(192,168,0,1)))
        assertFalse(NetworkPolicy.publicV4(ip(198,18,0,1)))
        assertFalse(NetworkPolicy.publicV4(ip(169,254,169,254)))
        assertFalse(NetworkPolicy.publicV4(ByteArray(16)))
    }
    @Test fun customDnsRequiresAuthenticatedProxyAndNoMappedAnswers() {
        val policy = NetworkPolicy(DnsMode.CLOUDFLARE, emptySet())
        assertThrows(IllegalArgumentException::class.java) { RoutingPolicy.tunnelConfig(9001,policy) }
        val cfg = RoutingPolicy.tunnelConfig(9001,policy,"a".repeat(32),"b".repeat(32))
        assertFalse(cfg.contains("mapdns:"))
        assertTrue(cfg.contains("username: "))
        assertTrue(cfg.contains("address: 127.0.0.1"))
        assertTrue(RoutingPolicy.tunnelConfig(9001).contains("mapdns:"))
    }
}
