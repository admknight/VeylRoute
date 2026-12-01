package com.admknight.veylroute

import java.util.Base64
import java.util.Locale

/** Shared, bounded settings model. No Android/Compose dependency. */
enum class Appearance(val title: String) { SYSTEM("System default"), DARK("Dark"), LIGHT("Light") }

/** How long Tor reuses a circuit (same exit IP) for new connections. Tor's default is 10 minutes. */
object ExitHoldPolicy {
    const val PREF = "exit_hold_minutes"
    const val DEFAULT = 10
    val allowed = listOf(10, 30, 60)
    fun validate(minutes: Int): Int = if (minutes in allowed) minutes else DEFAULT
    fun torLine(minutes: Int): String = "MaxCircuitDirtiness " + validate(minutes) * 60
    fun label(minutes: Int): String = when (validate(minutes)) { 10 -> "10 minutes (Tor default)"; 60 -> "1 hour"; else -> "$minutes minutes" }
}

object RotationPolicy {
    const val PREF = "circuit_rotation_minutes"
    val allowed = listOf(0, 5, 10, 15, 30, 60)
    fun validate(minutes: Int): Int = minutes.also { require(it in allowed) { "Unsupported circuit interval." } }
    fun next(now: Long, minutes: Int): Long? {
        validate(minutes); require(now >= 0)
        return if (minutes == 0) null else Math.addExact(now, minutes * 60_000L)
    }
    fun due(now: Long, deadline: Long?, ready: Boolean) = ready && deadline != null && now >= deadline
}

data class ConnectionPreferences(
    val exits: Set<String>, val randomExit: Boolean, val routingMode: String,
    val bypassApps: Set<String>, val torApps: Set<String>, val dns: DnsMode,
    val customDoh: String, val hosts: Set<String>, val bridgeMode: String,
    val bridgeLines: List<String>, val reconnect: Boolean, val rotation: Int,
    val appearance: Appearance
) {
    fun validated(ownPackage: String): ConnectionPreferences {
        require(exits == RoutingPolicy.countries(exits.joinToString(",")))
        require(bypassApps.size <= 512 && torApps.size <= 512)
        RoutingPolicy.validateBypass(bypassApps, ownPackage)
        RoutingPolicy.validateBypass(torApps, ownPackage)
        RoutingPolicy.routedPackages(routingMode, if (routingMode == RoutingPolicy.SELECTED_APPS) torApps else bypassApps, ownPackage)
        val policy = NetworkPolicy(dns, hosts, customDoh.takeIf { it.isNotBlank() })
        val normalized = BridgePolicy.parse(bridgeLines.joinToString("\n"))
        BridgePolicy.validateMode(bridgeMode, normalized)
        RotationPolicy.validate(rotation)
        return copy(bridgeLines = normalized, customDoh = policy.customDoh.orEmpty())
    }
    fun summary() = "${BridgePolicy.label(bridgeMode)} · ${if (routingMode == RoutingPolicy.SELECTED_APPS) "${torApps.size} selected apps" else "System-wide · ${bypassApps.size} app exceptions"} · ${exits.sorted().joinToString(", ").ifEmpty { "Automatic exits" }} · ${dns.title} · ${hosts.size} host exceptions"
}

