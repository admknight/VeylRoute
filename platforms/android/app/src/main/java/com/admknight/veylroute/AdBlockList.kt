package com.admknight.veylroute

import android.content.Context

/**
 * Bundled ad and tracker blocklist (StevenBlack unified hosts, MIT, pinned at build time).
 * Never downloaded at runtime. A name is blocked when it or any parent domain is listed.
 */
internal class AdBlockList(private val domains: Set<String>) {
    val size: Int get() = domains.size

    fun blocks(host: String?): Boolean {
        if (host.isNullOrEmpty() || domains.isEmpty()) return false
        var name = host.trim().trimEnd('.').lowercase(java.util.Locale.ROOT)
        if (name.isEmpty() || ':' in name || name.all { it.isDigit() || it == '.' }) return false // IP literals carry no name
        while (true) {
            if (name in domains) return true
            val dot = name.indexOf('.')
            if (dot < 0 || dot == name.length - 1) return false
            name = name.substring(dot + 1)
            if ('.' !in name) return false // never block a whole top-level domain
        }
    }

    companion object {
        const val ASSET = "adblock/domains.txt"
        @Volatile private var cached: AdBlockList? = null

        fun parse(lines: Sequence<String>): AdBlockList =
            AdBlockList(lines.map { it.trim().lowercase(java.util.Locale.ROOT) }.filter { it.isNotEmpty() && !it.startsWith("#") && '.' in it }.toHashSet())

        /** Loads once per process. Fails closed to an empty list only if the asset is missing. */
        fun load(context: Context): AdBlockList = cached ?: synchronized(this) {
            cached ?: runCatching {
                context.assets.open(ASSET).bufferedReader(Charsets.US_ASCII).useLines { parse(it) }
            }.getOrElse { AdBlockList(emptySet()) }.also { cached = it }
        }
    }
}
