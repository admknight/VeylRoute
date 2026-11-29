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
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import java.util.Locale

private val Navy = Color(0xFF091625)
private val PanelColor = Color(0xFF142539)
private val Cyan = Color(0xFF38C7D5)
private val Muted = Color(0xFFB4C1CE)
private enum class Page(val title: String) { HOME("Home"), EXITS("Exits"), APPS("Apps"), BRIDGES("Bridges"), SETTINGS("Settings"), UPDATES("Updates"), ABOUT("About") }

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
        val status by SessionState.status
        var exits by remember { mutableStateOf(prefs.getString(VeylVpnService.EXITS, "") ?: "") }
        var bypass by remember { mutableStateOf(prefs.getStringSet(VeylVpnService.BYPASS, emptySet())?.toSet() ?: emptySet()) }
        var routingMode by remember { mutableStateOf(prefs.getString(VeylVpnService.ROUTING_MODE, RoutingPolicy.SYSTEM_WIDE) ?: RoutingPolicy.SYSTEM_WIDE) }
        var torApps by remember { mutableStateOf(prefs.getStringSet(VeylVpnService.TOR_APPS, emptySet())?.toSet() ?: emptySet()) }
        val loadedBridge = remember { runCatching { BridgeStore.load(this) } }
        var bridgeMode by remember { mutableStateOf(loadedBridge.getOrNull()?.mode ?: BridgePolicy.DIRECT) }
        var bridgeText by remember { mutableStateOf(loadedBridge.getOrNull()?.lines?.joinToString("\n") ?: "") }
        var bridgeMessage by remember { mutableStateOf(if (loadedBridge.isFailure) "Saved bridge settings could not be opened. Re-enter and save them." else "") }
        var bridgeDirty by remember { mutableStateOf(false) }
        var countrySearch by remember { mutableStateOf("") }
        var appSearch by remember { mutableStateOf("") }
        var exitError by remember { mutableStateOf<String?>(null) }
        val countries = remember { Locale.getISOCountries().map { code -> code to Locale("", code).getDisplayCountry(Locale.getDefault()) }.sortedBy { it.second.lowercase(Locale.ROOT) } }
        var saved by remember { mutableStateOf(false) }
        var consentNotice by remember { mutableStateOf(false) }
        var stopNotice by remember { mutableStateOf(false) }
        val scheme = darkColorScheme(primary = Cyan, background = Navy, surface = PanelColor, onBackground = Color.White, onSurface = Color.White)
        MaterialTheme(colorScheme = scheme) {
            Surface(modifier = Modifier.fillMaxSize(), color = Navy, contentColor = Color.White) {
            Column(Modifier.fillMaxSize().background(Navy).safeDrawingPadding()) {
                Row(Modifier.fillMaxWidth().padding(18.dp), verticalAlignment = Alignment.CenterVertically) {
                    Image(painterResource(R.drawable.veylroute_mark), "VeylRoute logo", Modifier.size(40.dp))
                    Spacer(Modifier.width(12.dp))
                    Column {
                        Text("VeylRoute", fontWeight = FontWeight.Bold, style = MaterialTheme.typography.titleLarge)
                        Text("Android 1.0.0 development • not qualified", color = Muted, style = MaterialTheme.typography.labelMedium)
                    }
                }
                Row(Modifier.fillMaxWidth().padding(horizontal = 10.dp), horizontalArrangement = Arrangement.spacedBy(3.dp)) {
                    listOf(Page.HOME, Page.EXITS, Page.APPS, Page.BRIDGES).forEach { item ->
                        TextButton(onClick = { page = item }, modifier = Modifier.weight(1f)) {
                            Text(item.title, color = if (page == item) Cyan else Muted)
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
                                Text("Bootstrap: ${status.progress}%", color = Muted)
                            }
                            Spacer(Modifier.height(16.dp))
                            InfoCard("Connection setup", (if (routingMode == RoutingPolicy.SELECTED_APPS) "Selected apps only" else "System-wide") + " · " + if (bridgeMode == BridgePolicy.OBFS4) "obfs4 bridges" else "Direct Tor")
                            if (bridgeDirty) Text("Save bridge changes before connecting.", color = Cyan)
                            Button(onClick = { consentNotice = true }, enabled = !status.active && BuildConfig.DEBUG && !bridgeDirty && (routingMode != RoutingPolicy.SELECTED_APPS || torApps.isNotEmpty()), modifier = Modifier.fillMaxWidth()) { Text("Connect (development)") }
                            if (routingMode == RoutingPolicy.SELECTED_APPS && torApps.isEmpty()) Text("Choose apps on the Apps page first.", color = Cyan)
                            OutlinedButton(onClick = { stopNotice = true }, enabled = status.active && status.phase != Phase.STOPPING, modifier = Modifier.fillMaxWidth()) { Text("Stop VPN") }
                            OutlinedButton(onClick = { command(VeylVpnService.NEW_CIRCUIT) }, enabled = status.phase == Phase.TEST_ROUTING, modifier = Modifier.fillMaxWidth()) { Text("New Circuit") }
                            InfoCard("Qualification", "Test build only. Do not rely on this application for anonymity. Tor does not carry arbitrary UDP; DNS, IPv6 and recovery require device testing.")
                            Spacer(Modifier.height(12.dp))
                            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                                Text("Activity", fontWeight = FontWeight.SemiBold, modifier = Modifier.weight(1f))
                                TextButton(onClick = {
                                    val clipboard = getSystemService(android.content.ClipboardManager::class.java)
                                    clipboard.setPrimaryClip(android.content.ClipData.newPlainText("VeylRoute diagnostics", SessionState.events.value.joinToString("\n")))
                                }, enabled = SessionState.events.value.isNotEmpty()) { Text("Copy log") }
                            }
                            SessionState.events.value.forEach { Text(it, color = Muted, style = MaterialTheme.typography.bodySmall) }
                        }
                        Page.EXITS -> {
                            val selected = remember(exits) { runCatching { RoutingPolicy.countries(exits) }.getOrDefault(emptySet()) }
                            Text("Choose one or more exit countries. Automatic uses Tor's normal exit selection. Changes apply on the next connection.", color = Muted)
                            if (status.active) Text("Stop VPN before changing routing settings.", color = Cyan)
                            InfoCard("Selected exits", if (selected.isEmpty()) "Automatic" else selected.sorted().joinToString(", ") { code -> countries.firstOrNull { it.first == code }?.second ?: code })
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
                                        Text("$name ($code)", modifier = Modifier.weight(1f))
                                    }
                                }
                                if (filtered.isEmpty()) item { Text("No matching countries.", color = Muted) }
                            }
                            exitError?.let { Text(it, color = MaterialTheme.colorScheme.error) }
                            Button(enabled = !status.active, onClick = {
                                try {
                                    val normalized = RoutingPolicy.countries(exits).sorted().joinToString(",")
                                    prefs.edit().putString(VeylVpnService.EXITS, normalized).apply()
                                    exits = normalized; saved = true; exitError = null
                                } catch (e: IllegalArgumentException) { exitError = e.message }
                            }, modifier = Modifier.fillMaxWidth()) { Text("Save exit selection") }
                            if (saved) Text("Saved. Applies on next connection.", color = Cyan)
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
                            Text(if (selectedOnly) "Only checked apps are captured by the VPN. Other apps use normal connectivity." else "Checked apps bypass Tor and use normal connectivity.", color = Muted)
                            Text("VeylRoute itself is excluded for Tor transport. Only launcher-visible apps are listed. Changes apply on next start.", color = Muted)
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
                            if (status.active) Text("Stop VPN before changing routing settings.", color = Cyan)
                            OutlinedTextField(value = appSearch, onValueChange = { appSearch = it }, label = { Text("Search installed apps") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                            Text("${currentApps.size} apps " + if (selectedOnly) "selected for Tor" else "excluded", color = Muted)
                            val filtered = apps.filter { (name, label) -> name.contains(appSearch, ignoreCase = true) || label.contains(appSearch, ignoreCase = true) }
                            if (filtered.isEmpty()) Text("No matching apps.", color = Muted)
                            filtered.forEach { (name, label) ->
                                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                                    Checkbox(checked = name in currentApps, enabled = !status.active, onCheckedChange = { checked ->
                                        setApps(if (checked) currentApps + name else currentApps - name)
                                    })
                                    Column {
                                        Text(label)
                                        Text(name, color = Muted, style = MaterialTheme.typography.bodySmall)
                                    }
                                }
                            }
                        }
                        Page.BRIDGES -> {
                            Text("Connection method", fontWeight = FontWeight.SemiBold)
                            listOf(BridgePolicy.DIRECT to "Direct Tor", BridgePolicy.OBFS4 to "Private obfs4 bridges").forEach { (mode, label) ->
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    RadioButton(selected = bridgeMode == mode, enabled = !status.active, onClick = { bridgeMode = mode; bridgeDirty = true; bridgeMessage = "" })
                                    Text(label)
                                }
                            }
                            Text("Paste complete obfs4 bridge lines, one per line. Your saved list is encrypted with Android Keystore. Bridge details are not included in activity logs.", color = Muted)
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
                                        "Format valid: ${lines.size} bridge(s). Connectivity not tested."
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
                            if (bridgeMessage.isNotBlank()) Text(bridgeMessage, color = Cyan)
                            Spacer(Modifier.height(16.dp))
                            Text("Get new bridges", fontWeight = FontWeight.SemiBold)
                            Text("These external services are operated by the Tor Project. Request obfs4 lines and paste them above. The bot accepts /obfs4. Email requests use Gmail or Riseup.", color = Muted)
                            listOf("Official bridge website" to "https://bridges.torproject.org/",
                                "Telegram bridge bot" to "https://t.me/GetBridgesBot",
                                "Email bridge request" to "mailto:bridges@torproject.org?subject=get%20transport%20obfs4",
                                "Tor bridge help" to "https://support.torproject.org/tor-browser/circumvention/getting-bridges/").forEach { (label, link) ->
                                OutlinedButton(onClick = {
                                    try { startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(link))) }
                                    catch (_: Exception) { bridgeMessage = "Cannot open this service on the device." }
                                }, modifier = Modifier.fillMaxWidth()) { Text(label) }
                            }
                            InfoCard("Transport status", "obfs4 is integrated as a development candidate. No silent direct-Tor fallback. WebTunnel and Snowflake remain pending.")
                        }
                        Page.SETTINGS -> {
                            InfoCard("Traffic capture", "Both IP families are routed to the test TUN. Only explicitly excluded apps and the engine UID bypass it. Always-on/lockdown and crash recovery are not yet qualified.")
                            Spacer(Modifier.height(12.dp))
                            InfoCard("Distribution", "Separate GitHub and Play variants. Release variants intentionally disabled.")
                        }
                        Page.UPDATES -> InfoCard("Application updates", "Verified per-channel update and signing continuity are release gates. No automatic installation is available in this build.")
                        Page.ABOUT -> {
                            InfoCard("VeylRoute for Android", "Version ${BuildConfig.VERSION_NAME} (build ${BuildConfig.VERSION_CODE}) | Adam Knight (@admknight)")
                            Spacer(Modifier.height(12.dp))
                            InfoCard("Licensing", "VeylRoute: MIT. Tor Android: BSD-3-Clause. HevSocks5Tunnel: MIT. Native dependency notices must be verified before distribution.")
                        }
                    }
                }
                Row(Modifier.fillMaxWidth().padding(10.dp), horizontalArrangement = Arrangement.SpaceEvenly) {
                    listOf(Page.HOME, Page.SETTINGS, Page.UPDATES, Page.ABOUT).forEach { item ->
                        TextButton(onClick = { page = item }) { Text(item.title, color = if (page == item) Cyan else Muted) }
                    }
                }
            }
            }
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
    Surface(shape = RoundedCornerShape(18.dp), color = PanelColor, modifier = Modifier.fillMaxWidth()) {
        Column(Modifier.padding(18.dp)) {
            Text(title, color = Cyan, fontWeight = FontWeight.SemiBold)
            Spacer(Modifier.height(8.dp))
            Text(value, color = Color.White)
        }
    }
}
