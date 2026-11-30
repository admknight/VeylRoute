package com.admknight.veylroute

import java.net.InetAddress
import java.net.Inet6Address
import java.util.Base64

object BridgePolicy {
    const val DIRECT = "direct"
    const val OBFS4 = "obfs4"
    const val WEBTUNNEL = "webtunnel"
    const val SNOWFLAKE = "snowflake"
    const val AUTO = "auto_bridges"
    val modes = setOf(DIRECT, OBFS4, WEBTUNNEL, SNOWFLAKE, AUTO)

    fun label(mode: String): String = when (mode) {
        OBFS4 -> "Private obfs4"
        WEBTUNNEL -> "Private WebTunnel"
        SNOWFLAKE -> "Snowflake"
        AUTO -> "Automatic bridges (no direct fallback)"
        else -> "Direct Tor"
    }

    fun parse(text: String): List<String> {
        require(text.length <= 32768) { "Bridge input is too long." }
        val rows = text.lines().map { it.trim() }.filter { it.isNotEmpty() }
        require(rows.size <= 32) { "Enter at most 32 bridge lines." }
        return rows.mapIndexed { index, line ->
            val error = "Invalid private bridge on line ${index + 1}."
            require(line.none { it.code < 32 || it.code > 126 }) { error }
            val tokens = line.split(Regex(" +")).let { if (it.first().equals("Bridge", true)) it.drop(1) else it }
            require(tokens.size in 4..5 && tokens[0] in setOf(OBFS4, WEBTUNNEL)) { error }
            require(validAddress(tokens[1])) { error }
            require(Regex("[0-9a-fA-F]{40}").matches(tokens[2])) { error }
            val args = tokens.drop(3).associate { item ->
                val pair = item.split("=", limit = 2)
                require(pair.size == 2) { error }
                pair[0] to pair[1]
            }
            require(args.size == tokens.size - 3) { error }
            if (tokens[0] == WEBTUNNEL) {
                require(args.keys.all { it in setOf("url", "ver") } && "url" in args) { error }
                val url = runCatching { java.net.URI(args.getValue("url")) }.getOrNull()
                require(url != null && url.scheme == "https" && !url.host.isNullOrBlank() && url.userInfo == null && url.fragment == null && url.rawPath.isNotEmpty()) { error }
                val version = args["ver"]
                require(version == null || Regex("[0-9]+(\\.[0-9]+){1,3}").matches(version)) { error }
                return@mapIndexed "webtunnel ${tokens[1]} ${tokens[2]} url=${args["url"]}" + (version?.let { " ver=$it" } ?: "")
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
        require(mode in modes) { "Invalid connection method." }
        if (mode in setOf(OBFS4, WEBTUNNEL)) {
            require(lines.any { it.startsWith("$mode ") }) { "Add at least one valid $mode bridge." }
        }
    }

    fun activeLines(mode: String, lines: List<String>): List<String> {
        val privateLines = parse(lines.joinToString("\n"))
        validateMode(mode, privateLines)
        return when (mode) {
            DIRECT -> emptyList()
            SNOWFLAKE -> PublicBridges.snowflake
            AUTO -> privateLines + PublicBridges.snowflake
            else -> privateLines.filter { it.startsWith("$mode ") }
        }
    }

    fun torLines(mode: String, lines: List<String>, ports: Map<String, Int>): List<String> {
        val configured = activeLines(mode, lines)
        if (mode == DIRECT) return listOf("UseBridges 0")
        val permitted = configured.map { it.substringBefore(' ') }.toSet()
        require(ports.keys.all { it in permitted } && ports.values.all { it in 1..65535 }) { "Invalid bridge transport listener." }
        val active = if (mode == AUTO) configured.filter { it.substringBefore(' ') in ports.keys } else configured
        val transports = active.map { it.substringBefore(' ') }.toSet()
        require(transports.isNotEmpty() && transports.all { ports[it] in 1..65535 }) { "Selected bridge transport is unavailable." }
        val order = ports.keys.filter { it in transports }
        return listOf("UseBridges 1") + order.map { "ClientTransportPlugin $it socks5 127.0.0.1:${ports.getValue(it)}" } +
            order.flatMap { name -> active.filter { it.startsWith("$name ") }.map { "Bridge $it" } }
    }

    fun torLines(mode: String, lines: List<String>, port: Int?): List<String> =
        torLines(mode, lines, if (port == null) emptyMap() else mapOf(mode to port))
}
