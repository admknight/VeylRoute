package com.admknight.veylroute

import android.app.Activity
import android.content.Intent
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
                            Button(onClick = { consentNotice = true }, enabled = !status.active && BuildConfig.DEBUG, modifier = Modifier.fillMaxWidth()) { Text("Start development VPN") }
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
                            Text("Excluded apps use direct connectivity. VeylRoute itself is excluded for Tor transport. Only apps visible through Android's launcher query are listed. Changes apply on next start.", color = Muted)
                            val apps = remember {
                                val launcher = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
                                packageManager.queryIntentActivities(launcher, 0)
                                    .map { it.activityInfo.packageName to it.loadLabel(packageManager).toString() }
                                    .filter { it.first != packageName }.distinctBy { it.first }.sortedBy { it.second.lowercase() }
                            }
                            if (bypass.any { name -> apps.none { it.first == name } }) {
                                OutlinedButton(enabled = !status.active, onClick = {
                                    bypass = bypass.filter { name -> apps.any { it.first == name } }.toSet()
                                    prefs.edit().putStringSet(VeylVpnService.BYPASS, bypass).apply()
                                }) { Text("Remove unavailable app selections") }
                            }
                            if (status.active) Text("Stop VPN before changing routing settings.", color = Cyan)
                            OutlinedTextField(value = appSearch, onValueChange = { appSearch = it }, label = { Text("Search installed apps") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                            Text("${bypass.size} apps excluded", color = Muted)
                            val filtered = apps.filter { (name, label) -> name.contains(appSearch, ignoreCase = true) || label.contains(appSearch, ignoreCase = true) }
                            if (filtered.isEmpty()) Text("No matching apps.", color = Muted)
                            filtered.forEach { (name, label) ->
                                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                                    Checkbox(checked = name in bypass, enabled = !status.active, onCheckedChange = { checked ->
                                        bypass = if (checked) bypass + name else bypass - name
                                        prefs.edit().putStringSet(VeylVpnService.BYPASS, bypass).apply()
                                    })
                                    Column {
                                        Text(label)
                                        Text(name, color = Muted, style = MaterialTheme.typography.bodySmall)
                                    }
                                }
                            }
                        }
                        Page.BRIDGES -> InfoCard("obfs4", "Transport integration and secure bridge storage remain a v1.0 release gate. Do not use direct Tor where it is unsuitable.")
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
                text = { Text("This is an unqualified test build. Do not rely on it for privacy. Captured apps may lose connectivity; bypassed apps and VeylRoute itself use direct networking. Continue only for controlled testing.") },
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
