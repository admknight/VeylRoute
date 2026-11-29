package com.admknight.veylroute

import android.content.Context
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.net.VpnService
import org.json.JSONArray
import org.json.JSONObject
import java.net.URL
import javax.net.ssl.HttpsURLConnection

/** User-initiated, direct metadata checks are available only when no session is active. */
object ControlChecks {
    private fun httpsJson(url: String): String {
        val c = URL(url).openConnection() as HttpsURLConnection
        try {
            c.connectTimeout = 10000; c.readTimeout = 15000
            c.instanceFollowRedirects = false
            c.setRequestProperty("User-Agent", "VeylRoute-Android")
            c.setRequestProperty("Accept", "application/json")
            check(c.responseCode == 200)
            return c.inputStream.bufferedReader(Charsets.UTF_8).use { reader ->
                val buffer = CharArray(8192); val out = StringBuilder()
                while (true) {
                    val n = reader.read(buffer); if (n < 0) break
                    check(out.length + n <= 8_000_000); out.append(buffer, 0, n)
                }
                out.toString()
            }
        } finally { c.disconnect() }
    }

    fun preflight(context: Context): String {
        val prefs = context.getSharedPreferences(VeylVpnService.PREFS, Context.MODE_PRIVATE)
        val mode = prefs.getString(VeylVpnService.ROUTING_MODE, RoutingPolicy.SYSTEM_WIDE) ?: RoutingPolicy.SYSTEM_WIDE
        val key = if (mode == RoutingPolicy.SELECTED_APPS) VeylVpnService.TOR_APPS else VeylVpnService.BYPASS
        val packages = RoutingPolicy.routedPackages(mode, prefs.getStringSet(key, emptySet())?.toSet() ?: emptySet(), context.packageName)
        packages.forEach { context.packageManager.getApplicationInfo(it, 0) }
        val bridges = BridgeStore.load(context)
        val countries = RoutingPolicy.countries(prefs.getString(VeylVpnService.EXITS, "") ?: "")
        for (name in listOf("geoip", "geoip6")) context.assets.open("tor-geoip/$name").use { check(it.read() != -1) }
        val cm = context.getSystemService(ConnectivityManager::class.java)
        val caps = cm.getNetworkCapabilities(cm.activeNetwork)
        val network = if (caps?.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET) == true) "Network available; reachability not proven" else "No Internet-capable default network detected"
        return "${if (VpnService.prepare(context) == null) "VPN consent granted" else "VPN consent required"}\n$network\n" +
            "Routing and bridge settings valid · ${BridgePolicy.label(bridges.mode)}\n" +
            "${packages.size} app rules · ${countries.size} selected countries · GeoIP assets present\n" +
            "Preflight does not verify Tor, DNS or leak protection."
    }

    fun exitAvailability(): Map<String, Int> {
        val obj = JSONObject(httpsJson("https://onionoo.torproject.org/details?type=relay&running=true&flag=Exit&fields=country"))
        val relays = obj.getJSONArray("relays")
        val result = mutableMapOf<String, Int>()
        for (i in 0 until relays.length()) {
            val code = relays.getJSONObject(i).optString("country").uppercase(java.util.Locale.ROOT)
            if (code.length == 2 && code.all { it in 'A'..'Z' }) result[code] = (result[code] ?: 0) + 1
        }
        return result
    }

    data class Update(val summary: String, val url: String?)
    fun androidUpdate(): Update {
        val releases = JSONArray(httpsJson("https://api.github.com/repos/admknight/VeylRoute/releases?per_page=100"))
        val candidates = (0 until releases.length()).map { releases.getJSONObject(it) }.filter {
            !it.optBoolean("draft") && !it.optBoolean("prerelease") &&
                Regex("android-v[0-9]+\\.[0-9]+\\.[0-9]+").matches(it.optString("tag_name")) &&
                it.optJSONArray("assets")?.let { assets -> (0 until assets.length()).any { i -> assets.getJSONObject(i).optString("name").endsWith(".apk", true) } } == true
        }.sortedWith(compareByDescending<JSONObject> { it.optString("published_at") })
        val latest = candidates.firstOrNull() ?: return Update("No stable Android release is published.", null)
        val tag = latest.getString("tag_name")
        return Update("Stable Android release listed: $tag. Installation requires signature and checksum qualification.", "https://github.com/admknight/VeylRoute/releases/tag/$tag")
    }
}
