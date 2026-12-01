package com.admknight.veylroute

import java.util.Locale

/** Candidate-only policy. Runtime readiness is distinct from release qualification. */
object RoutingPolicy {
    const val SYSTEM_WIDE = "system_wide"
    const val SELECTED_APPS = "selected_apps"
    const val VPN_QUALIFIED = false
    const val TUN_IPV4 = "198.18.0.1"
    const val TUN_IPV6 = "fd42:7665:796c::1"
    const val DNS_IPV4 = "198.18.0.2"
    const val MTU = 1500
    private val isoCountries = Locale.getISOCountries().toSet()
    private val packagePattern = Regex("[A-Za-z][A-Za-z0-9_]*(\\.[A-Za-z][A-Za-z0-9_]*)+")

    fun countries(input: String): Set<String> =
        input.split(Regex("[,\\s]+")).filter { it.isNotEmpty() }
            .map { it.uppercase(Locale.ROOT) }.toSet().also {
                require(it.all(isoCountries::contains)) { "Enter valid ISO two-letter country codes." }
            }

    fun validateBypass(packages: Set<String>, ownPackage: String): Set<String> =
        packages.toSet().also { require(it.all { name -> name != ownPackage && packagePattern.matches(name) }) }

    fun routedPackages(mode: String, selected: Set<String>, ownPackage: String): Set<String> {
        require(mode in setOf(SYSTEM_WIDE, SELECTED_APPS)) { "Invalid routing mode." }
        val valid = validateBypass(selected, ownPackage)
        require(mode != SELECTED_APPS || valid.isNotEmpty()) { "Select at least one app to route through Tor." }
        return valid
    }

    fun startupFailureLabel(stage: String, reason: String): String =
        "Startup failed at $stage ($reason). Captured traffic remains blocked. Stop VPN before retrying."

    fun torReady(bootstrap: String?, circuit: String?, socksPort: Int?): Boolean =
        bootstrap != null && Regex("(?:^|\\s)PROGRESS=100(?:\\s|$)").containsMatchIn(bootstrap) &&
            circuit == "1" && socksPort != null && socksPort in 1024..65535

    fun loopbackPort(listener: String?): Int? =
        listener?.trim()?.removeSurrounding("\"")?.let { text ->
            Regex("127\\.0\\.0\\.1:([0-9]{1,5})").matchEntire(text)?.groupValues?.get(1)?.toIntOrNull()
        }?.takeIf { it in 1024..65535 }

    fun chooseExits(countries: Set<String>, randomSingle: Boolean, choose: (List<String>) -> String = { it.random() }): Set<String> =
        if (randomSingle && countries.isNotEmpty()) setOf(choose(countries.sorted()).also { require(it in countries) }) else countries

    fun torConfig(countries: Set<String>, geoip: String?, geoip6: String?, bridgeMode: String = BridgePolicy.DIRECT, bridges: List<String> = emptyList(), bridgePort: Int? = null): String =
        torConfig(countries, geoip, geoip6, bridgeMode, bridges, if (bridgePort == null) emptyMap() else mapOf(bridgeMode to bridgePort))

    fun torConfig(countries: Set<String>, geoip: String?, geoip6: String?, bridgeMode: String, bridges: List<String>, bridgePorts: Map<String, Int>, exitHoldMinutes: Int = ExitHoldPolicy.DEFAULT): String {
        require(countries.all(isoCountries::contains))
        fun quote(path: String): String {
            require(path.none { it == '\n' || it == '\r' || it == '"' || it == '\\' })
            return "\"$path\""
        }
        return buildString {
            appendLine("SocksPort auto")
            appendLine("HTTPTunnelPort 0")
            appendLine("ClientOnly 1")
            appendLine("SafeLogging 1")
            appendLine("Log notice stdout")
            appendLine(ExitHoldPolicy.torLine(exitHoldMinutes))
            BridgePolicy.torLines(bridgeMode, bridges, bridgePorts).forEach { appendLine(it) }
            if (countries.isNotEmpty()) {
                require(!geoip.isNullOrBlank() && !geoip6.isNullOrBlank())
                appendLine("GeoIPFile " + quote(geoip))
                appendLine("GeoIPv6File " + quote(geoip6))
                appendLine("ExitNodes " + countries.sorted().joinToString(",") { "{$it}".lowercase(Locale.ROOT) })
            }
        }
    }

    fun tunnelConfig(port: Int, policy: NetworkPolicy = NetworkPolicy(DnsMode.MAPPED, emptySet()), username: String? = null, password: String? = null): String {
        require(port in 1024..65535)
        require((username == null) == (password == null))
        require(username == null || (Regex("[a-zA-Z0-9]{16,64}").matches(username) && Regex("[a-zA-Z0-9]{16,64}").matches(requireNotNull(password))))
        require((policy.dns == DnsMode.MAPPED && policy.bypass.isEmpty() && !policy.blockAds) || username != null)
        val auth = if (username == null) "" else "\n  username: $username\n  password: $password"
        val mapping = if (policy.dns == DnsMode.MAPPED) "\nmapdns:\n  address: $DNS_IPV4\n  port: 53\n  network: 100.64.0.0\n  netmask: 255.192.0.0\n  cache-size: 10000" else ""
        return """
tunnel:
  name: tun0
  mtu: $MTU
  ipv4: $TUN_IPV4
  ipv6: '$TUN_IPV6'
  icmp: 'off'
socks5:
  address: 127.0.0.1
  port: $port
  udp: 'udp'$auth$mapping
misc:
  log-file: null
  log-level: error
""".trimIndent()
    }
}
