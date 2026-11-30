package com.admknight.veylroute

import org.junit.Test

class ModernizationPolicyTest {
    @Test fun modernizationPolicies() { ModernizationChecks.runAll() }
}

object ModernizationChecks {
    private const val pkg = "com.admknight.veylroute"
    private val cert = java.util.Base64.getEncoder().withoutPadding().encodeToString(ByteArray(52))
    private val obfs = "obfs4 192.0.2.1:443 ${"A".repeat(40)} cert=$cert iat-mode=0"
    private val web = "webtunnel 192.0.2.2:443 ${"B".repeat(40)} url=https://example.org/path ver=0.0.1"
    private val base = ConnectionPreferences(setOf("DE","US"),true,RoutingPolicy.SYSTEM_WIDE,setOf("com.example.browser"),emptySet(),DnsMode.MAPPED,"",setOf("example.org"),BridgePolicy.AUTO,listOf(obfs,web),true,15,Appearance.SYSTEM)
    fun runAll() {
        var count=0
        fun ok(label:String, test:()->Boolean) { check(test()) { "Failed: $label" }; println("PASS $label");count++ }
        fun reject(label:String, test:()->Unit) { ok(label) { runCatching { test() }.isFailure } }
        val local=base.validated(pkg)
        val portable=SettingsCodec.encode(local)
        ok("portable roundtrip retains approved settings and existing bridge pool") { SettingsCodec.decode(portable,local.bridgeLines,pkg)==local }
        ok("portable export contains no private bridge field") { portable.lineSequence().none { it.startsWith("bridgeLines=") } && !portable.contains(cert) && !portable.contains(obfs) }
        ok("portable restore without saved bridges keeps automatic mode only") { SettingsCodec.decode(portable,emptyList(),pkg).bridgeLines.isEmpty() }
        val encryptedPayload=SettingsCodec.encode(local,includePrivate=true)
        ok("private profile payload roundtrip") { SettingsCodec.decode(encryptedPayload,emptyList(),pkg,allowPrivate=true)==local }
        reject("private profile payload rejected from portable import") { SettingsCodec.decode(encryptedPayload,emptyList(),pkg) }
        reject("explicit obfs4 restore cannot silently switch direct") { SettingsCodec.decode(SettingsCodec.encode(local.copy(bridgeMode=BridgePolicy.OBFS4)),emptyList(),pkg) }
        reject("unknown imported fields rejected") { SettingsCodec.decode(portable+"session_requested=dHJ1ZQ\n",local.bridgeLines,pkg) }
        reject("duplicate imported field rejected") { SettingsCodec.decode(portable+portable.lineSequence().first{it.startsWith("dns=")}+"\n",local.bridgeLines,pkg) }
        reject("oversized settings rejected") { SettingsCodec.decode("a".repeat(SettingsCodec.MAX_BYTES+1),emptyList(),pkg) }
        reject("selected apps cannot become empty system-wide") { local.copy(routingMode=RoutingPolicy.SELECTED_APPS,torApps=emptySet()).validated(pkg) }
        reject("engine UID not admitted as bypass choice") { local.copy(bypassApps=setOf(pkg)).validated(pkg) }
        reject("invalid exit country rejected") { local.copy(exits=setOf("ZZ")).validated(pkg) }
        reject("invalid circuit schedule rejected") { local.copy(rotation=1).validated(pkg) }
        ok("rotation defaults to off") { RotationPolicy.next(1000,0)==null }
        ok("rotation due only when routing is ready") { val next=RotationPolicy.next(1000,5);next==301000L && !RotationPolicy.due(300999,next,true) && !RotationPolicy.due(301000,next,false) && RotationPolicy.due(301000,next,true) }
        ok("last observed bridge prioritized") { TransportSelection.order(setOf(BridgePolicy.OBFS4,BridgePolicy.SNOWFLAKE),BridgePolicy.SNOWFLAKE)==listOf(BridgePolicy.SNOWFLAKE,BridgePolicy.OBFS4) }
        reject("automatic ordering rejects direct Tor") { TransportSelection.order(setOf(BridgePolicy.DIRECT),null) }
        ok("automatic transport failure omits failed bridge, retains no-direct policy") { val cfg=BridgePolicy.torLines(BridgePolicy.AUTO,local.bridgeLines,mapOf(BridgePolicy.WEBTUNNEL to 9001)); cfg.contains("UseBridges 1") && !cfg.contains("UseBridges 0") && cfg.any{it.startsWith("Bridge webtunnel ")} && cfg.none{it.startsWith("Bridge obfs4 ")||it.startsWith("Bridge snowflake ")} }
        reject("all transport failures remain blocked") { BridgePolicy.torLines(BridgePolicy.AUTO,local.bridgeLines,emptyMap<String,Int>()) }
        reject("explicit bridge cannot fall back to another") { BridgePolicy.torLines(BridgePolicy.OBFS4,local.bridgeLines,mapOf(BridgePolicy.WEBTUNNEL to 9001)) }
        ok("recognized built circuit provides method evidence") { TransportSelection.observed("1 BUILT $${"A".repeat(40)}~guard,$${"C".repeat(40)}~middle PURPOSE=GENERAL",local.bridgeLines)==BridgePolicy.OBFS4 }
        ok("unknown or mixed bridge circuit evidence is not a false observation") { TransportSelection.observed("1 BUILT $${"A".repeat(40)} PURPOSE=GENERAL\n2 BUILT $${"B".repeat(40)} PURPOSE=GENERAL",local.bridgeLines)==null && TransportSelection.observed("1 BUILT $${"C".repeat(40)} PURPOSE=GENERAL",local.bridgeLines)==null }
        val custom=NetworkPolicy(DnsMode.CUSTOM,emptySet(),"https://dns.example.org/dns-query")
        ok("custom DoH host and path normalized to safe request fields") { custom.dohHost=="dns.example.org" && custom.dohPath=="/dns-query" }
        for (bad in listOf("http://dns.example.org/dns-query","https://user:pass@dns.example.org/dns-query","https://127.0.0.1/dns-query","https://dns.example.org:444/dns-query","https://dns.example.org/dns-query?token=x","https://dns.example.org/a%0d%0a","https://dns.example.org/dns-query#fragment","https://dns.example.org")) reject("reject custom endpoint: $bad") { NetworkPolicy(DnsMode.CUSTOM,emptySet(),bad) }
        reject("custom DoH cannot mix direct host exceptions") { NetworkPolicy(DnsMode.CUSTOM,setOf("example.org"),"https://dns.example.org/dns-query") }
        reject("custom DoH requires authenticated local SOCKS boundary") { RoutingPolicy.tunnelConfig(9001,custom) }
        ok("custom DoH config has no synthetic DNS mapping") { val cfg=RoutingPolicy.tunnelConfig(9001,custom,"a".repeat(32),"b".repeat(32)); !cfg.contains("mapdns:") && cfg.contains("username: ") }
        val now=1_800_000_000_000L
        val fresh=ExitAvailability(mapOf("US" to 2),now-60_000,now)
        ok("fresh zero and unknown distinguished") { fresh.count("US",now)==2 && fresh.count("PK",now)==0 && fresh.unavailable(setOf("PK","US"),now)==setOf("PK") }
        ok("stale data cannot prohibit countries") { fresh.count("PK",now+7*3_600_000L)==null && fresh.unavailable(setOf("PK"),now+7*3_600_000L).isEmpty() }
        ok("future or invalid snapshots do not count as fresh") { !ExitAvailability(emptyMap(),now+600_000,now).fresh(now) }
        ok("compact windows use bottom navigation") { !AdaptiveLayoutPolicy.useRail(320f, 600f, 1f) && !AdaptiveLayoutPolicy.useRail(599f, 800f, 1f) }
        ok("medium and expanded windows use navigation rail") { AdaptiveLayoutPolicy.useRail(600f, 500f, 1f) && AdaptiveLayoutPolicy.useRail(1200f, 800f, 1f) }
        ok("short landscape or enlarged text avoids cramped rail") { !AdaptiveLayoutPolicy.useRail(840f, 320f, 1f) && !AdaptiveLayoutPolicy.useRail(840f, 400f, 1.8f) }
        ok("wide dashboard splits but enlarged text stays stacked") { AdaptiveLayoutPolicy.splitDashboard(680f,1f) && !AdaptiveLayoutPolicy.splitDashboard(680f,1.8f) && !AdaptiveLayoutPolicy.splitDashboard(320f,1f) }
        ok("list and connection control sizes remain bounded") { AdaptiveLayoutPolicy.listHeight(280f)==140f && AdaptiveLayoutPolicy.listHeight(1200f)==420f && AdaptiveLayoutPolicy.powerSize(200f,280f)==88f && AdaptiveLayoutPolicy.powerSize(800f,1000f)==148f }
        ok("page padding follows usable width") { AdaptiveLayoutPolicy.pagePadding(320f)==12f && AdaptiveLayoutPolicy.pagePadding(400f)==18f && AdaptiveLayoutPolicy.pagePadding(840f)==24f }
        ok("Material You is supported only on Android 12 and later") { !VeylThemePolicy.supportsWallpaper(29) && !VeylThemePolicy.supportsWallpaper(30) && VeylThemePolicy.supportsWallpaper(31) && VeylThemePolicy.supportsWallpaper(36) }
        ok("wallpaper colors respect explicit choice and older-device fallback") { !VeylThemePolicy.useWallpaper(30,true) && !VeylThemePolicy.useWallpaper(36,false) && VeylThemePolicy.useWallpaper(31,true) }
        ok("system appearance follows night mode") { VeylThemePolicy.dark(Appearance.SYSTEM,true) && !VeylThemePolicy.dark(Appearance.SYSTEM,false) }
        ok("explicit appearance overrides system night mode") { VeylThemePolicy.dark(Appearance.DARK,false) && !VeylThemePolicy.dark(Appearance.LIGHT,true) }
        fun luminance(argb:Long):Double {
            fun linear(shift:Int):Double {
                val x=((argb shr shift) and 255).toDouble()/255.0
                return if(x<=0.04045) x/12.92 else Math.pow((x+0.055)/1.055,2.4)
            }
            return .2126*linear(16)+.7152*linear(8)+.0722*linear(0)
        }
        fun contrast(a:Long,b:Long):Double { val x=luminance(a);val y=luminance(b); return (maxOf(x,y)+.05)/(minOf(x,y)+.05) }
        for ((name,scheme) in listOf("Light" to VeylThemePolicy.light,"Dark" to VeylThemePolicy.dark)) {
            val lowest=scheme.textPairs().minOf { (a,b)->contrast(a,b) }
            ok("$name signature palette text contrast >= 4.5:1 (minimum %.2f:1)".format(java.util.Locale.ROOT,lowest)) { lowest>=4.5 }
            val dark = name == "Dark"
            val stateLowest = StateColors.State.entries.minOf { s -> minOf(contrast(StateColors.argb(s,dark),scheme.background), contrast(StateColors.argb(s,dark),scheme.containerLow)) }
            ok("$name connection-state colours readable >= 4.5:1 (minimum %.2f:1)".format(java.util.Locale.ROOT,stateLowest)) { stateLowest>=4.5 }
        }
        ok("every phase maps to a state colour") { Phase.entries.map { StateColors.state(it) }.toSet() == StateColors.State.entries.toSet() }
        val attempts=AutomaticBridgeAttempts(setOf(BridgePolicy.OBFS4,BridgePolicy.WEBTUNNEL,BridgePolicy.SNOWFLAKE),BridgePolicy.WEBTUNNEL,100L,50L)
        val full=RoutingPolicy.torConfig(emptySet(),null,null,BridgePolicy.AUTO,local.bridgeLines,mapOf(BridgePolicy.OBFS4 to 9001,BridgePolicy.WEBTUNNEL to 9002,BridgePolicy.SNOWFLAKE to 9003))
        val first=attempts.initialConfig(full)
        ok("automatic starts with last observed family only, preserving listener declarations") { attempts.current==BridgePolicy.WEBTUNNEL && first.lines().filter{it.startsWith("Bridge ")}.all{it.startsWith("Bridge webtunnel ")} && first.lines().count{it.startsWith("ClientTransportPlugin ")}==3 && "UseBridges 0" !in first }
        ok("startup waits for bounded first attempt") { attempts.poll(0,true,false)==AutomaticBridgeAttempts.Decision.WAIT && attempts.poll(99,true,false)==AutomaticBridgeAttempts.Decision.WAIT && attempts.poll(100,true,false)==AutomaticBridgeAttempts.Decision.ADVANCE }
        attempts.beginAdvance(100)
        ok("forwarding forbidden while previous circuits drain") { attempts.current==BridgePolicy.OBFS4 && !attempts.canForward && attempts.draining && attempts.bridgeCommands(local.bridgeLines).all { it=="UseBridges 1" || it.startsWith("Bridge obfs4 ") } }
        ok("drain timeout bounded") { attempts.poll(149,true,false)==AutomaticBridgeAttempts.Decision.WAIT && attempts.poll(150,true,false)==AutomaticBridgeAttempts.Decision.DRAIN_TIMEOUT }
        attempts.finishDrain()
        ok("successful control transition permits readiness evaluation only") { attempts.canForward && !attempts.draining && attempts.poll(151,true,false)==AutomaticBridgeAttempts.Decision.WAIT }
        ok("network outage pauses attempt budget") { attempts.poll(200,false,false)==AutomaticBridgeAttempts.Decision.WAIT && attempts.poll(9000,true,false)==AutomaticBridgeAttempts.Decision.WAIT && attempts.poll(9099,true,false)==AutomaticBridgeAttempts.Decision.WAIT && attempts.poll(9100,true,false)==AutomaticBridgeAttempts.Decision.ADVANCE }
        attempts.beginAdvance(9100); attempts.finishDrain()
        ok("last permitted method is Snowflake, not direct") { attempts.current==BridgePolicy.SNOWFLAKE && attempts.position==attempts.total && attempts.bridgeCommands(PublicBridges.snowflake).all{it=="UseBridges 1" || it.startsWith("Bridge snowflake ")} }
        ok("healthy connection resets next attempt budget") { attempts.poll(10000,true,true)==AutomaticBridgeAttempts.Decision.WAIT && attempts.poll(50000,true,false)==AutomaticBridgeAttempts.Decision.WAIT }
        ok("exhaustion blocks all future forwarding") { attempts.poll(50100,true,false)==AutomaticBridgeAttempts.Decision.EXHAUSTED && !attempts.canForward && attempts.poll(50101,true,true)==AutomaticBridgeAttempts.Decision.EXHAUSTED }
        reject("automatic attempt construction cannot admit direct") { AutomaticBridgeAttempts(setOf(BridgePolicy.DIRECT),null) }
        reject("automatic attempt construction requires a bridge listener") { AutomaticBridgeAttempts(emptySet(),null) }
        val terminal=AutomaticBridgeAttempts(setOf(BridgePolicy.SNOWFLAKE),null)
        terminal.fail()
        ok("failed control transition is terminal") { !terminal.canForward && terminal.poll(0,true,true)==AutomaticBridgeAttempts.Decision.EXHAUSTED }
        println("TOTAL $count passed")
    }
}
