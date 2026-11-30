package com.admknight.veylroute

import java.io.DataInputStream
import java.net.InetAddress
import java.net.ServerSocket
import java.net.Socket
import java.util.concurrent.Executors
import org.junit.Assert.*
import org.junit.Test

/** Local loopback only: never use real DNS, Tor or public network in this test. */
class PolicyProxyUdpTest {
    private fun request(proxy:PolicyProxy,command:Int):Pair<Socket,Int> {
        val client=Socket("127.0.0.1",proxy.port)
        client.soTimeout=4000
        val input=DataInputStream(client.getInputStream())
        val out=client.getOutputStream()
        val u=proxy.username.toByteArray(); val p=proxy.password.toByteArray()
        out.write(byteArrayOf(5,1,2));out.flush()
        assertEquals(5,input.readUnsignedByte());assertEquals(2,input.readUnsignedByte())
        out.write(byteArrayOf(1,u.size.toByte())+u+byteArrayOf(p.size.toByte())+p);out.flush()
        assertEquals(1,input.readUnsignedByte());assertEquals(0,input.readUnsignedByte())
        out.write(byteArrayOf(5,command.toByte(),0,1,0,0,0,0,1,187.toByte()));out.flush()
        assertEquals(5,input.readUnsignedByte());val reply=input.readUnsignedByte()
        assertEquals(0,input.readUnsignedByte());assertEquals(1,input.readUnsignedByte())
        input.readFully(ByteArray(6))
        return client to reply
    }
    @Test fun udpQuotaLeavesTcpCapacityAndMappedModeRejectsAssociate() {
        val loop=InetAddress.getByAddress(byteArrayOf(127,0,0,1))
        ServerSocket(0,8,loop).use { upstream ->
            upstream.soTimeout=4000
            val executor=Executors.newSingleThreadExecutor()
            try {
                val served=executor.submit<Boolean> {
                    upstream.accept().use { socket ->
                        socket.soTimeout=4000
                        val input=DataInputStream(socket.getInputStream()); val out=socket.getOutputStream()
                        val greeting=ByteArray(3).also(input::readFully)
                        assertArrayEquals(byteArrayOf(5,1,0),greeting)
                        out.write(byteArrayOf(5,0));out.flush()
                        val connect=ByteArray(10).also(input::readFully)
                        assertEquals(1,connect[1].toInt())
                        out.write(byteArrayOf(5,0,0,1,0,0,0,0,0,0));out.flush()
                        true
                    }
                }
                PolicyProxy(upstream.localPort,NetworkPolicy(DnsMode.CLOUDFLARE,emptySet())).use { proxy ->
                    val held=mutableListOf<Socket>()
                    try {
                        repeat(PolicyProxy.UDP_SLOTS) { val (socket,reply)=request(proxy,3);held.add(socket);assertEquals(0,reply) }
                        request(proxy,3).let { (socket,reply)->socket.use { assertEquals(1,reply) } }
                        // Held UDP associations no longer occupy handshake capacity, so TCP still works.
                        request(proxy,1).let { (socket,reply)->socket.use { assertEquals(0,reply) } }
                        assertTrue(served.get(4,java.util.concurrent.TimeUnit.SECONDS))
                        // Associations that never carry a DNS query are closed and free their slot.
                        Thread.sleep(PolicyProxy.UDP_IDLE_NO_DNS_NANOS / 1_000_000L + 1500L)
                        request(proxy,3).let { (socket,reply)->socket.use { assertEquals(0,reply) } }
                    } finally { held.forEach { it.close() } }
                }
                PolicyProxy(upstream.localPort,NetworkPolicy(DnsMode.MAPPED,emptySet())).use { proxy ->
                    request(proxy,3).let { (socket,reply)->socket.use { assertEquals(7,reply) } }
                }
            } finally { executor.shutdownNow() }
        }
    }
}
