package com.admknight.veylroute

import java.io.ByteArrayOutputStream
import java.io.Closeable
import java.io.DataInputStream
import java.io.EOFException
import java.net.DatagramPacket
import java.net.DatagramSocket
import java.net.InetAddress
import java.net.InetSocketAddress
import java.net.ServerSocket
import java.net.Socket
import java.net.SocketTimeoutException
import java.security.MessageDigest
import java.util.Collections
import java.util.UUID
import java.util.concurrent.Executors
import java.util.concurrent.Semaphore
import java.util.concurrent.atomic.AtomicBoolean
import javax.net.ssl.SNIHostName
import javax.net.ssl.SSLContext
import javax.net.ssl.SSLSocket

/**
 * Session-local authenticated SOCKS boundary. Normal TCP uses Tor, DNS-only UDP uses
 * selected DoH over Tor, and explicitly approved hostname-form HTTPS requests may
 * use direct public IPv4. Unknown IP/hostname never becomes an implicit bypass.
 * No third-party source code is copied.
 */
class PolicyProxy(private val torPort: Int, private val policy: NetworkPolicy, private val adBlock: AdBlockList? = null) : Closeable {
    val username = UUID.randomUUID().toString().replace("-", "")
    val password = UUID.randomUUID().toString().replace("-", "")
    private val loop = InetAddress.getByAddress(byteArrayOf(127,0,0,1))
    private val listener = ServerSocket(0, 32, loop)
    val port: Int get() = listener.localPort
    private val closing = AtomicBoolean(false)
    private val sockets = Collections.synchronizedSet(mutableSetOf<Closeable>())
    // Handshake capacity is bounded and released as soon as the SOCKS request is parsed,
    // so long-lived streams never starve new connections. Forwarding has its own quotas:
    // a browser needs far more than 32 concurrent TCP streams, and every DNS lookup from
    // Android uses a new source port (one UDP association per lookup).
    private val slots = Semaphore(HANDSHAKE_SLOTS)
    private val tcpSlots = Semaphore(TCP_SLOTS)
    private val udpSlots = Semaphore(UDP_SLOTS)
    private val dnsCache = DnsCache()
    /** Requests refused by the ad blocker during this forwarding session. */
    val blockedCount = java.util.concurrent.atomic.AtomicInteger()
    companion object {
        const val HANDSHAKE_SLOTS = 40
        const val TCP_SLOTS = 128
        const val UDP_SLOTS = 32
        /** An association with no valid DNS query is closed quickly. */
        const val UDP_IDLE_NO_DNS_NANOS = 3_000_000_000L
        /** After an answer, keep the association briefly for retries, then free the slot. */
        const val UDP_IDLE_AFTER_DNS_NANOS = 4_000_000_000L
    }
    private val pool = Executors.newCachedThreadPool()
    private fun track(socket: Closeable) {
        synchronized(sockets) {
            if (closing.get()) { socket.close(); error("Proxy closing") }
            sockets.add(socket)
        }
    }
    init {
        pool.execute {
            while (!closing.get()) {
                try {
                    val client = listener.accept()
                    if (!slots.tryAcquire()) { client.close(); continue }
                    try { track(client) } catch (_: Exception) { slots.release(); continue }
                    val handshake = java.util.concurrent.atomic.AtomicBoolean(true)
                    val releaseHandshake = { if (handshake.compareAndSet(true, false)) slots.release() }
                    try { pool.execute {
                        try { handle(client, releaseHandshake) } catch (_: Exception) {}
                        finally { sockets.remove(client); runCatching { client.close() }; releaseHandshake() }
                    } } catch (_: java.util.concurrent.RejectedExecutionException) {
                        sockets.remove(client); client.close(); releaseHandshake()
                    }
                } catch (_: Exception) { if (closing.get()) break }
            }
        }
    }
    private data class Address(val type: Int, val bytes: ByteArray, val port: Int) {
        val name: String? get() = if (type == 3) bytes.toString(Charsets.US_ASCII) else null
        fun wire(): ByteArray {
            val prefix = if (type == 3) byteArrayOf(3, bytes.size.toByte()) else byteArrayOf(type.toByte())
            return prefix + bytes + byteArrayOf((port shr 8).toByte(), port.toByte())
        }
        fun dnsTarget(): Boolean = port == 53 && (
            (type == 1 && bytes.contentEquals(byteArrayOf(198.toByte(),18,0,2))) ||
            (type == 4 && bytes.contentEquals(ByteArray(10) + byteArrayOf(255.toByte(),255.toByte(),198.toByte(),18,0,2))))
    }
    private fun readAddress(input: DataInputStream): Address {
        val type = input.readUnsignedByte()
        val length = when (type) { 1 -> 4; 4 -> 16; 3 -> input.readUnsignedByte(); else -> error("Unknown address type") }
        require(length > 0)
        val bytes = ByteArray(length).also { input.readFully(it) }
        return Address(type, bytes, input.readUnsignedShort())
    }
    private fun respond(socket: Socket, code: Int, address: Address = Address(1, byteArrayOf(0,0,0,0),0)) {
        socket.getOutputStream().apply { write(byteArrayOf(5,code.toByte(),0) + address.wire()); flush() }
    }
    private fun authenticate(client: Socket, input: DataInputStream): Boolean {
        if (input.readUnsignedByte() != 5) return false
        val methods = ByteArray(input.readUnsignedByte()).also { input.readFully(it) }
        val out = client.getOutputStream()
        if (2.toByte() !in methods) { out.write(byteArrayOf(5,255.toByte())); return false }
        out.write(byteArrayOf(5,2)); out.flush()
        if (input.readUnsignedByte() != 1) return false
        val u = ByteArray(input.readUnsignedByte()).also { input.readFully(it) }
        val p = ByteArray(input.readUnsignedByte()).also { input.readFully(it) }
        val good = MessageDigest.isEqual(u, username.toByteArray()) && MessageDigest.isEqual(p, password.toByteArray())
        out.write(byteArrayOf(1,if (good) 0 else 1)); out.flush()
        return good
    }
    private fun handle(client: Socket, handshakeDone: () -> Unit) {
        client.soTimeout = 10000
        val input = DataInputStream(client.getInputStream())
        if (!authenticate(client,input)) return
        require(input.readUnsignedByte() == 5)
        val command = input.readUnsignedByte()
        require(input.readUnsignedByte() == 0)
        val dest = readAddress(input)
        handshakeDone()
        when {
            command == 3 && policy.dns != DnsMode.MAPPED -> {
                if (!udpSlots.tryAcquire()) { respond(client,1); return }
                try { dnsUdp(client,input) } finally { udpSlots.release() }
            }
            command == 1 && dest.port in 1..65535 -> {
                if (!tcpSlots.tryAcquire()) { respond(client,1); return }
                try {
                    if (policy.dns != DnsMode.MAPPED && dest.dnsTarget()) dnsTcp(client,input)
                    else tcp(client,dest)
                } finally { tcpSlots.release() }
            }
            else -> respond(client,7)
        }
    }
    private fun torSocket(dest: Address): Socket {
        val s = Socket()
        track(s)
        try {
            s.connect(InetSocketAddress(loop,torPort), 5000)
            s.soTimeout = 15000
            val i = DataInputStream(s.getInputStream())
            val o = s.getOutputStream()
            o.write(byteArrayOf(5,1,0)); o.flush()
            check(i.readUnsignedByte() == 5 && i.readUnsignedByte() == 0)
            o.write(byteArrayOf(5,1,0) + dest.wire()); o.flush()
            check(i.readUnsignedByte() == 5 && i.readUnsignedByte() == 0 && i.readUnsignedByte() == 0)
            readAddress(i)
            return s
        } catch (e: Exception) { sockets.remove(s); runCatching { s.close() }; throw e }
    }
    private fun tcp(client: Socket, dest: Address) {
        val explicit = policy.direct(dest.name,dest.port)
        // Ad/tracker domains are refused here (mapped DNS hands us the name). An explicit user exception wins.
        if (!explicit && adBlock?.blocks(dest.name) == true) { respond(client,2); blockedCount.incrementAndGet(); return }
        val hello = if (explicit) {
            // A SOCKS client sends its TLS handshake after CONNECT succeeds.
            respond(client,0)
            try { TlsHostPolicy.readApprovedHello(DataInputStream(client.getInputStream()), requireNotNull(dest.name)) }
            catch (_: Exception) { return }
        } else null
        val remote = try {
            if (explicit) {
                // Explicit user exception. Resolve ONLY this approved name; no address fallback.
                val name = NetworkPolicy.host(requireNotNull(dest.name))
                check(!closing.get())
                val ip = InetAddress.getAllByName(name).firstOrNull { NetworkPolicy.publicV4(it.address) }
                    ?: error("No public IPv4 address")
                Socket().also { s ->
                    track(s)
                    try { s.connect(InetSocketAddress(ip,443),10000) }
                    catch(e:Exception) { sockets.remove(s); s.close(); throw e }
                }
            } else torSocket(dest)
        } catch (_:Exception) { if (!explicit) respond(client,5); return }
        remote.use { upstream ->
            try {
                if (!explicit) respond(client,0)
                if (hello != null) { upstream.getOutputStream().write(hello); upstream.getOutputStream().flush() }
                client.soTimeout = 0; upstream.soTimeout = 0
                val reverse = pool.submit {
                    try { upstream.getInputStream().copyTo(client.getOutputStream()); client.shutdownOutput() }
                    catch (_:Exception) { runCatching { client.close() } }
                }
                try { client.getInputStream().copyTo(upstream.getOutputStream()); upstream.shutdownOutput(); reverse.get() }
                catch (_:Exception) { reverse.cancel(true) }
            } finally { sockets.remove(upstream) }
        }
    }
    private fun dnsTcp(client: Socket, input: DataInputStream) {
        respond(client,0)
        val out = java.io.DataOutputStream(client.getOutputStream())
        while (!closing.get()) {
            val n = try { input.readUnsignedShort() } catch (_:EOFException) { return }
            if (n !in 12..4096) return
            val q = ByteArray(n).also { input.readFully(it) }
            val answer = doh(q)
            out.writeShort(answer.size); out.write(answer); out.flush()
        }
    }
    private fun dnsUdp(client: Socket, input: DataInputStream) {
        DatagramSocket(0,loop).use { udp ->
            track(udp)
            try {
                udp.soTimeout = 700; client.soTimeout = 20
                respond(client,0,Address(1,loop.address,udp.localPort))
                var peer: InetSocketAddress? = null
                var lastValid = System.nanoTime()
                var sawDns = false
                while (!closing.get()) {
                    // Empty/unsupported associations must not retain capacity indefinitely.
                    // An actual DNS association can remain idle for the native UDP timeout.
                    val idle = if (sawDns) UDP_IDLE_AFTER_DNS_NANOS else UDP_IDLE_NO_DNS_NANOS
                    if (System.nanoTime() - lastValid >= idle) return
                    // The TCP association must remain open. No network I/O outside Tor for DNS.
                    try { if (input.read() < 0) return else return } catch (_:SocketTimeoutException) {}
                    val packet = DatagramPacket(ByteArray(4608),4608)
                    try { udp.receive(packet) } catch (_:SocketTimeoutException) { continue }
                    if (!packet.address.isLoopbackAddress) continue
                    val source = InetSocketAddress(packet.address,packet.port)
                    if (peer != null && peer != source) continue
                    val bytes = packet.data.copyOf(packet.length)
                    try {
                        val data = DataInputStream(bytes.inputStream())
                        if (data.readUnsignedShort() != 0 || data.readUnsignedByte() != 0) continue
                        val address = readAddress(data)
                        if (!address.dnsTarget()) continue
                        val query = ByteArray(data.available()).also { data.readFully(it) }
                        if (query.size !in 12..4096 || query[2].toInt() and 128 != 0) continue
                        peer = source
                        sawDns = true
                        lastValid = System.nanoTime()
                        val answer = doh(query)
                        val response = byteArrayOf(0,0,0) + address.wire() + answer
                        udp.send(DatagramPacket(response,response.size,source))
                        lastValid = System.nanoTime()
                    } catch (_:Exception) { /* Fail closed; no other UDP forwarding. */ }
                }
            } finally { sockets.remove(udp) }
        }
    }
    private fun doh(query: ByteArray): ByteArray {
        require(query.size in 12..4096 && query[2].toInt() and 128 == 0)
        if (adBlock != null && adBlock.blocks(DnsCache.questionName(query))) { blockedCount.incrementAndGet(); return DnsCache.nxdomain(query) }
        dnsCache.get(query)?.let { return it }
        return dohNetwork(query).also { dnsCache.put(query, it) }
    }
    private fun dohNetwork(query: ByteArray): ByteArray {
        val host = requireNotNull(policy.dohHost)
        val path = requireNotNull(policy.dohPath)
        val raw = torSocket(Address(3,host.toByteArray(Charsets.US_ASCII),443))
        raw.use {
            try {
                val tls = SSLContext.getDefault().socketFactory.createSocket(raw,host,443,true) as SSLSocket
                tls.use {
                    tls.soTimeout = 15000
                    tls.sslParameters = tls.sslParameters.apply {
                        endpointIdentificationAlgorithm = "HTTPS"; serverNames = listOf(SNIHostName(host))
                    }
                    tls.startHandshake()
                    tls.getOutputStream().apply {
                        write(("POST $path HTTP/1.0\r\nHost: $host\r\nContent-Type: application/dns-message\r\nAccept: application/dns-message\r\nContent-Length: ${query.size}\r\nConnection: close\r\n\r\n").toByteArray(Charsets.US_ASCII))
                        write(query); flush()
                    }
                    val input = tls.inputStream.buffered()
                    fun line(): String {
                        val b = ByteArrayOutputStream()
                        while (true) {
                            val c = input.read(); check(c >= 0 && b.size() < 8192)
                            if (c == 10) break
                            if (c != 13) b.write(c)
                        }
                        return b.toString("US-ASCII")
                    }
                    check(Regex("HTTP/1\\.[01] 200(?: .*)?").matches(line()))
                    val headers = mutableMapOf<String,String>()
                    var headersEnded = false
                    for (i in 0..63) {
                        val l = line(); if (l.isEmpty()) { headersEnded = true; break }
                        val key = l.substringBefore(':').lowercase(java.util.Locale.ROOT)
                        check(':' in l && key !in headers)
                        headers[key] = l.substringAfter(':').trim()
                    }
                    check(headersEnded)
                    check(headers["content-type"]?.substringBefore(';')?.trim() == "application/dns-message")
                    check(headers["transfer-encoding"] == null)
                    val len = headers["content-length"]?.toIntOrNull()
                    val answer = if (len != null) {
                        require(len in 12..65535)
                        ByteArray(len).also { DataInputStream(input).readFully(it) }
                    } else {
                        val b = ByteArrayOutputStream()
                        val buf = ByteArray(4096)
                        while (true) { val n = input.read(buf); if (n < 0) break; check(b.size()+n <= 65535); b.write(buf,0,n) }
                        b.toByteArray()
                    }
                    check(answer.size >= 12 && answer[0] == query[0] && answer[1] == query[1] && answer[2].toInt() and 128 != 0)
                    return answer
                }
            } finally { sockets.remove(raw) }
        }
    }
    override fun close() {
        if (!closing.compareAndSet(false,true)) return
        runCatching { listener.close() }
        synchronized(sockets) { sockets.toList().forEach { runCatching { it.close() } }; sockets.clear() }
        pool.shutdownNow()
    }
}