/** Versioned portable format. Private bridge lines are admitted ONLY for encrypted local profile records. */
object SettingsCodec {
    private const val HEADER = "VEYLROUTE-SETTINGS/1"
    const val MAX_BYTES = 256 * 1024
    private val keys = setOf("exits","random","routing","bypass","selected","dns","doh","hosts","bridge","reconnect","rotation","appearance","private")
    private val enc = Base64.getUrlEncoder().withoutPadding()
    private val dec = Base64.getUrlDecoder()
    private fun pack(s: String) = enc.encodeToString(s.toByteArray(Charsets.UTF_8))
    private fun unpack(s: String): String {
        require(s.length <= MAX_BYTES && s.all { it in 'A'..'Z' || it in 'a'..'z' || it in '0'..'9' || it == '-' || it == '_' })
        val raw = dec.decode(s)
        val text = raw.toString(Charsets.UTF_8)
        require(text.toByteArray(Charsets.UTF_8).contentEquals(raw)) { "Invalid settings encoding." }
        return text
    }
    private fun list(s: Set<String>) = s.sorted().joinToString("\n")
    private fun split(s: String): Set<String> = if (s.isEmpty()) emptySet() else s.split('\n').also { require(it.none(String::isBlank) && it.size == it.distinct().size) }.toSet()
    fun encode(p: ConnectionPreferences, includePrivate: Boolean = false): String {
        val fields = linkedMapOf("exits" to list(p.exits), "random" to p.randomExit.toString(), "routing" to p.routingMode,
            "bypass" to list(p.bypassApps), "selected" to list(p.torApps), "dns" to p.dns.name,
            "doh" to p.customDoh, "hosts" to list(p.hosts), "bridge" to p.bridgeMode,
            "reconnect" to p.reconnect.toString(), "rotation" to p.rotation.toString(), "appearance" to p.appearance.name,
            "private" to if (includePrivate) "included" else "omitted")
        if (includePrivate) fields["bridgeLines"] = p.bridgeLines.joinToString("\n")
        return (HEADER + "\n" + fields.entries.joinToString("\n") { (k,v) -> "$k=${pack(v)}" } + "\n").also { require(it.toByteArray().size <= MAX_BYTES) }
    }
    fun decode(text: String, existingBridgeLines: List<String>, ownPackage: String, allowPrivate: Boolean = false): ConnectionPreferences {
        require(text.toByteArray().size <= MAX_BYTES) { "Settings file too large." }
        val lines = text.lineSequence().filter { it.isNotEmpty() }.toList()
        require(lines.firstOrNull() == HEADER) { "Unsupported settings format." }
        val fields = linkedMapOf<String,String>()
        for (line in lines.drop(1)) {
            val k = line.substringBefore('='); require('=' in line && k !in fields)
            require(k in keys || (allowPrivate && k == "bridgeLines")) { "Unexpected settings field." }
            fields[k] = unpack(line.substringAfter('='))
        }
        require(keys.all(fields::containsKey)) { "Incomplete settings file." }
        fun s(k: String) = fields.getValue(k)
        fun bool(k: String) = when(s(k)) { "true" -> true; "false" -> false; else -> error("Invalid boolean.") }
        val private = s("private")
        require(private == "omitted" || (private == "included" && allowPrivate)) { "Private bridge import is not permitted." }
        require(fields.containsKey("bridgeLines") == (private == "included"))
        val bridgeLines = if (private == "included") BridgePolicy.parse(s("bridgeLines")) else existingBridgeLines
        return ConnectionPreferences(split(s("exits")), bool("random"), s("routing"), split(s("bypass")), split(s("selected")),
            DnsMode.parse(s("dns")), s("doh"), split(s("hosts")), s("bridge"), bridgeLines, bool("reconnect"),
            s("rotation").toInt(), Appearance.valueOf(s("appearance"))).validated(ownPackage)
    }
}

/** Prioritize confirmed prior method, without adding direct Tor to any automatic attempt. */
object TransportSelection {
    fun order(available: Set<String>, previous: String?): List<String> {
        val allowed = listOf(BridgePolicy.OBFS4, BridgePolicy.WEBTUNNEL, BridgePolicy.SNOWFLAKE)
        require(available.all { it in allowed }) { "Automatic selection accepts bridge transports only." }
        return (listOfNotNull(previous?.takeIf { it in available }) + allowed.filter { it in available }).distinct()
    }
    fun observed(circuitStatus: String, bridgeLines: List<String>): String? {
        val fp = Regex("[0-9A-Fa-f]{40}")
        val mapping = bridgeLines.mapNotNull { line ->
            val t = line.split(' '); if (t.size < 3 || !fp.matches(t[2])) null else t[2].uppercase(Locale.ROOT) to t[0]
        }.groupBy({it.first}, {it.second})
        val circuits = circuitStatus.lineSequence().filter { it.contains(" BUILT ") && it.split(' ').contains("PURPOSE=GENERAL") }.toList()
        if (circuits.isEmpty()) return null
        val methods = circuits.map { line ->
            val guard = line.split(' ').getOrNull(2)?.substringBefore(',')?.removePrefix("$")?.take(40)?.uppercase(Locale.ROOT)
            mapping[guard]?.distinct()?.singleOrNull() ?: return null
        }.distinct()
        return methods.singleOrNull()?.takeIf { it in order(setOf(BridgePolicy.OBFS4, BridgePolicy.WEBTUNNEL, BridgePolicy.SNOWFLAKE), null) }
    }
}
