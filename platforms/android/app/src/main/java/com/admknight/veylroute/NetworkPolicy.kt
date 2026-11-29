package com.admknight.veylroute

import java.net.IDN
import java.util.Locale

enum class DnsMode(val title: String, val host: String?, val path: String?) {
    MAPPED("Tor mapped DNS", null, null),
    CLOUDFLARE("Cloudflare DoH via Tor", "cloudflare-dns.com", "/dns-query"),
    GOOGLE("Google DoH via Tor", "dns.google", "/dns-query"),
    QUAD9("Quad9 DoH via Tor", "dns.quad9.net", "/dns-query");
    companion object {
        fun parse(value: String): DnsMode = entries.firstOrNull { it.name == value } ?: error("Unknown DNS policy")
    }
}

data class NetworkPolicy(val dns: DnsMode, val bypass: Set<String>) {
    init {
        require(bypass.size <= 64)
        require(bypass.all { host(it) == it })
        require(dns == DnsMode.MAPPED || bypass.isEmpty()) { "Exact-host bypass requires mapped DNS. Clear host exceptions before choosing DoH." }
    }
    fun direct(name: String?, port: Int): Boolean =
        dns == DnsMode.MAPPED && port == 443 && name != null &&
            runCatching { host(name) in bypass }.getOrDefault(false)

    companion object {
        const val DNS_PREF = "dns_policy"
        const val HOST_PREF = "direct_https_hosts"
        fun host(text: String): String {
            val ascii = IDN.toASCII(text.trim().trimEnd('.'), IDN.USE_STD3_ASCII_RULES).lowercase(Locale.ROOT)
            require(ascii.length in 4..253 && ascii.split('.').size >= 2 && ascii.split('.').all {
                it.length in 1..63 && Regex("[a-z0-9](?:[a-z0-9-]*[a-z0-9])?").matches(it)
            } && ascii.substringAfterLast('.').any { it in 'a'..'z' })
            require(!ascii.endsWith(".onion") && !ascii.endsWith(".local") && !ascii.endsWith(".localhost") && !ascii.endsWith(".internal"))
            return ascii
        }
        fun hosts(text: String): Set<String> {
            require(text.length <= 16384)
            val result = text.split(Regex("[,\\s]+")).filter { it.isNotBlank() }.map(::host).toSet()
            require(result.size <= 64)
            return result
        }

        /** No literal or private/link-local/CGNAT destination may be directly exempted. IPv4 only. */
        fun publicV4(bytes: ByteArray): Boolean {
            if (bytes.size != 4) return false
            val a = bytes.map { it.toInt() and 255 }
            return a[0] in 1..223 && a[0] !in setOf(10,127) &&
                !(a[0] == 100 && a[1] in 64..127) && !(a[0] == 169 && a[1] == 254) &&
                !(a[0] == 172 && a[1] in 16..31) &&
                !(a[0] == 192 && (a[1] == 168 || a[1] == 0 || a[1] == 2 || (a[1] == 88 && a[2] == 99))) &&
                !(a[0] == 198 && (a[1] in 18..19 || a[1] == 51)) &&
                !(a[0] == 203 && a[1] == 0 && a[2] == 113)
        }
    }
}
