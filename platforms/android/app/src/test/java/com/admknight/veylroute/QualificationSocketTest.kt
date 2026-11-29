package com.admknight.veylroute

import org.junit.Assert.*
import org.junit.Test
import java.io.*
import java.net.*
import java.util.concurrent.*

class QualificationSocketTest {
    private val loop = InetAddress.getByAddress(byteArrayOf(127,0,0,1))
    private fun client(proxy: PolicyProxy, correct: Boolean = true): Socket {
        val s=Socket(loop,proxy.port); s.soTimeout=3000
        val o=s.getOutputStream(); val i=DataInputStream(s.getInputStream())
        o.write(byteArrayOf(5,1,2)); o.flush()
        assertEquals(5,i.readUnsignedByte()); assertEquals(2,i.readUnsignedByte())
        val u=proxy.username.toByteArray(); val p=if(correct) proxy.password.toByteArray() else "wrong".toByteArray()
        o.write(byteArrayOf(1,u.size.toByte())+u+byteArrayOf(p.size.toByte())+p); o.flush()
        assertEquals(1,i.readUnsignedByte()); assertEquals(if(correct) 0 else 1,i.readUnsignedByte())
        return s
    }
    private fun request(s:Socket,cmd:Int,host:String,port:Int):Int {
        val b=host.toByteArray(Charsets.US_ASCII)
        s.getOutputStream().apply { write(byteArrayOf(5,cmd.toByte(),0,3,b.size.toByte())+b+byteArrayOf((port shr 8).toByte(),port.toByte())); flush() }
        val i=DataInputStream(s.getInputStream())
        assertEquals(5,i.readUnsignedByte()); val result=i.readUnsignedByte()
        assertEquals(0,i.readUnsignedByte()); assertEquals(1,i.readUnsignedByte()); i.readFully(ByteArray(6))
        return result
    }
    @Test fun invalidAuthCannotReachTor() {
        ServerSocket(0,8,loop).use { tor ->
            tor.soTimeout=300
            PolicyProxy(tor.localPort,NetworkPolicy(DnsMode.MAPPED,emptySet())).use { proxy ->
                client(proxy,false).use { assertEquals(-1,it.getInputStream().read()) }
                assertThrows(SocketTimeoutException::class.java) { tor.accept() }
            }
        }
    }
    @Test fun tcpRelayPreservesHostnameAndBytesThroughTor() {
        ServerSocket(0,8,loop).use { tor ->
            tor.soTimeout=3000
            val executor=Executors.newSingleThreadExecutor()
            try {
                val result=executor.submit<String> {
                    tor.accept().use { s ->
                        s.soTimeout=3000; val i=DataInputStream(s.getInputStream()); val o=s.getOutputStream()
                        assertArrayEquals(byteArrayOf(5,1,0),ByteArray(3).also { i.readFully(it) })
                        o.write(byteArrayOf(5,0)); o.flush()
                        assertArrayEquals(byteArrayOf(5,1,0,3),ByteArray(4).also { i.readFully(it) })
                        val host=ByteArray(i.readUnsignedByte()).also { i.readFully(it) }.toString(Charsets.US_ASCII)
                        assertEquals(443,i.readUnsignedShort())
                        o.write(byteArrayOf(5,0,0,1,127,0,0,1,0,0)); o.flush()
                        val payload=ByteArray(4).also { i.readFully(it) }; o.write(payload); o.flush()
                        host
                    }
                }
                PolicyProxy(tor.localPort,NetworkPolicy(DnsMode.MAPPED,emptySet())).use { proxy ->
                    client(proxy).use { s ->
                        assertEquals(0,request(s,1,"example.org",443))
                        val payload=byteArrayOf(1,2,3,4); s.getOutputStream().write(payload); s.getOutputStream().flush()
                        assertArrayEquals(payload,ByteArray(4).also { DataInputStream(s.getInputStream()).readFully(it) })
                    }
                }
                assertEquals("example.org",result.get(5,TimeUnit.SECONDS))
            } finally { executor.shutdownNow() }
        }
    }
    @Test fun mappedModeRejectsArbitraryUdp() {
        ServerSocket(0,8,loop).use { tor ->
            tor.soTimeout=300
            PolicyProxy(tor.localPort,NetworkPolicy(DnsMode.MAPPED,emptySet())).use { proxy ->
                client(proxy).use { assertEquals(7,request(it,3,"example.org",123)) }
                assertThrows(SocketTimeoutException::class.java) { tor.accept() }
            }
        }
    }
    @Test fun invalidClientHelloCannotOpenDirectException() {
        ServerSocket(0,8,loop).use { tor ->
            tor.soTimeout=300
            PolicyProxy(tor.localPort,NetworkPolicy(DnsMode.MAPPED,setOf("example.org"))).use { proxy ->
                client(proxy).use { s ->
                    assertEquals(0,request(s,1,"example.org",443))
                    s.getOutputStream().write(byteArrayOf(0,0,0,0,0)); s.getOutputStream().flush()
                    assertEquals(-1,s.getInputStream().read())
                }
                assertThrows(SocketTimeoutException::class.java) { tor.accept() }
            }
        }
    }
    @Test fun closeTerminatesAuthenticatedClients() {
        ServerSocket(0,8,loop).use { tor ->
            val proxy=PolicyProxy(tor.localPort,NetworkPolicy(DnsMode.MAPPED,emptySet()))
            try { client(proxy).use { s -> proxy.close(); assertEquals(-1,s.getInputStream().read()) } }
            finally { proxy.close() }
        }
    }
}
