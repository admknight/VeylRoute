package com.admknight.veylroute

import java.net.IDN
import java.net.URI
import java.util.Locale

enum class DnsMode(val title: String, val host: String?, val path: String?) {
    MAPPED("Tor mapped DNS", null, null),
    CLOUDFLARE("Cloudflare DoH via Tor", "cloudflare-dns.com", "/dns-query"),
    GOOGLE("Google DoH via Tor", "dns.google", "/dns-query"),
    QUAD9("Quad9 DoH via Tor", "dns.quad9.net", "/dns-query"),
    CUSTOM("Custom HTTPS DNS via Tor", null, null);
    companion object {
        fun parse(value: String): DnsMode = entries.firstOrNull { it.name == value } ?: error("Unknown DNS policy")
    }
}

data class NetworkPolicy(val dns: DnsMode, val bypass: Set<String>, val customDoh: String? = null, val blockAds: Boolean = false) {
    private val endpoint = if (customDoh.isNullOrBlank()) null else parseDoh(customDoh)
    val dohHost: String? get() = if (dns == DnsMode.CUSTOM) endpoint?.host else dns.host
    val dohPath: String? get() = if (dns == DnsMode.CUSTOM) endpoint?.rawPath else dns.path
    init {
        require(bypass.size <= 64)
        require(bypass.all { host(it) == it })
        require(dns == DnsMode.MAPPED || bypass.isEmpty()) { "Exact-host bypass requires mapped DNS. Clear host exceptions before choosing DoH." }
        require(dns != DnsMode.CUSTOM || endpoint != null) { "Enter a valid HTTPS DNS endpoint." }
    }
    fun direct(name: String?, port: Int): Boolean =
        dns == DnsMode.MAPPED && port == 443 && name != null &&
            runCatching { host(name) in bypass }.getOrDefault(false)

    companion object {
        const val DNS_PREF = "dns_policy"
        const val HOST_PREF = "direct_https_hosts"
        const val CUSTOM_DOH_PREF = "custom_doh_endpoint"
        const val ADS_PREF = "block_ads"
        fun parseDoh(text: String): URI {
            require(text.length in 12..512 && text.all { it.code in 33..126 }) { "Invalid HTTPS DNS endpoint." }
            val uri = runCatching { URI(text) }.getOrElse { throw IllegalArgumentException("Invalid HTTPS DNS endpoint.") }
            require(uri.scheme == "https" && uri.host != null && uri.userInfo == null && uri.fragment == null && uri.rawQuery == null && uri.port in setOf(-1,443)) { "Use an HTTPS hostname on port 443, without credentials, query or fragment." }
            require(host(uri.host) == uri.host.lowercase(Locale.ROOT))
            require(uri.rawPath.isNotEmpty() && uri.rawPath.startsWith('/') && Regex("/[A-Za-z0-9/_~.%-]*").matches(uri.rawPath)) { "Enter an HTTPS DNS path, such as /dns-query." }
            require(!uri.rawPath.contains("%", true)) { "Use an unescaped DNS path." }
            return uri
        }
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
