package com.admknight.veylroute

import java.io.BufferedInputStream
import java.io.DataInputStream
import java.io.ByteArrayOutputStream
import java.net.InetSocketAddress
import java.net.Socket
import javax.net.ssl.SSLContext
import javax.net.ssl.SSLSocket
import javax.net.ssl.SNIHostName
import org.json.JSONObject

data class ExitResult(val ip: String, val isTor: Boolean)

/** Explicit SOCKS5 hostname forwarding. Never resolve the check host on the physical network. */
object TorProbe {
    private const val HOST = "check.torproject.org"
    fun check(port: Int): ExitResult {
        require(port in 1024..65535)
        Socket().use { raw ->
            raw.connect(InetSocketAddress("127.0.0.1", port), 5000)
            raw.soTimeout = 12000
            val output = raw.getOutputStream()
            val input = DataInputStream(raw.getInputStream())
            output.write(byteArrayOf(5, 1, 0)); output.flush()
            check(input.readUnsignedByte() == 5 && input.readUnsignedByte() == 0)
            val host = HOST.toByteArray(Charsets.US_ASCII)
            output.write(byteArrayOf(5, 1, 0, 3, host.size.toByte()))
            output.write(host); output.write(byteArrayOf(1, 187.toByte())); output.flush()
            check(input.readUnsignedByte() == 5 && input.readUnsignedByte() == 0)
            check(input.readUnsignedByte() == 0)
            val addressSize = when (input.readUnsignedByte()) {
                1 -> 4
                4 -> 16
                3 -> input.readUnsignedByte()
                else -> error("Unsupported SOCKS address")
            }
            input.readFully(ByteArray(addressSize + 2))
            val factory = SSLContext.getDefault().socketFactory
            (factory.createSocket(raw, HOST, 443, true) as SSLSocket).use { tls ->
                tls.soTimeout = 12000
                tls.sslParameters = tls.sslParameters.apply {
                    endpointIdentificationAlgorithm = "HTTPS"
                    serverNames = listOf(SNIHostName(HOST))
                }
                tls.startHandshake()
                tls.getOutputStream().apply {
                    write("GET /api/ip HTTP/1.0\r\nHost: $HOST\r\nAccept: application/json\r\nConnection: close\r\n\r\n".toByteArray(Charsets.US_ASCII))
                    flush()
                }
                val response = ByteArrayOutputStream()
                val buffer = ByteArray(4096)
                val stream = BufferedInputStream(tls.inputStream)
                while (true) {
                    val n = stream.read(buffer)
                    if (n < 0) break
                    check(response.size() + n <= 65536)
                    response.write(buffer, 0, n)
                }
                val text = response.toString("UTF-8")
                val separator = text.indexOf("\r\n\r\n")
                check(separator > 0 && Regex("HTTP/1\\.[01] 200(?: .*)?").matches(text.substringBefore("\r\n")))
                val headers = text.substring(0, separator)
                check(!headers.contains("transfer-encoding: chunked", true))
                val result = JSONObject(text.substring(separator + 4))
                val ip = result.getString("IP")
                check(ip.length in 3..45 && Regex("[0-9a-fA-F:.]+").matches(ip))
                return ExitResult(ip, result.getBoolean("IsTor"))
            }
        }
    }
}
