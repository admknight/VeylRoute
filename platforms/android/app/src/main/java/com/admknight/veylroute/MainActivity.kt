package com.admknight.veylroute

import android.app.Activity
import android.content.Intent
import android.net.Uri
import android.net.VpnService
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.enableEdgeToEdge
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.core.graphics.drawable.toBitmap
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import java.util.Locale

private val Navy = Color(0xFF091625)
private val PanelColor = Color(0xFF142539)
private val Cyan = Color(0xFF38C7D5)
private val Muted = Color(0xFFB4C1CE)
private enum class Page(val title: String) { HOME("Overview"), EXITS("Exits"), APPS("Apps"), BRIDGES("Bridges"), SETTINGS("Settings"), UPDATES("Updates"), ABOUT("About"), HELP("Setup guide"), HEALTH("Health") }

class MainActivity : ComponentActivity() {
    private val prefs by lazy { getSharedPreferences(VeylVpnService.PREFS, MODE_PRIVATE) }
    private val consent = registerForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
        if (result.resultCode == Activity.RESULT_OK) command(VeylVpnService.START)
        else SessionState.publish(SessionStatus(Phase.IDLE, "VPN permission was not granted."))
    }
    private fun connect() {
        val request = VpnService.prepare(this)
        if (request == null) command(VeylVpnService.START) else consent.launch(request)
    }
    private fun command(action: String) {
        val intent = Intent(this, VeylVpnService::class.java).setAction(action)
        if (action == VeylVpnService.START) startForegroundService(intent) else startService(intent)
    }
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge(statusBarStyle = SystemBarStyle.dark(android.graphics.Color.rgb(9, 22, 37)), navigationBarStyle = SystemBarStyle.dark(android.graphics.Color.rgb(9, 22, 37)))
        setContent { VeylRouteScreen() }
    }

    @Composable
    private fun VeylRouteScreen() {
        var page by remember { mutableStateOf(Page.HOME) }
        var lightTheme by remember { mutableStateOf(prefs.getBoolean("light_theme", false)) }
        var menu by remember { mutableStateOf(false) }
        var firstRun by remember { mutableStateOf(!prefs.getBoolean("setup_guide_seen", false)) }
        var preflight by remember { mutableStateOf("Not checked") }
        var checking by remember { mutableStateOf(false) }
        var availability by remember { mutableStateOf<Map<String, Int>?>(null) }
        var availabilityNote by remember { mutableStateOf("Availability unknown. Refresh while disconnected.") }
        var update by remember { mutableStateOf(ControlChecks.Update("Not checked", null)) }
        var stagedUpdate by remember { mutableStateOf<java.io.File?>(null) }
        var updateMessage by remember { mutableStateOf("") }
        var dnsMode by remember { mutableStateOf(runCatching { DnsMode.parse(prefs.getString(NetworkPolicy.DNS_PREF, DnsMode.MAPPED.name) ?: DnsMode.MAPPED.name) }.getOrDefault(DnsMode.MAPPED)) }
        var hostText by remember { mutableStateOf(prefs.getString(NetworkPolicy.HOST_PREF, "") ?: "") }
        var networkMessage by remember { mutableStateOf("") }
        var networkDirty by remember { mutableStateOf(false) }
        var autoReconnect by remember { mutableStateOf(prefs.getBoolean(VeylVpnService.AUTO_RECONNECT, false)) }
        var randomExit by remember { mutableStateOf(prefs.getBoolean(VeylVpnService.RANDOM_EXIT, false)) }
        val scope = rememberCoroutineScope()
        val status by SessionState.status
        var exits by remember { mutableStateOf(prefs.getString(VeylVpnService.EXITS, "") ?: "") }
        var bypass by remember { mutableStateOf(prefs.getStringSet(VeylVpnService.BYPASS, emptySet())?.toSet() ?: emptySet()) }
        var routingMode by remember { mutableStateOf(prefs.getString(VeylVpnService.ROUTING_MODE, RoutingPolicy.SYSTEM_WIDE) ?: RoutingPolicy.SYSTEM_WIDE) }
        var torApps by remember { mutableStateOf(prefs.getStringSet(VeylVpnService.TOR_APPS, emptySet())?.toSet() ?: emptySet()) }
        val loadedBridge = remember { runCatching { BridgeStore.load(this) } }
        var bridgeMode by remember { mutableStateOf(loadedBridge.getOrNull()?.mode ?: BridgePolicy.AUTO) }
        var bridgeText by remember { mutableStateOf(loadedBridge.getOrNull()?.lines?.joinToString("\n") ?: "") }
        var bridgeMessage by remember { mutableStateOf(if (loadedBridge.isFailure) "Saved bridge settings could not be opened. Re-enter and save them." else "") }
        var bridgeDirty by remember { mutableStateOf(loadedBridge.isFailure) }
        var countrySearch by remember { mutableStateOf("") }
        var appSearch by remember { mutableStateOf("") }
        var exitError by remember { mutableStateOf<String?>(null) }
        val countries = remember { Locale.getISOCountries().map { code -> code to Locale("", code).getDisplayCountry(Locale.getDefault()) }.sortedBy { it.second.lowercase(Locale.ROOT) } }
        var saved by remember { mutableStateOf(false) }
        var consentNotice by remember { mutableStateOf(false) }
        var stopNotice by remember { mutableStateOf(false) }
        val scheme = if (lightTheme) lightColorScheme(primary = Color(0xFF007987), background = Color(0xFFF4F7FA), surface = Color.White, onBackground = Color(0xFF142539), onSurface = Color(0xFF142539), onSurfaceVariant = Color(0xFF475569)) else darkColorScheme(primary = Cyan, background = Navy, surface = PanelColor, onBackground = Color.White, onSurface = Color.White, onSurfaceVariant = Muted)
        val mutedColor = scheme.onSurfaceVariant
        val accentColor = scheme.primary
        SideEffect { enableEdgeToEdge(statusBarStyle = if (lightTheme) SystemBarStyle.light(android.graphics.Color.WHITE, android.graphics.Color.DKGRAY) else SystemBarStyle.dark(android.graphics.Color.rgb(9,22,37)), navigationBarStyle = if (lightTheme) SystemBarStyle.light(android.graphics.Color.WHITE, android.graphics.Color.DKGRAY) else SystemBarStyle.dark(android.graphics.Color.rgb(9,22,37))) }
        MaterialTheme(colorScheme = scheme) {
            Surface(modifier = Modifier.fillMaxSize(), color = scheme.background, contentColor = scheme.onBackground) {
            Column(Modifier.fillMaxSize().background(scheme.background).safeDrawingPadding()) {
                Row(Modifier.fillMaxWidth().padding(18.dp), verticalAlignment = Alignment.CenterVertically) {
                    Image(painterResource(R.drawable.veylroute_mark), "VeylRoute logo", Modifier.size(40.dp))
                    Spacer(Modifier.width(12.dp))
                    Column(Modifier.weight(1f)) {
                        Text("VeylRoute", fontWeight = FontWeight.Bold, style = MaterialTheme.typography.titleLarge)
                        Text("${BuildConfig.VERSION_NAME} · build ${BuildConfig.VERSION_CODE}", color = mutedColor, style = MaterialTheme.typography.labelMedium)
                    }
                    Box {
                        TextButton(onClick = { menu = true }) { Text("More") }
                        DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
                            listOf(Page.HEALTH, Page.SETTINGS, Page.UPDATES, Page.HELP, Page.ABOUT).forEach { item ->
                                DropdownMenuItem(text = { Text(item.title) }, onClick = { page = item; menu = false })
                            }
                        }
                    }
                }
                Row(Modifier.fillMaxWidth().padding(horizontal = 10.dp), horizontalArrangement = Arrangement.spacedBy(3.dp)) {
                    listOf(Page.HOME, Page.EXITS, Page.APPS, Page.BRIDGES).forEach { item ->
                        TextButton(onClick = { page = item }, modifier = Modifier.weight(1f)) {
                            Text(item.title, color = if (page == item) accentColor else mutedColor)
                        }
                    }
                }
                Column(Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(18.dp)) {
                    Text(page.title, style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.Bold)
                    Spacer(Modifier.height(16.dp))
                    when (page) {
                        Page.HOME -> {
                            InfoCard(status.phase.name.replace('_', ' '), status.detail)
                            if (status.phase == Phase.STARTING || status.phase == Phase.BLOCKED) {
                                Spacer(Modifier.height(8.dp))
                                LinearProgressIndicator(progress = { status.progress / 100f }, modifier = Modifier.fillMaxWidth())
                                Text("Bootstrap: ${status.progress}%", color = mutedColor)
                            }
                            Spacer(Modifier.height(16.dp))
                            InfoCard("Connection setup", (if (routingMode == RoutingPolicy.SELECTED_APPS) "Selected apps only" else "System-wide") + " · " + BridgePolicy.label(bridgeMode))
                            if (bridgeDirty) Text("Save bridge changes before connecting.", color = accentColor)
                            if (networkDirty) Text("Save network policy before connecting.", color = accentColor)
                            Button(onClick = { consentNotice = true }, enabled = !status.active && (BuildConfig.DEBUG || BuildConfig.QUALIFICATION_CANDIDATE || BuildConfig.QUALIFIED_RELEASE) && !bridgeDirty && !networkDirty && !checking && (routingMode != RoutingPolicy.SELECTED_APPS || torApps.isNotEmpty()), modifier = Modifier.fillMaxWidth()) { Text(if (!BuildConfig.QUALIFIED_RELEASE) "Connect (test)" else "Connect") }
                            if (routingMode == RoutingPolicy.SELECTED_APPS && torApps.isEmpty()) Text("Choose apps on the Apps page first.", color = accentColor)
                            OutlinedButton(onClick = { stopNotice = true }, enabled = status.active && status.phase != Phase.STOPPING, modifier = Modifier.fillMaxWidth()) { Text(if (status.phase == Phase.STARTING) "Cancel connection" else "Stop VPN") }
                            OutlinedButton(onClick = { command(VeylVpnService.NEW_CIRCUIT) }, enabled = status.phase == Phase.TEST_ROUTING, modifier = Modifier.fillMaxWidth()) { Text("New Circuit") }
                            InfoCard("Exit IP / session choice", if (status.active) "${SessionState.exitIp.value} · ${SessionState.sessionExits.value}" else "Disconnected")
                            OutlinedButton(onClick = { command(VeylVpnService.HEALTH) }, enabled = status.phase == Phase.TEST_ROUTING, modifier = Modifier.fillMaxWidth()) { Text("Check Tor exit IP") }
                            Text(SessionState.probe.value, color = mutedColor)
                            InfoCard("Qualification", "Development build. Tor does not carry arbitrary UDP. Captured traffic is intended to remain blocked during startup and interruption; DNS, IPv6, process-death and recovery are not qualified.")
                            Spacer(Modifier.height(12.dp))
                            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                                Text("Activity", fontWeight = FontWeight.SemiBold, modifier = Modifier.weight(1f))
                                TextButton(onClick = {
                                    val clipboard = getSystemService(android.content.ClipboardManager::class.java)
                                    clipboard.setPrimaryClip(android.content.ClipData.newPlainText("VeylRoute diagnostics", SessionState.events.value.joinToString("\n")))
                                }, enabled = SessionState.events.value.isNotEmpty()) { Text("Copy log") }
                            }
                            SessionState.events.value.forEach { Text(it, color = mutedColor, style = MaterialTheme.typography.bodySmall) }
                        }
                        Page.EXITS -> {
                            val selected = remember(exits) { runCatching { RoutingPolicy.countries(exits) }.getOrDefault(emptySet()) }
                            Text("Choose one or more exit countries. Automatic uses Tor's normal exit selection. Changes apply on the next connection.", color = mutedColor)
                            if (status.active) Text("Stop VPN before changing routing settings.", color = accentColor)
                            InfoCard("Selected exits", if (selected.isEmpty()) "Automatic" else selected.sorted().joinToString(", ") { code -> countries.firstOrNull { it.first == code }?.second ?: code })
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Checkbox(checked = randomExit, enabled = !status.active, onCheckedChange = { randomExit = it; saved = false })
                                Text("Choose one random country from the pool per connection")
                            }
                            Text(availabilityNote, color = mutedColor)
                            OutlinedButton(enabled = !status.active && !checking, onClick = {
                                checking = true; availability = null; availabilityNote = "Fetching Tor Project relay metadata directly…"
                                scope.launch {
                                    try { availability = withContext(Dispatchers.IO) { ControlChecks.exitAvailability() }; availabilityNote = "Snapshot loaded for this screen. Counts do not guarantee connectivity." }
                                    catch (_: Exception) { availabilityNote = "Availability unknown: metadata request failed." }
                                    finally { checking = false }
                                }
                            }, modifier = Modifier.fillMaxWidth()) { Text("Refresh exit availability (direct metadata request)") }
                            OutlinedTextField(value = countrySearch, onValueChange = { countrySearch = it }, label = { Text("Search countries or codes") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                            TextButton(enabled = !status.active && selected.isNotEmpty(), onClick = { exits = ""; saved = false; exitError = null }) { Text("Use automatic selection") }
                            val filtered = countries.filter { (code, name) -> name.contains(countrySearch, ignoreCase = true) || code.contains(countrySearch, ignoreCase = true) }
                            LazyColumn(Modifier.fillMaxWidth().height(320.dp)) {
                                items(filtered, key = { it.first }) { (code, name) ->
                                    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                                        Checkbox(checked = code in selected, enabled = !status.active, onCheckedChange = { checked ->
                                            exits = (if (checked) selected + code else selected - code).sorted().joinToString(",")
                                            saved = false
                                            exitError = null
                                        })
                                        Column(Modifier.weight(1f)) {
                                            Text("$name ($code)")
                                            availability?.let { Text("${it[code] ?: 0} listed exits", color = mutedColor, style = MaterialTheme.typography.bodySmall) }
                                        }
                                    }
                                }
                                if (filtered.isEmpty()) item { Text("No matching countries.", color = mutedColor) }
                            }
                            exitError?.let { Text(it, color = MaterialTheme.colorScheme.error) }
                            Button(enabled = !status.active, onClick = {
                                try {
                                    val normalized = RoutingPolicy.countries(exits).sorted().joinToString(",")
                                    prefs.edit().putString(VeylVpnService.EXITS, normalized).putBoolean(VeylVpnService.RANDOM_EXIT, randomExit).apply()
                                    exits = normalized; saved = true; exitError = null
                                } catch (e: IllegalArgumentException) { exitError = e.message }
                            }, modifier = Modifier.fillMaxWidth()) { Text("Save exit selection") }
                            if (saved) Text("Saved. Applies on next connection.", color = accentColor)
                        }
                        Page.APPS -> {
                            Text("Routing mode", fontWeight = FontWeight.SemiBold)
                            listOf(RoutingPolicy.SYSTEM_WIDE to "System-wide with direct bypass", RoutingPolicy.SELECTED_APPS to "Selected apps only").forEach { (mode, label) ->
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    RadioButton(selected = routingMode == mode, enabled = !status.active, onClick = {
                                        routingMode = mode
                                        prefs.edit().putString(VeylVpnService.ROUTING_MODE, mode).apply()
                                    })
                                    Text(label)
                                }
                            }
                            val selectedOnly = routingMode == RoutingPolicy.SELECTED_APPS
                            val currentApps = if (selectedOnly) torApps else bypass
                            val selectionKey = if (selectedOnly) VeylVpnService.TOR_APPS else VeylVpnService.BYPASS
                            fun setApps(value: Set<String>) {
                                if (selectedOnly) torApps = value else bypass = value
                                prefs.edit().putStringSet(selectionKey, value).apply()
                            }
                            Text(if (selectedOnly) "Only checked apps are captured by the VPN. Other apps use normal connectivity." else "Checked apps bypass Tor and use normal connectivity.", color = mutedColor)
                            Text("VeylRoute itself is excluded for Tor transport. Only launcher-visible apps are listed. Changes apply on next start.", color = mutedColor)
                            val apps = remember {
                                val launcher = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
                                packageManager.queryIntentActivities(launcher, 0)
                                    .map { it.activityInfo.packageName to it.loadLabel(packageManager).toString() }
                                    .filter { it.first != packageName }.distinctBy { it.first }.sortedBy { it.second.lowercase() }
                            }
                            if (currentApps.any { name -> apps.none { it.first == name } }) {
                                OutlinedButton(enabled = !status.active, onClick = {
                                    setApps(currentApps.filter { name -> apps.any { it.first == name } }.toSet())
                                }) { Text("Remove unavailable app selections") }
                            }
                            if (status.active) Text("Stop VPN before changing routing settings.", color = accentColor)
                            OutlinedTextField(value = appSearch, onValueChange = { appSearch = it }, label = { Text("Search installed apps") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                            Text("${currentApps.size} apps " + if (selectedOnly) "selected for Tor" else "excluded", color = mutedColor)
                            val filtered = apps.filter { (name, label) -> name.contains(appSearch, ignoreCase = true) || label.contains(appSearch, ignoreCase = true) }
                            if (filtered.isEmpty()) Text("No matching apps.", color = mutedColor)
                            filtered.forEach { (name, label) ->
                                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                                    Checkbox(checked = name in currentApps, enabled = !status.active, onCheckedChange = { checked ->
                                        setApps(if (checked) currentApps + name else currentApps - name)
                                    })
                                    val icon = remember(name) { runCatching { packageManager.getApplicationIcon(name).toBitmap(48,48).asImageBitmap() }.getOrNull() }
                                    icon?.let { Image(it, contentDescription = null, modifier = Modifier.size(36.dp)); Spacer(Modifier.width(10.dp)) }
                                    Column(Modifier.weight(1f)) {
                                        Text(label)
                                        Text(name, color = mutedColor, style = MaterialTheme.typography.bodySmall)
                                    }
                                }
                            }
                        }
                        Page.BRIDGES -> {
                            Text("Connection method", fontWeight = FontWeight.SemiBold)
                            listOf(BridgePolicy.OBFS4, BridgePolicy.WEBTUNNEL, BridgePolicy.SNOWFLAKE, BridgePolicy.AUTO, BridgePolicy.DIRECT).map { it to BridgePolicy.label(it) }.forEach { (mode, label) ->
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    RadioButton(selected = bridgeMode == mode, enabled = !status.active, onClick = { bridgeMode = mode; bridgeDirty = true; bridgeMessage = "" })
                                    Text(label)
                                }
                            }
                            Text("Paste complete obfs4 or WebTunnel lines, one per line. Snowflake uses built-in public configuration. Automatic mode offers configured bridges and Snowflake to Tor, never direct Tor. Saved private lines are encrypted with Android Keystore.", color = mutedColor)
                            OutlinedTextField(value = bridgeText, onValueChange = { bridgeText = it.take(32768); bridgeDirty = true; bridgeMessage = "" },
                                label = { Text("Private bridge lines") }, enabled = !status.active, minLines = 5, maxLines = 8, modifier = Modifier.fillMaxWidth())
                            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                                TextButton(enabled = !status.active, onClick = {
                                    val clip = getSystemService(android.content.ClipboardManager::class.java).primaryClip
                                    val value = clip?.takeIf { it.itemCount > 0 }?.getItemAt(0)?.text?.toString()
                                    if (value != null) { bridgeText = value.take(32768); bridgeDirty = true; bridgeMessage = "" }
                                    else bridgeMessage = "No bridge text found on clipboard."
                                }) { Text("Paste") }
                                TextButton(enabled = !status.active, onClick = {
                                    bridgeMessage = try {
                                        val lines = BridgePolicy.parse(bridgeText)
                                        BridgePolicy.validateMode(bridgeMode, lines)
                                        "Format valid: ${lines.size} private bridge(s). Connectivity not tested."
                                    } catch (e: IllegalArgumentException) { e.message ?: "Invalid bridge format." }
                                }) { Text("Validate") }
                                TextButton(enabled = !status.active, onClick = { bridgeText = ""; bridgeDirty = true; bridgeMessage = "Save to apply the cleared list." }) { Text("Clear") }
                            }
                            Button(enabled = !status.active, onClick = {
                                bridgeMessage = try {
                                    val value = BridgeStore.save(this@MainActivity, bridgeMode, bridgeText)
                                    bridgeText = value.lines.joinToString("\n")
                                    bridgeDirty = false
                                    "Saved ${value.lines.size} bridge(s). Applies on next connection."
                                } catch (e: IllegalArgumentException) { e.message ?: "Invalid bridge settings." }
                                catch (_: Exception) { "Could not save encrypted bridge settings." }
                            }, modifier = Modifier.fillMaxWidth()) { Text("Save bridge settings") }
                            if (bridgeMessage.isNotBlank()) Text(bridgeMessage, color = accentColor)
                            Spacer(Modifier.height(16.dp))
                            Text("Get new bridges", fontWeight = FontWeight.SemiBold)
                            Text("These external services are operated by the Tor Project. Request obfs4 or WebTunnel lines and paste them above. The bot accepts /obfs4. Email requests use Gmail or Riseup.", color = mutedColor)
                            listOf("Official bridge website" to "https://bridges.torproject.org/",
                                "Telegram bridge bot" to "https://t.me/GetBridgesBot",
                                "Email bridge request" to "mailto:bridges@torproject.org?subject=get%20transport%20obfs4",
                                "Tor bridge help" to "https://support.torproject.org/tor-browser/circumvention/getting-bridges/").forEach { (label, link) ->
                                OutlinedButton(onClick = {
                                    try { startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(link))) }
                                    catch (_: Exception) { bridgeMessage = "Cannot open this service on the device." }
                                }, modifier = Modifier.fillMaxWidth()) { Text(label) }
                            }
                            InfoCard("Transport status", "obfs4, WebTunnel and Snowflake are integrated as development candidates. Automatic mode configures all selected bridge transports; no direct-Tor fallback. Connectivity and privacy must be tested.")
                        }
                        Page.HEALTH -> {
                            InfoCard("Local health", status.detail)
                            InfoCard("Preflight", preflight)
                            Button(enabled = !status.active && !checking && !bridgeDirty, onClick = {
                                checking = true
                                scope.launch {
                                    preflight = try { withContext(Dispatchers.IO) { ControlChecks.preflight(this@MainActivity) } }
                                    catch (e: Exception) { "Preflight failed: ${e.javaClass.simpleName}. Review routing and bridge settings." }
                                    finally { checking = false }
                                }
                            }, modifier = Modifier.fillMaxWidth()) { Text("Run preflight") }
                            InfoCard("Exit path", SessionState.probe.value)
                            OutlinedButton(enabled = status.phase == Phase.TEST_ROUTING, onClick = { command(VeylVpnService.HEALTH) }, modifier = Modifier.fillMaxWidth()) { Text("Verify Tor SOCKS exit") }
                            InfoCard("DNS / IPv6", "Saved DNS policy: ${dnsMode.title}. Dual-stack capture is configured. Independent DNS and IPv6 leak tests: NOT RUN. An exit-IP check does not prove leak freedom.")
                            InfoCard("Recovery", "During a circuit interruption the service attempts to restore forwarding only when Tor reports ready. If startup fails or the connection stays blocked, stop explicitly and reconnect. Android process-death, Always-on and lockdown are not qualified.")
                            OutlinedButton(enabled = status.active && status.phase != Phase.STOPPING, onClick = { stopNotice = true }, modifier = Modifier.fillMaxWidth()) { Text("Stop / recover connectivity") }
                        }
                        Page.SETTINGS -> {
                            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                                Text("Light appearance", modifier = Modifier.weight(1f))
                                Switch(checked = lightTheme, onCheckedChange = { lightTheme = it; prefs.edit().putBoolean("light_theme", it).apply() })
                            }
                            InfoCard("Traffic capture", "Both IP families are routed to the test TUN. Explicitly excluded or non-selected apps and the engine UID use normal connectivity. Always-on/lockdown and crash recovery are not yet qualified.")
                            Text("DNS policy", fontWeight = FontWeight.SemiBold)
                            DnsMode.entries.forEach { mode ->
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    RadioButton(selected = dnsMode == mode, enabled = !status.active, onClick = { dnsMode = mode; networkDirty = true })
                                    Text(mode.title)
                                }
                            }
                            Text("DoH modes send only virtual DNS requests through Tor. Other UDP is blocked; apps using their own DNS may not use this provider. Actual device DNS containment is not verified.", color = mutedColor)
                            Text("Direct HTTPS host exceptions", fontWeight = FontWeight.SemiBold)
                            OutlinedTextField(value = hostText, onValueChange = { hostText = it; networkDirty = true }, enabled = !status.active, label = { Text("Exact domain names, one per line") }, minLines = 3, modifier = Modifier.fillMaxWidth())
                            Text("Optional, mapped DNS only. A listed hostname must match a readable initial TLS ClientHello before any direct DNS or public IPv4 TCP/443. Ambiguous, encrypted or fragmented hello is denied. Other ports, IP-only and unmatched requests stay on Tor. This is not URL/path isolation. Leave empty for privacy.", color = mutedColor)
                            Button(enabled = !status.active, onClick = {
                                networkMessage = try {
                                    val policy = NetworkPolicy(dnsMode, NetworkPolicy.hosts(hostText))
                                    check(prefs.edit().putString(NetworkPolicy.DNS_PREF, policy.dns.name).putString(NetworkPolicy.HOST_PREF, policy.bypass.sorted().joinToString("\n")).commit())
                                    hostText = policy.bypass.sorted().joinToString("\n")
                                    networkDirty = false
                                    "Saved for next connection."
                                } catch (e: Exception) { "Invalid settings: ${e.message ?: "review DNS and host entries"}" }
                            }, modifier = Modifier.fillMaxWidth()) { Text("Save network policy") }
                            if (networkMessage.isNotBlank()) Text(networkMessage, color = accentColor)
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Checkbox(checked = autoReconnect, enabled = !status.active, onCheckedChange = { autoReconnect = it; prefs.edit().putBoolean(VeylVpnService.AUTO_RECONNECT, it).apply() })
                                Text("Request reconnect after Android service restart")
                            }
                            OutlinedButton(onClick = { runCatching { startActivity(Intent(android.provider.Settings.ACTION_VPN_SETTINGS)) } }, modifier = Modifier.fillMaxWidth()) { Text("Android Always-on / lockdown settings") }
                            Text("Android controls Always-on and lockdown. Use system-wide without direct exceptions for lockdown. Crash and process-death behavior still requires qualification.", color = mutedColor)
                            OutlinedButton(onClick = { page = Page.HELP }, modifier = Modifier.fillMaxWidth()) { Text("Setup and troubleshooting") }
                            InfoCard("Distribution", "Channel: ${BuildConfig.FLAVOR}. " + if (BuildConfig.QUALIFICATION_CANDIDATE) "Non-debuggable qualification candidate; not qualified for privacy." else if (BuildConfig.QUALIFIED_RELEASE) "Qualified release." else "Development build.")
                        }
                        Page.UPDATES -> {
                            InfoCard("Installed components", "Tor Android 0.4.9.17.1\nHevSocks5Tunnel 2.19.3\nIPtProxy 5.9.0\nApp ${BuildConfig.VERSION_NAME} · ${BuildConfig.VERSION_CODE}\nComponents are packaged with the application.")
                            if (BuildConfig.FLAVOR == "github") {
                                Text("The check uses GitHub directly while disconnected; it never treats Windows or Linux releases as Android updates.", color = mutedColor)
                                InfoCard("Android release", update.summary)
                                OutlinedButton(enabled = !status.active && !checking, onClick = {
                                    checking = true
                                    scope.launch {
                                        stagedUpdate = null; updateMessage = ""
                                        update = try { withContext(Dispatchers.IO) { ControlChecks.androidUpdate() } }
                                        catch (_: Exception) { ControlChecks.Update("Update check failed.", null) }
                                        finally { checking = false }
                                    }
                                }, modifier = Modifier.fillMaxWidth()) { Text("Check for Android updates") }
                                update.asset?.let { asset ->
                                    Button(enabled = !status.active && !checking, onClick = {
                                        checking = true; stagedUpdate = null; updateMessage = "Downloading and verifying APK…"
                                        scope.launch {
                                            try { stagedUpdate = withContext(Dispatchers.IO) { VerifiedUpdate.stage(this@MainActivity, asset) }; updateMessage = "Verified checksum, package, version and signing certificate." }
                                            catch (_: Exception) { updateMessage = "Update could not be verified. No installation performed." }
                                            finally { checking = false }
                                        }
                                    }, modifier = Modifier.fillMaxWidth()) { Text("Download and verify update") }
                                    stagedUpdate?.let { file -> OutlinedButton(enabled = !status.active && !checking, onClick = {
                                        checking = true
                                        scope.launch {
                                            try { val install = withContext(Dispatchers.IO) { VerifiedUpdate.install(this@MainActivity, asset,file) }; if (!SessionState.status.value.active) startActivity(install) }
                                            catch (_: Exception) { updateMessage = "Install not started. Check VPN state, signing and Android install permission." }
                                            finally { checking = false }
                                        }
                                    }, modifier = Modifier.fillMaxWidth()) { Text("Install verified APK (Android confirmation)") } }
                                    OutlinedButton(enabled = !status.active, onClick = { runCatching { startActivity(Intent(android.provider.Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES, Uri.parse("package:$packageName"))) } }, modifier = Modifier.fillMaxWidth()) { Text("Android install permission") }
                                }
                                if (updateMessage.isNotBlank()) Text(updateMessage, color = mutedColor)
                                update.url?.let { link -> OutlinedButton(enabled = !status.active, onClick = {
                                    runCatching { startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(link))) }
                                }, modifier = Modifier.fillMaxWidth()) { Text("View release") } }
                            } else InfoCard("Google Play", "Updates for this variant must be provided by Google Play. No sideload updater.")
                            Text("GitHub updates require verified APK metadata, SHA-256 manifest, matching signer and Android installation confirmation. Native components are updated atomically with the APK; no independent native binary replacement. Production upgrade and signing still require qualification.", color = mutedColor)
                        }
                        Page.HELP -> {
                            InfoCard("1 · Connection method", "Choose private obfs4, WebTunnel, Snowflake or automatic bridges on Bridges. Use Direct Tor only if suitable for your network. Save the configuration.")
                            InfoCard("2 · Routing", "Choose system-wide or selected apps. Direct/bypass traffic is not protected.")
                            InfoCard("3 · Exit selection", "Automatic, fixed country, pool or one randomly selected country. No country selection guarantees access.")
                            InfoCard("4 · Preflight and connect", "Run Health preflight, accept Android VPN consent, watch progress and check the exit through SOCKS after bootstrap.")
                            InfoCard("5 · Stop and recover", "Stop or Cancel explicitly if blocked. Ordinary connectivity may resume; no privacy promise after stopping. Copy diagnostics without sharing private bridge lines.")
                            Button(onClick = { page = Page.BRIDGES }, modifier = Modifier.fillMaxWidth()) { Text("Configure bridges") }
                        }
                        Page.ABOUT -> {
                            InfoCard("VeylRoute for Android", "Version ${BuildConfig.VERSION_NAME} (build ${BuildConfig.VERSION_CODE}) | Adam Knight (@admknight)")
                            Spacer(Modifier.height(12.dp))
                            InfoCard("Licensing", "VeylRoute: MIT. Tor Android: BSD-3-Clause. HevSocks5Tunnel and IPtProxy: MIT. Public Snowflake configuration: Orbot BSD-3-Clause. Complete native and data notices remain release gates.")
                            OutlinedButton(onClick = { page = Page.UPDATES }, modifier = Modifier.fillMaxWidth()) { Text("Versions & updates") }
                            OutlinedButton(onClick = { runCatching { startActivity(Intent(Intent.ACTION_VIEW, Uri.parse("https://github.com/admknight/VeylRoute/issues"))) } }, modifier = Modifier.fillMaxWidth()) { Text("Project support") }
                        }
                    }
                }
                HorizontalDivider(color = scheme.outlineVariant)
                Row(Modifier.fillMaxWidth().padding(8.dp), horizontalArrangement = Arrangement.SpaceEvenly) {
                    listOf(Page.HEALTH, Page.SETTINGS, Page.UPDATES).forEach { item ->
                        TextButton(onClick = { page = item }) { Text(item.title, color = if (page == item) accentColor else mutedColor) }
                    }
                }
            }
            }
            if (firstRun) AlertDialog(onDismissRequest = { firstRun = false; prefs.edit().putBoolean("setup_guide_seen", true).apply() }, title = { Text("Welcome to VeylRoute") },
                text = { Text("This is a development build of the Privacy Routing Control Center. Start with Bridges and Apps, then run Preflight. Do not rely on it for anonymity until qualified.") },
                confirmButton = { TextButton(onClick = { firstRun = false; prefs.edit().putBoolean("setup_guide_seen", true).apply(); page = Page.HELP }) { Text("Setup guide") } },
                dismissButton = { TextButton(onClick = { firstRun = false; prefs.edit().putBoolean("setup_guide_seen", true).apply() }) { Text("Later") } })
            if (consentNotice) AlertDialog(onDismissRequest = { consentNotice = false }, title = { Text("Development VPN") },
                text = { Text("This is an unqualified test build. Do not rely on it for privacy. Captured apps may lose connectivity; explicitly excluded or non-selected apps and VeylRoute itself use normal networking. Continue only for controlled testing.") },
                confirmButton = { TextButton(onClick = { consentNotice = false; connect() }) { Text("Start test") } },
                dismissButton = { TextButton(onClick = { consentNotice = false }) { Text("Cancel") } })
            if (stopNotice) AlertDialog(onDismissRequest = { stopNotice = false }, title = { Text("Stop VPN?") },
                text = { Text("Stopping the VPN can restore direct Internet connectivity.") },
                confirmButton = { TextButton(onClick = { stopNotice = false; command(VeylVpnService.STOP) }) { Text("Stop") } },
                dismissButton = { TextButton(onClick = { stopNotice = false }) { Text("Cancel") } })
        }
    }
}

@Composable
private fun InfoCard(title: String, value: String) {
    Surface(shape = RoundedCornerShape(18.dp), color = MaterialTheme.colorScheme.surface, contentColor = MaterialTheme.colorScheme.onSurface, modifier = Modifier.fillMaxWidth()) {
        Column(Modifier.padding(18.dp)) {
            Text(title, color = MaterialTheme.colorScheme.primary, fontWeight = FontWeight.SemiBold)
            Spacer(Modifier.height(8.dp))
            Text(value, color = MaterialTheme.colorScheme.onSurface)
        }
    }
}
