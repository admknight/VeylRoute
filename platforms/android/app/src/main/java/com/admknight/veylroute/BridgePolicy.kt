package com.admknight.veylroute

import java.net.InetAddress
import java.net.Inet6Address
import java.util.Base64

object BridgePolicy {
    const val DIRECT = "direct"
    const val OBFS4 = "obfs4"

    fun parse(text: String): List<String> {
        require(text.length <= 32768) { "Bridge input is too long." }
        val rows = text.lines().map { it.trim() }.filter { it.isNotEmpty() }
        require(rows.size <= 32) { "Enter at most 32 bridge lines." }
        return rows.mapIndexed { index, line ->
            val error = "Invalid obfs4 bridge on line ${index + 1}."
            require(line.none { it.code < 32 || it.code > 126 }) { error }
            val tokens = line.split(Regex(" +")).let { if (it.first().equals("Bridge", true)) it.drop(1) else it }
            require(tokens.size == 5 && tokens[0] == "obfs4") { error }
            require(validAddress(tokens[1])) { error }
            require(Regex("[0-9a-fA-F]{40}").matches(tokens[2])) { error }
            val args = tokens.drop(3).associate { item ->
                val pair = item.split("=", limit = 2)
                require(pair.size == 2) { error }
                pair[0] to pair[1]
            }
            val cert = args["cert"]
            require(cert != null && Regex("[A-Za-z0-9+/]{70}={0,2}").matches(cert)) { error }
            require(runCatching { Base64.getDecoder().decode(cert).size == 52 }.getOrDefault(false)) { error }
            require(args.keys == setOf("cert", "iat-mode") && args["iat-mode"] in setOf("0", "1", "2")) { error }
            "obfs4 ${tokens[1]} ${tokens[2]} cert=$cert iat-mode=${args["iat-mode"]}"
        }.distinct()
    }

    private fun validAddress(value: String): Boolean {
        val port = value.substringAfterLast(':', "").toIntOrNull() ?: return false
        if (port !in 1..65535) return false
        val host = value.substringBeforeLast(':', "")
        if (host.startsWith("[") && host.endsWith("]")) {
            val literal = host.substring(1, host.length - 1)
            if (!literal.contains(':') || !Regex("[0-9a-fA-F:.]+").matches(literal)) return false
            return runCatching { InetAddress.getByName(literal) is Inet6Address }.getOrDefault(false)
        }
        val parts = host.split('.')
        return parts.size == 4 && parts.all { part ->
            Regex("[0-9]{1,3}").matches(part) && (part.toIntOrNull() ?: -1) in 0..255
        }
    }

    fun validateMode(mode: String, lines: List<String>) {
        require(mode in setOf(DIRECT, OBFS4)) { "Invalid connection method." }
        require(mode != OBFS4 || lines.isNotEmpty()) { "Add at least one valid obfs4 bridge." }
    }

    fun torLines(mode: String, lines: List<String>, port: Int?): List<String> {
        validateMode(mode, lines)
        if (mode == DIRECT) return listOf("UseBridges 0")
        require(port != null && port in 1..65535) { "obfs4 transport is unavailable." }
        val validated = parse(lines.joinToString("\n"))
        require(validated.isNotEmpty()) { "Add at least one valid obfs4 bridge." }
        return listOf("UseBridges 1", "ClientTransportPlugin obfs4 socks5 127.0.0.1:$port") +
            validated.map { "Bridge $it" }
    }
}
