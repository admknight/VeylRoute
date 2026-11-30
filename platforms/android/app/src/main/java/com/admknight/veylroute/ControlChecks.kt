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
    private fun httpsJson(url: String, guard: () -> Unit = {}): String {
        guard()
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
                    guard()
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
        val networkPolicy = ConnectionSettings.network(prefs)
        val bridges = BridgeStore.load(context)
        val countries = RoutingPolicy.countries(prefs.getString(VeylVpnService.EXITS, "") ?: "")
        for (name in listOf("geoip", "geoip6")) context.assets.open("tor-geoip/$name").use { check(it.read() != -1) }
        val cm = context.getSystemService(ConnectivityManager::class.java)
        val caps = cm.getNetworkCapabilities(cm.activeNetwork)
        val network = if (caps?.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET) == true) "Network available; reachability not proven" else "No Internet-capable default network detected"
        return "${if (VpnService.prepare(context) == null) "VPN consent granted" else "VPN consent required"}\n$network\n" +
            "Routing and bridge settings valid · ${BridgePolicy.label(bridges.mode)}\n" +
            "${packages.size} app rules · ${countries.size} selected countries · GeoIP assets present\n" +
            "${networkPolicy.dns.title} · ${networkPolicy.bypass.size} exact host exceptions\n" +
            "Preflight does not verify Tor, DNS or leak protection."
    }

    fun exitAvailability(): ExitAvailability {
        val obj = JSONObject(httpsJson("https://onionoo.torproject.org/details?type=relay&running=true&flag=Exit&fields=country"))
        val relays = obj.getJSONArray("relays")
        val result = mutableMapOf<String, Int>()
        for (i in 0 until relays.length()) {
            val code = relays.getJSONObject(i).optString("country").uppercase(java.util.Locale.ROOT)
            if (code.length == 2 && code.all { it in 'A'..'Z' }) result[code] = (result[code] ?: 0) + 1
        }
        val published = java.time.LocalDateTime.parse(obj.getString("relays_published"), java.time.format.DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss")).toInstant(java.time.ZoneOffset.UTC).toEpochMilli()
        return ExitAvailability(result, published, System.currentTimeMillis())
    }

    /** Connection Assist. Direct request only while disconnected, like other metadata checks. */
    internal fun fetchBridges(context: Context, country: String?): BridgeAssist.Result {
        check(!SessionState.status.value.active) { "Disconnect before fetching bridges." }
        check(!context.getSharedPreferences(VeylVpnService.PREFS, Context.MODE_PRIVATE).getBoolean(VeylVpnService.SESSION_REQUESTED, false))
        val c = URL(BridgeAssist.ENDPOINT).openConnection() as HttpsURLConnection
        try {
            c.connectTimeout = 15000; c.readTimeout = 20000
            c.instanceFollowRedirects = false
            c.requestMethod = "POST"; c.doOutput = true
            c.setRequestProperty("Content-Type", "application/vnd.api+json")
            c.setRequestProperty("User-Agent", "VeylRoute-Android")
            c.outputStream.use { it.write(BridgeAssist.requestBody(country).toByteArray(Charsets.UTF_8)) }
            check(c.responseCode == 200) { "Bridge service unavailable (" + c.responseCode + ")" }
            val body = c.inputStream.bufferedReader(Charsets.UTF_8).use { reader ->
                val buffer = CharArray(8192); val out = StringBuilder()
                while (true) { val n = reader.read(buffer); if (n < 0) break; check(out.length + n <= 512 * 1024); out.append(buffer, 0, n) }
                out.toString()
            }
            return BridgeAssist.parse(body)
        } finally { c.disconnect() }
    }

    data class Update(val summary: String, val url: String?, val asset: VerifiedUpdate.Asset? = null, val notes: String = "", val checked: Boolean = false)
    fun androidUpdate(context: Context): Update {
        val guard = { VerifiedUpdate.eligible(context) }
        guard()
        // Look the repository up by its permanent ID, so any future rename keeps updates working.
        val repo = runCatching {
            val metadata = JSONObject(httpsJson(UpdatePolicy.repositoryApi(),guard))
            UpdatePolicy.trustedRepository(metadata.getLong("id"), metadata.getString("full_name"))
        }.getOrElse { error("Official repository identity unavailable") }
        val releases = JSONArray(httpsJson(UpdatePolicy.releasesApi(),guard))
        val candidates = (0 until releases.length()).map { releases.getJSONObject(it) }.filter {
            !it.optBoolean("draft") && !it.optBoolean("prerelease") &&
                Regex("android-v[0-9]+\\.[0-9]+\\.[0-9]+").matches(it.optString("tag_name")) &&
                it.optJSONArray("assets")?.let { assets -> (0 until assets.length()).any { i -> assets.getJSONObject(i).optString("name").endsWith(".apk", true) } } == true
        }.filter { runCatching { UpdatePolicy.version(it.getString("tag_name")) }.isSuccess }
            .sortedWith { a,b -> UpdatePolicy.compare(UpdatePolicy.version(b.getString("tag_name")),UpdatePolicy.version(a.getString("tag_name"))) }
        val latest = candidates.firstOrNull() ?: return Update("No stable Android release is published.", null, checked=true)
        val tag = latest.getString("tag_name")
        if ((BuildConfig.QUALIFIED_RELEASE || BuildConfig.PUBLIC_DISTRIBUTION) && UpdatePolicy.compare(UpdatePolicy.version(tag),UpdatePolicy.version(BuildConfig.VERSION_NAME)) <= 0) return Update("You have the latest version.",null,notes=latest.optString("body").take(5000),checked=true)
        val assets = latest.getJSONArray("assets")
        val list = (0 until assets.length()).map { assets.getJSONObject(it) }
        val name = UpdatePolicy.selectAsset(tag, android.os.Build.SUPPORTED_ABIS.toList(), list.map { it.optString("name") })
        val apk = list.singleOrNull { it.optString("name") == name }
        val sum = list.singleOrNull { it.optString("name") == "SHA256SUMS-Android.txt" }
        val digest = apk?.optString("digest")?.takeIf { it.startsWith("sha256:") }?.removePrefix("sha256:")
        val url = "https://github.com/$repo/releases/tag/$tag"
        val asset = if (name != null && apk != null && sum != null && digest != null && Regex("[0-9a-f]{64}").matches(digest)) {
            val bytes = apk.optLong("size",0L)
            require(bytes in 1..200L*1024*1024) { "Invalid APK size." }
            val candidate = VerifiedUpdate.Asset(tag,name,apk.getString("browser_download_url"),digest,sum.getString("browser_download_url"),bytes)
            UpdatePolicy.validateAsset(tag,name,candidate.url,digest,candidate.checksumUrl)
            candidate
        } else null
        val summary = if (asset == null) "Stable Android release $tag has no compatible verified update metadata." else {
            val abi = UpdatePolicy.expectedAbis(tag,asset.name).singleOrNull() ?: "Universal"
            val bytes = apk?.optLong("size",0L) ?: 0L
            val size = if (bytes > 0) String.format(java.util.Locale.ROOT," · %.1f MB",bytes / 1_000_000.0) else ""
            "Stable Android release $tag · $abi$size"
        }
        guard()
        return Update(summary, url, asset, latest.optString("body").take(5000), checked=true)
    }
}
