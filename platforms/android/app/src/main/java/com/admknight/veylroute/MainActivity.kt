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
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.asImageBitmap
import androidx.core.graphics.drawable.toBitmap
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import java.util.Locale



class MainActivity : ComponentActivity() {
    private val prefs by lazy { getSharedPreferences(VeylVpnService.PREFS, MODE_PRIVATE) }
    private val tileAction = mutableStateOf<String?>(null)
    private val qrImage = mutableStateOf<Uri?>(null)
    // System photo picker: no camera or storage permission; only the chosen image is shared.
    private val qrPicker = registerForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri -> if (uri != null) qrImage.value = uri }
    private fun receiveTileAction(intent: Intent?) {
        val action = intent?.action
        if (action == QuickConnectTile.ACTION_CONNECT || action == QuickConnectTile.ACTION_STOP) {
            tileAction.value = action
            intent?.action = null
        }
    }
    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        receiveTileAction(intent)
    }
    private val consent = registerForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
        if (result.resultCode == Activity.RESULT_OK) command(VeylVpnService.START)
        else SessionState.publish(SessionStatus(Phase.IDLE, "VPN permission was not granted."))
    }
    private val notificationPermission = registerForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        if (!granted) android.widget.Toast.makeText(this, "VPN can still connect. Enable notifications in Settings for status and quick actions.", android.widget.Toast.LENGTH_LONG).show()
        requestVpnConsent()
    }
    private fun connect() {
        if (android.os.Build.VERSION.SDK_INT >= 33 &&
            checkSelfPermission(android.Manifest.permission.POST_NOTIFICATIONS) != android.content.pm.PackageManager.PERMISSION_GRANTED &&
            !prefs.getBoolean("notification_permission_asked", false)) {
            prefs.edit().putBoolean("notification_permission_asked", true).apply()
            notificationPermission.launch(android.Manifest.permission.POST_NOTIFICATIONS)
        } else requestVpnConsent()
    }
    private fun requestVpnConsent() {
        val request = VpnService.prepare(this)
        if (request == null) command(VeylVpnService.START) else consent.launch(request)
    }
    private fun command(action: String) {
        val intent = Intent(this, VeylVpnService::class.java).setAction(action)
        if (action == VeylVpnService.START) startForegroundService(intent) else startService(intent)
        if (action in setOf(VeylVpnService.START, VeylVpnService.STOP, VeylVpnService.NEW_CIRCUIT) &&
            prefs.getBoolean(HAPTICS_PREF, true)) {
            // Standard view feedback respects system touch-feedback settings; no vibrator permission.
            window.decorView.performHapticFeedback(android.view.HapticFeedbackConstants.VIRTUAL_KEY)
        }
    }
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge(statusBarStyle = SystemBarStyle.dark(android.graphics.Color.rgb(9, 22, 37)), navigationBarStyle = SystemBarStyle.dark(android.graphics.Color.rgb(9, 22, 37)))
        receiveTileAction(intent)
        setContent { VeylRouteScreen() }
    }

    @OptIn(ExperimentalLayoutApi::class)
    @Composable
    private fun VeylRouteScreen() {
        var page by rememberSaveable { mutableStateOf(Page.HOME) }
        var backStack by rememberSaveable { mutableStateOf(arrayListOf<String>()) }
        fun navigate(target: Page, rootSelection: Boolean = false) {
            if (rootSelection) backStack = arrayListOf()
            else if (target != page) backStack = ArrayList(backStack + page.name)
            page = target
        }
        fun back() {
            val previous = backStack.lastOrNull()
            if (previous != null) {
                page = Page.valueOf(previous)
                backStack = ArrayList(backStack.dropLast(1))
            } else if (page != page.parent()) page = page.parent()
        }
        var settingsRevision by remember { mutableIntStateOf(0) }
        var appearance by remember(settingsRevision) { mutableStateOf(ConnectionSettings.appearance(prefs)) }
        val lightTheme = !VeylThemePolicy.dark(appearance, isSystemInDarkTheme())
        var wallpaperColors by remember { mutableStateOf(prefs.getBoolean(VeylThemePolicy.WALLPAPER_PREF, false)) }
        var firstRun by remember { mutableStateOf(!prefs.getBoolean("setup_guide_seen", false)) }
        var preflight by remember { mutableStateOf("Not checked") }
        var checking by remember { mutableStateOf(false) }
        var availability by remember { mutableStateOf<ExitAvailability?>(null) }
        var availabilityClock by remember { mutableLongStateOf(System.currentTimeMillis()) }
        LaunchedEffect(availability) { while (availability != null) { availabilityClock = System.currentTimeMillis(); kotlinx.coroutines.delay(60_000) } }
        var availabilityNote by remember { mutableStateOf("Availability unknown. Refresh while disconnected.") }
        var update by remember { mutableStateOf(ControlChecks.Update("Not checked", null)) }
        var stagedUpdate by remember { mutableStateOf<java.io.File?>(null) }
        var updateMessage by remember { mutableStateOf("") }
        var updateProgress by remember { mutableIntStateOf(-2) }
        var checkingUpdate by remember { mutableStateOf(false) }
        var updatePrompt by remember { mutableStateOf(false) }
        var updateNotifications by remember { mutableStateOf(prefs.getBoolean("updates.notify",false)) }
        var lastAutoCheck by remember { mutableLongStateOf(prefs.getLong("updates.last",0L)) }
        var lastPageCheck by remember { mutableStateOf(false) }
        val loadedNetwork = remember(settingsRevision) { runCatching { ConnectionSettings.network(prefs) } }
        var dnsMode by remember(settingsRevision) { mutableStateOf(loadedNetwork.getOrNull()?.dns ?: DnsMode.MAPPED) }
        var hostText by remember(settingsRevision) { mutableStateOf(prefs.getString(NetworkPolicy.HOST_PREF, "") ?: "") }
        var networkMessage by remember(settingsRevision) { mutableStateOf(if (loadedNetwork.isFailure) "Saved network settings are invalid. Review and save a valid policy before connecting." else "") }
        var networkDirty by remember(settingsRevision) { mutableStateOf(loadedNetwork.isFailure) }
        var autoReconnect by remember(settingsRevision) { mutableStateOf(prefs.getBoolean(VeylVpnService.AUTO_RECONNECT, true)) }
        var rotation by remember(settingsRevision) { mutableIntStateOf(prefs.getInt(RotationPolicy.PREF, 0)) }
        var customDoh by remember(settingsRevision) { mutableStateOf(prefs.getString(NetworkPolicy.CUSTOM_DOH_PREF, "") ?: "") }
        var randomExit by remember(settingsRevision) { mutableStateOf(prefs.getBoolean(VeylVpnService.RANDOM_EXIT, false)) }
        val scope = rememberCoroutineScope()
        val status by SessionState.status
        var exits by remember(settingsRevision) { mutableStateOf(prefs.getString(VeylVpnService.EXITS, "") ?: "") }
        var bypass by remember(settingsRevision) { mutableStateOf(prefs.getStringSet(VeylVpnService.BYPASS, emptySet())?.toSet() ?: emptySet()) }
        var routingMode by remember(settingsRevision) { mutableStateOf(prefs.getString(VeylVpnService.ROUTING_MODE, RoutingPolicy.SYSTEM_WIDE) ?: RoutingPolicy.SYSTEM_WIDE) }
        var torApps by remember(settingsRevision) { mutableStateOf(prefs.getStringSet(VeylVpnService.TOR_APPS, emptySet())?.toSet() ?: emptySet()) }
        val loadedBridge = remember(settingsRevision) { runCatching { BridgeStore.load(this) } }
        var bridgeMode by remember(settingsRevision) { mutableStateOf(loadedBridge.getOrNull()?.mode ?: BridgePolicy.AUTO) }
        var bridgeText by remember(settingsRevision) { mutableStateOf(loadedBridge.getOrNull()?.lines?.joinToString("\n") ?: "") }
        var bridgeMessage by remember(settingsRevision) { mutableStateOf(if (loadedBridge.isFailure) "Saved bridge settings could not be opened. Re-enter and save them." else "") }
        var bridgeDirty by remember(settingsRevision) { mutableStateOf(loadedBridge.isFailure) }
        // What is actually saved; "unsaved" means the current values differ from these, not merely that a field was touched.
        fun bridgeKey(mode: String, text: String) = mode + "\n" + runCatching { BridgePolicy.parse(text).joinToString("\n") }.getOrElse { text.trim() }
        var savedBridgeKey by remember(settingsRevision) { mutableStateOf(loadedBridge.getOrNull()?.let { it.mode + "\n" + it.lines.joinToString("\n") }) }
        fun networkKey(dns: DnsMode, doh: String, hosts: String) = dns.name + "\n" + (if (dns == DnsMode.CUSTOM) doh.trim() else "") + "\n" + hosts.lines().map { it.trim().lowercase(Locale.ROOT) }.filter { it.isNotEmpty() }.sorted().joinToString(",")
        var savedNetworkKey by remember(settingsRevision) { mutableStateOf(loadedNetwork.getOrNull()?.let { networkKey(dnsMode, customDoh, hostText) }) }
        var countrySearch by remember { mutableStateOf("") }
        var showUnavailable by rememberSaveable { mutableStateOf(false) }
        var appSearch by remember { mutableStateOf("") }
        var exitError by remember { mutableStateOf<String?>(null) }
        val countries = remember { Locale.getISOCountries().map { code -> code to Locale("", code).getDisplayCountry(Locale.getDefault()) }.sortedBy { it.second.lowercase(Locale.ROOT) } }
        var saved by remember(settingsRevision) { mutableStateOf(false) }
        var consentNotice by remember { mutableStateOf(false) }
        var stopNotice by remember { mutableStateOf(false) }
        val savedExitSet = runCatching { RoutingPolicy.countries(prefs.getString(VeylVpnService.EXITS, "") ?: "") }.getOrDefault(emptySet())
        val exitDirty = runCatching { RoutingPolicy.countries(exits) }.getOrDefault(emptySet()) != savedExitSet || randomExit != prefs.getBoolean(VeylVpnService.RANDOM_EXIT, false)
        val bridgeUnsaved = bridgeDirty && (savedBridgeKey == null || bridgeKey(bridgeMode, bridgeText) != savedBridgeKey)
        val networkUnsaved = networkDirty && (savedNetworkKey == null || networkKey(dnsMode, customDoh, hostText) != savedNetworkKey)
        val dirty = bridgeUnsaved || networkUnsaved || exitDirty
        val fixPage = when { bridgeUnsaved -> Page.BRIDGES; networkUnsaved -> Page.NETWORK; exitDirty -> Page.EXITS; else -> null }
        val cannotConnect = when {
            bridgeUnsaved -> "Connection method has unsaved changes. Tap to review and save."
            networkUnsaved -> "DNS and website rules have unsaved changes. Tap to review and save."
            exitDirty -> "Location changes aren\u2019t saved. Tap to review and save."
            checking -> "Wait for the current check to finish."
            routingMode == RoutingPolicy.SELECTED_APPS && torApps.isEmpty() -> "Choose at least one app on the app routing page."
            !(BuildConfig.DEBUG || BuildConfig.QUALIFICATION_CANDIDATE || BuildConfig.QUALIFIED_RELEASE) -> "VPN unavailable in this build."
            else -> null
        }
        // Like ScopeGrid, provide a foreground check and a single install action.
        // No background direct request while connected; app-open checks require opt-in.
        fun checkUpdate(automatic: Boolean = false) {
            if (checking || status.active || BuildConfig.FLAVOR != "github") return
            checking = true; checkingUpdate = true; updateProgress = -1
            updateMessage = "Checking for a new Android version…"
            scope.launch {
                try {
                    val found = withContext(Dispatchers.IO) { ControlChecks.androidUpdate(this@MainActivity) }
                    if (update.asset != found.asset) stagedUpdate = null
                    update = found
                    updateMessage = ""
                    lastAutoCheck = System.currentTimeMillis()
                    prefs.edit().putLong("updates.last",lastAutoCheck).apply()
                    val tag = found.asset?.tag
                    if (automatic && tag != null && tag != prefs.getString("updates.skipped","") &&
                        System.currentTimeMillis() >= prefs.getLong("updates.remind",0L) && !status.active) updatePrompt = true
                } catch (_: Exception) {
                    update = ControlChecks.Update("Could not check for updates.",null)
                    stagedUpdate = null
                    updateMessage = "Check GitHub connectivity while disconnected, then try again."
                } finally { checkingUpdate = false; checking = false; updateProgress = -2 }
            }
        }
        LaunchedEffect(page,status.active) {
            if (page != Page.UPDATES) lastPageCheck = false
            else if (!status.active && !lastPageCheck && !BuildConfig.DEBUG && BuildConfig.FLAVOR == "github") {
                lastPageCheck = true
                if (!checking && !update.checked) checkUpdate()
            }
        }
        LaunchedEffect(updateNotifications,status.active) {
            if (!BuildConfig.DEBUG && BuildConfig.FLAVOR == "github" && updateNotifications && !status.active) {
                val now = System.currentTimeMillis()
                if (!checking && (lastAutoCheck <= 0L || now < lastAutoCheck || now-lastAutoCheck >= 6*60*60*1000L)) checkUpdate(true)
            }
        }
        fun downloadAndInstall(asset: VerifiedUpdate.Asset) {
            if (checking || status.active) return
            checking = true; checkingUpdate = true; updateProgress = -1
            updateMessage = "Preparing verified update…"
            scope.launch {
                try {
                    val file = withContext(Dispatchers.IO) {
                        VerifiedUpdate.stage(this@MainActivity,asset) { done,total ->
                            val percent = if (total>0) (done*100L/total).coerceIn(0,99).toInt() else -1
                            runOnUiThread { if (checkingUpdate) { updateProgress = percent; updateMessage = "Downloading verified APK…" } }
                        }
                    }
                    stagedUpdate = file
                    updateProgress = 100
                    updateMessage = "Download verified. Your application settings are retained by a signed in-place upgrade."
                    if (SessionState.status.value.active) {
                        updateMessage = "Disconnect before installing the verified update."
                    } else if (!packageManager.canRequestPackageInstalls()) {
                        updateMessage = "Allow installation in Android settings, then return and tap Install."
                        startActivity(Intent(android.provider.Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,Uri.parse("package:$packageName")))
                    } else {
                        val installer = withContext(Dispatchers.IO) { VerifiedUpdate.install(this@MainActivity,asset,file) }
                        if (!SessionState.status.value.active) startActivity(installer)
                    }
                } catch (_: Exception) {
                    updateProgress = -2
                    updateMessage = "Update interrupted or verification failed. Nothing was installed. Retry while disconnected."
                } finally { checkingUpdate = false; checking = false }
            }
        }
        val pickedQr by qrImage
        LaunchedEffect(pickedQr) {
            val uri = pickedQr ?: return@LaunchedEffect
            qrImage.value = null
            if (status.active || checking) return@LaunchedEffect
            checking = true
            bridgeMessage = try {
                val lines = withContext(Dispatchers.Default) { BridgeQr.extract(BridgeQr.decode(this@MainActivity, uri)) }
                bridgeText = lines.joinToString("\n"); bridgeDirty = true
                if (bridgeMode == BridgePolicy.DIRECT || bridgeMode == BridgePolicy.SNOWFLAKE) bridgeMode = BridgePolicy.AUTO
                "Read ${lines.size} bridge(s) from the QR code. Tap Save to use them."
            } catch (e: IllegalArgumentException) { e.message ?: "No valid bridge in this QR code." }
            catch (_: Exception) { "Couldn\u2019t read a QR code from that image." }
            finally { checking = false }
        }
        val fromTile by tileAction
        LaunchedEffect(fromTile) {
            when(fromTile) {
                QuickConnectTile.ACTION_CONNECT -> { navigate(Page.HOME, true); if (!firstRun && !status.active && cannotConnect == null) consentNotice = true }
                QuickConnectTile.ACTION_STOP -> { navigate(Page.HOME, true); if (status.active && status.phase != Phase.STOPPING) stopNotice = true }
            }
            tileAction.value = null
        }
        val scheme = veylColorScheme(appearance, wallpaperColors)
        val mutedColor = scheme.onSurfaceVariant
        val accentColor = scheme.primary
        val barColor = scheme.background.toArgb()
        SideEffect { enableEdgeToEdge(statusBarStyle = if (lightTheme) SystemBarStyle.light(barColor, android.graphics.Color.DKGRAY) else SystemBarStyle.dark(barColor), navigationBarStyle = if (lightTheme) SystemBarStyle.light(barColor, android.graphics.Color.DKGRAY) else SystemBarStyle.dark(barColor)) }
        MaterialTheme(colorScheme = scheme, shapes = VeylShapes) {
            Surface(modifier = Modifier.fillMaxSize(), color = scheme.background, contentColor = scheme.onBackground) {
            Column(Modifier.fillMaxSize().background(scheme.background).safeDrawingPadding().imePadding()) {
                if (firstRun) OnboardingScreen(openVpnSettings = { runCatching { startActivity(Intent(android.provider.Settings.ACTION_VPN_SETTINGS)) } }) {
                    firstRun = false; prefs.edit().putBoolean("setup_guide_seen", true).apply(); navigate(Page.HOME, true)
                } else
                AdaptiveShell(page, { navigate(it, true) }, if (backStack.isNotEmpty() || page != page.parent()) ({ back() }) else null) { listHeight, windowHeight ->
                    if (page != Page.HOME && backStack.isEmpty() && page == page.parent()) Text(page.title, style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.Bold)
                    when (page) {
                        Page.HOME -> {
                            val savedExits = remember(exits) { runCatching { RoutingPolicy.countries(exits) }.getOrDefault(emptySet()) }
                            val names = remember(savedExits) { savedExits.sorted().map { code -> Locale("", code).getDisplayCountry(Locale.getDefault()) } }
                            val locationTitle = when { names.isEmpty() -> "Automatic"; names.size <= 2 -> names.joinToString(", "); else -> names.take(2).joinToString(", ") + " +${names.size - 2}" }
                            val locationDetail = when { names.isEmpty() -> "Tor picks the exit \u00b7 tap to choose a country"; randomExit && names.size > 1 -> "Random from ${names.size} countries each connection"; names.size > 1 -> "Any of ${names.size} countries"; else -> "Exit country \u00b7 tap to change" }
                            HomeDashboard(status, BridgePolicy.label(bridgeMode), if (routingMode == RoutingPolicy.SELECTED_APPS) "Selected apps (${torApps.size})" else "System-wide (${bypass.size} exceptions)",
                                locationTitle, cannotConnect == null, cannotConnect,
                                connect = { consentNotice = true }, stop = { stopNotice = true }, newCircuit = { command(VeylVpnService.NEW_CIRCUIT) }, navigate = { navigate(it) }, windowHeight = windowHeight, locationDetail = locationDetail, fixSettings = fixPage?.let { target -> { navigate(target) } })
                        }
                        Page.PRIVACY -> {
                            val exceptions = (if (routingMode == RoutingPolicy.SELECTED_APPS) 0 else bypass.size) + runCatching { NetworkPolicy.hosts(hostText).size }.getOrDefault(0)
                            val alwaysOn = SessionState.alwaysOn.value
                            val lockdown = SessionState.lockdown.value
                            val checks = listOf(
                                Triple("Always-on VPN", when { alwaysOn == true && lockdown == true -> "On, with \u201cblock connections without VPN\u201d"; alwaysOn == true -> "On \u00b7 also enable \u201cblock connections without VPN\u201d"; alwaysOn == false -> "Off \u00b7 tap to open Android VPN settings"; else -> "Check in Android VPN settings" }, alwaysOn == true && lockdown == true),
                                Triple("Leak blocking", "Traffic stays blocked while connecting or reconnecting", true),
                                Triple("DNS", if (dnsMode == DnsMode.MAPPED) "Resolved through Tor" else dnsMode.title, true),
                                Triple("IPv6", "Captured \u00b7 never sent outside Tor", true),
                                Triple("Exceptions", if (routingMode == RoutingPolicy.SELECTED_APPS) "Only ${torApps.size} selected apps use Tor" else if (exceptions == 0) "No apps or websites bypass Tor" else "$exceptions apps or websites bypass Tor", routingMode != RoutingPolicy.SELECTED_APPS && exceptions == 0)
                            )
                            val good = checks.count { it.third }
                            val dark = MaterialTheme.colorScheme.background.luminance() < 0.5f
                            val okColor = androidx.compose.ui.graphics.Color(StateColors.argb(StateColors.State.CONNECTED, dark))
                            val warnColor = androidx.compose.ui.graphics.Color(StateColors.argb(StateColors.State.CONNECTING, dark))
                            Surface(Modifier.fillMaxWidth(), shape = MaterialTheme.shapes.large, color = MaterialTheme.colorScheme.surfaceContainerLow) {
                                Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                    Text("$good of ${checks.size} protections on", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                                    Text(if (good == checks.size) "Everything VeylRoute can control is set for privacy." else "Review the items marked with ! below.", color = mutedColor, style = MaterialTheme.typography.bodyMedium)
                                }
                            }
                            ListGroup(null, checks.map { (title, detail, ok) -> val row: @Composable () -> Unit = {
                                val target: () -> Unit = when (title) {
                                    "Always-on VPN" -> { { runCatching { startActivity(Intent(android.provider.Settings.ACTION_VPN_SETTINGS)) } } }
                                    "DNS" -> { { navigate(Page.NETWORK) } }
                                    "Exceptions" -> { { navigate(Page.APPS) } }
                                    else -> { { navigate(Page.HEALTH) } }
                                }
                                Box(Modifier.fillMaxWidth().clickable(role = Role.Button, onClick = target)) {
                                    ListRowContent(title, detail) {
                                        Box(Modifier.size(26.dp).background((if (ok) okColor else warnColor).copy(alpha = .16f), CircleShape), contentAlignment = Alignment.Center) {
                                            Text(if (ok) "\u2713" else "!", color = if (ok) okColor else warnColor, fontWeight = FontWeight.Bold)
                                        }
                                    }
                                }
                            }; row })
                            ListGroup("Controls", listOf(
                                GroupLink("App routing", if (routingMode == RoutingPolicy.SELECTED_APPS) "${torApps.size} selected applications" else "System-wide \u00b7 ${bypass.size} app exceptions") { navigate(Page.APPS) },
                                GroupLink("DNS & website rules", dnsMode.title) { navigate(Page.NETWORK) },
                                GroupLink("Diagnostics and leak-test status", SessionState.probe.value) { navigate(Page.HEALTH) }
                            ))
                            Text("Tor hides your IP from sites and your activity from your network. It doesn\u2019t stop sites recognising you if you sign in, and not every kind of traffic (like calls or games over UDP) can use Tor.",
                                color = mutedColor, style = MaterialTheme.typography.bodySmall)
                        }
                        Page.EXITS -> {
                            val selected = remember(exits) { runCatching { RoutingPolicy.countries(exits) }.getOrDefault(emptySet()) }
                            val countryNames = remember(countries) { countries.toMap() }
                            fun changeCountry(code: String, checked: Boolean) {
                                if (status.active || code !in countryNames || (checked && availability?.count(code, availabilityClock) == 0)) return
                                val current = runCatching { RoutingPolicy.countries(exits) }.getOrDefault(emptySet())
                                exits = (if (checked) current + code else current - code).sorted().joinToString(",")
                                saved = false
                                exitError = null
                            }
                            if (status.active) Text("Disconnect to change locations.", color = accentColor)
                            OutlinedTextField(value = countrySearch, onValueChange = { countrySearch = it }, label = { Text("Search countries or codes") }, singleLine = true,
                                shape = MaterialTheme.shapes.large, modifier = Modifier.fillMaxWidth())
                            ListGroup(null, listOf(
                                GroupSwitch("Random country each connection",
                                    if (selected.size > 1) "Picks one of your ${selected.size} countries every time you connect" else "Select two or more countries to use this",
                                    randomExit, enabled = !status.active) { randomExit = it; saved = false }
                            ))
                            ExitWorldMap(countryNames, selected, availability?.takeIf { it.fresh(availabilityClock) }?.counts, status.active, ::changeCountry)
                            exitError?.let { Text(it, color = MaterialTheme.colorScheme.error) }
                            if (exitDirty) {
                                Surface(Modifier.fillMaxWidth(), shape = MaterialTheme.shapes.large, color = MaterialTheme.colorScheme.primaryContainer) {
                                    Row(Modifier.padding(start = 16.dp, end = 8.dp, top = 8.dp, bottom = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                                        Text(if (selected.isEmpty()) "Automatic (Tor picks)" else selected.sorted().joinToString(", ") { code -> countryNames[code] ?: code },
                                            modifier = Modifier.weight(1f), color = MaterialTheme.colorScheme.onPrimaryContainer, maxLines = 2)
                                        Button(enabled = !status.active, onClick = {
                                            try {
                                                val chosen = RoutingPolicy.countries(exits)
                                                val unavailable = availability?.unavailable(chosen, System.currentTimeMillis()).orEmpty()
                                                require(unavailable.isEmpty()) { "No listed exits in the fresh snapshot: ${unavailable.sorted().joinToString()}. Refresh or change selection." }
                                                val normalized = chosen.sorted().joinToString(",")
                                                check(prefs.edit().putString(VeylVpnService.EXITS, normalized).putBoolean(VeylVpnService.RANDOM_EXIT, randomExit).commit()) { "Could not save exit settings." }
                                                exits = normalized; saved = true; exitError = null
                                            } catch (e: Exception) { exitError = e.message ?: "Could not save exit settings." }
                                        }) { Text("Save") }
                                    }
                                }
                            } else if (saved) Text("Saved. Applies on next connection.", color = accentColor)
                            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                                Text(availabilityNote, color = mutedColor, style = MaterialTheme.typography.bodySmall, modifier = Modifier.weight(1f))
                                TextButton(enabled = !status.active && !checking, onClick = {
                                    checking = true; availability = null; availabilityNote = "Checking Tor relay list…"
                                    scope.launch {
                                        try { availability = withContext(Dispatchers.IO) { ControlChecks.exitAvailability() }; availabilityClock = System.currentTimeMillis(); availabilityNote = "Relay list loaded. Counts don\u2019t guarantee a connection." }
                                        catch (_: Exception) { availabilityNote = "Couldn\u2019t load the relay list." }
                                        finally { checking = false }
                                    }
                                }) { Text("Check exits") }
                            }
                            if (availability?.fresh(availabilityClock) == false) Text("Relay list is out of date. Check exits again.", color = accentColor, style = MaterialTheme.typography.bodySmall)
                            val freshCheck = availability?.takeIf { it.fresh(availabilityClock) }
                            val matching = countries.filter { (code, name) -> name.contains(countrySearch, ignoreCase = true) || code.contains(countrySearch, ignoreCase = true) }
                            // After a fresh check, countries with no listed exits are hidden (selected ones always stay visible).
                            val hidden = if (freshCheck == null || showUnavailable) 0 else matching.count { (code, _) -> code !in selected && freshCheck.count(code, availabilityClock) == 0 }
                            val filtered = matching.filter { (code, _) -> freshCheck == null || showUnavailable || code in selected || freshCheck.count(code, availabilityClock) != 0 }
                                .sortedByDescending { it.first in selected }
                            val autoRow: @Composable () -> Unit = {
                                Row(Modifier.fillMaxWidth().heightIn(min = 56.dp).selectable(selected = selected.isEmpty(), enabled = !status.active, role = Role.RadioButton,
                                    onClick = { exits = ""; saved = false; exitError = null }).padding(horizontal = 16.dp), verticalAlignment = Alignment.CenterVertically) {
                                    Column(Modifier.weight(1f)) {
                                        Text("Automatic", fontWeight = FontWeight.SemiBold)
                                        Text("Tor picks the exit \u00b7 most reliable", color = mutedColor, style = MaterialTheme.typography.bodySmall)
                                    }
                                    RadioButton(selected = selected.isEmpty(), onClick = null, enabled = !status.active)
                                }
                            }
                            ListGroup(null, listOf(autoRow))
                            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                                Text(when { freshCheck != null && !showUnavailable -> "COUNTRIES WITH EXITS"; selected.isEmpty() -> "ALL COUNTRIES"; else -> "SELECTED FIRST \u00b7 ${selected.size} CHOSEN" },
                                    style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.Bold, color = mutedColor, modifier = Modifier.weight(1f).padding(start = 4.dp, top = 4.dp))
                                if (freshCheck != null && (showUnavailable || hidden > 0)) TextButton(onClick = { showUnavailable = !showUnavailable }) {
                                    Text(if (showUnavailable) "Hide countries without exits" else "Show all ($hidden hidden)")
                                }
                            }
                            LazyColumn(Modifier.fillMaxWidth().height(listHeight)) {
                                items(filtered, key = { it.first }) { (code, name) ->
                                    val enabled = !status.active && (code in selected || availability?.count(code, availabilityClock) != 0)
                                    Row(Modifier.fillMaxWidth().heightIn(min=52.dp).toggleable(value=code in selected,enabled=enabled,role=Role.Checkbox,onValueChange={ checked -> changeCountry(code,checked) }).padding(horizontal = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                                        Box(Modifier.size(36.dp).background(MaterialTheme.colorScheme.surfaceContainerHigh, MaterialTheme.shapes.small), contentAlignment = Alignment.Center) {
                                            Text(code, style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.primary)
                                        }
                                        Spacer(Modifier.width(12.dp))
                                        Column(Modifier.weight(1f)) {
                                            Text(name)
                                            availability?.let { val count = it.count(code, availabilityClock); Text(if (count == null) "Availability unknown" else "$count listed exits", color = mutedColor, style = MaterialTheme.typography.bodySmall) }
                                        }
                                        Checkbox(checked=code in selected,enabled=enabled,onCheckedChange=null)
                                    }
                                }
                                if (filtered.isEmpty()) item { Text("No matching countries.", color = mutedColor) }
                            }
                        }
                        Page.APPS -> {
                            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                listOf(RoutingPolicy.SYSTEM_WIDE to "All apps", RoutingPolicy.SELECTED_APPS to "Only chosen apps").forEach { (mode, label) ->
                                    FilterChip(selected = routingMode == mode, enabled = !status.active, label = { Text(label) },
                                        onClick = { routingMode = mode; prefs.edit().putString(VeylVpnService.ROUTING_MODE, mode).apply() },
                                        modifier = Modifier.weight(1f).heightIn(min = 44.dp).semantics { contentDescription = if (mode == RoutingPolicy.SYSTEM_WIDE) "System-wide with direct bypass" else "Selected apps only" })
                                }
                            }
                            val selectedOnly = routingMode == RoutingPolicy.SELECTED_APPS
                            val currentApps = if (selectedOnly) torApps else bypass
                            val selectionKey = if (selectedOnly) VeylVpnService.TOR_APPS else VeylVpnService.BYPASS
                            fun setApps(value: Set<String>) {
                                if (selectedOnly) torApps = value else bypass = value
                                prefs.edit().putStringSet(selectionKey, value).apply()
                            }
                            Text(if (selectedOnly) "Only checked apps use Tor. Applies on next connect." else "Checked apps skip Tor and use your normal connection. Applies on next connect.", color = mutedColor, style = MaterialTheme.typography.bodySmall)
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
                            OutlinedTextField(value = appSearch, onValueChange = { appSearch = it }, label = { Text("Search installed apps") }, singleLine = true, shape = MaterialTheme.shapes.large, modifier = Modifier.fillMaxWidth(),
                                supportingText = { Text("${currentApps.size} apps " + if (selectedOnly) "use Tor" else "skip Tor") })
                            val filtered = apps.filter { (name, label) -> name.contains(appSearch, ignoreCase = true) || label.contains(appSearch, ignoreCase = true) }
                            if (filtered.isEmpty()) Text("No matching apps.", color = mutedColor)
                            LazyColumn(Modifier.fillMaxWidth().height(listHeight)) {
                            items(filtered, key = { it.first }) { (name, label) ->
                                Row(Modifier.fillMaxWidth().heightIn(min=48.dp).toggleable(value=name in currentApps,enabled=!status.active,role=Role.Checkbox,onValueChange={ checked ->
                                    setApps(if (checked) currentApps + name else currentApps - name)
                                }), verticalAlignment = Alignment.CenterVertically) {
                                    Checkbox(checked=name in currentApps,enabled=!status.active,onCheckedChange=null)
                                    val icon = remember(name) { runCatching { packageManager.getApplicationIcon(name).toBitmap(48,48).asImageBitmap() }.getOrNull() }
                                    icon?.let { Image(it, contentDescription = null, modifier = Modifier.size(36.dp)); Spacer(Modifier.width(10.dp)) }
                                    Column(Modifier.weight(1f)) {
                                        Text(label)
                                        Text(name, color = mutedColor, style = MaterialTheme.typography.bodySmall)
                                    }
                                }
                            }
                            }
                        }
                        Page.BRIDGES -> {
                            Text("Connection method", fontWeight = FontWeight.SemiBold)
                            listOf(BridgePolicy.OBFS4, BridgePolicy.WEBTUNNEL, BridgePolicy.SNOWFLAKE, BridgePolicy.AUTO, BridgePolicy.DIRECT).map { it to BridgePolicy.label(it) }.forEach { (mode, label) ->
                                Row(Modifier.fillMaxWidth().heightIn(min=48.dp).selectable(selected=bridgeMode == mode,enabled=!status.active,role=Role.RadioButton,onClick={ bridgeMode = mode; bridgeDirty = true; bridgeMessage = "" }),verticalAlignment=Alignment.CenterVertically) {
                                    RadioButton(selected=bridgeMode == mode,enabled=!status.active,onClick=null)
                                    Text(label,modifier=Modifier.weight(1f))
                                }
                            }
                            Surface(Modifier.fillMaxWidth(), shape = MaterialTheme.shapes.large, color = MaterialTheme.colorScheme.primaryContainer) {
                                Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                    Text("Can\u2019t connect? Get fresh bridges", fontWeight = FontWeight.SemiBold, color = MaterialTheme.colorScheme.onPrimaryContainer)
                                    Text("Fetches bridges suited to your network from the Tor Project. This one request isn\u2019t sent through Tor.",
                                        style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onPrimaryContainer)
                                    Button(enabled = !status.active && !checking, onClick = {
                                        checking = true; bridgeMessage = "Asking the Tor Project for bridges\u2026"
                                        scope.launch {
                                            try {
                                                val result = withContext(Dispatchers.IO) { ControlChecks.fetchBridges(this@MainActivity, null) }
                                                if (result.lines.isEmpty()) {
                                                    bridgeMode = BridgePolicy.AUTO; bridgeDirty = true
                                                    bridgeMessage = if ("snowflake" in result.recommended) "Snowflake is recommended for your network. Automatic is selected; tap Save." else "No extra bridges were offered. Automatic is selected; tap Save."
                                                } else {
                                                    bridgeText = result.lines.joinToString("\n"); bridgeMode = BridgeAssist.mode(result); bridgeDirty = true
                                                    bridgeMessage = "Got ${result.lines.size} bridge(s). Tap Save, then connect."
                                                }
                                            } catch (_: Exception) { bridgeMessage = "Couldn\u2019t reach the bridge service. Try Snowflake, or get bridges from the links below." }
                                            finally { checking = false }
                                        }
                                    }, modifier = Modifier.fillMaxWidth()) { Text("Get bridges automatically") }
                                }
                            }
                            Text("Paste complete obfs4 or WebTunnel lines, one per line. Snowflake uses built-in public configuration. Automatic mode tries available bridge methods in order, never direct Tor. Saved private lines are encrypted with Android Keystore.", color = mutedColor)
                            OutlinedTextField(value = bridgeText, onValueChange = { bridgeText = it.take(32768); bridgeDirty = true; bridgeMessage = "" },
                                label = { Text("Private bridge lines") }, enabled = !status.active, minLines = 5, maxLines = 8, modifier = Modifier.fillMaxWidth())
                            FlowRow(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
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
                                TextButton(enabled = !status.active && !checking, onClick = {
                                    qrPicker.launch(androidx.activity.result.PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
                                }) { Text("Import QR image") }
                            }
                            Button(enabled = !status.active, onClick = {
                                bridgeMessage = try {
                                    val value = BridgeStore.save(this@MainActivity, bridgeMode, bridgeText)
                                    bridgeText = value.lines.joinToString("\n")
                                    bridgeDirty = false
                                    savedBridgeKey = value.mode + "\n" + value.lines.joinToString("\n")
                                    "Saved ${value.lines.size} bridge(s). Applies on next connection."
                                } catch (e: IllegalArgumentException) { e.message ?: "Invalid bridge settings." }
                                catch (_: Exception) { "Could not save encrypted bridge settings." }
                            }, modifier = Modifier.fillMaxWidth()) { Text("Save bridge settings") }
                            if (bridgeMessage.isNotBlank()) Text(bridgeMessage, color = accentColor)
                            Spacer(Modifier.height(16.dp))
                            var moreBridges by rememberSaveable { mutableStateOf(false) }
                            TextButton(onClick = { moreBridges = !moreBridges }) { Text(if (moreBridges) "Hide other ways" else "Other ways to get bridges") }
                            if (moreBridges) {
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
                                InfoCard("Transport status", SessionState.sessionTransports.value + ". Automatic starts permitted bridge transports, prioritizes the last observed method, skips failed local starts only after cleanup, and never falls back to direct Tor. Tor chooses among usable bridges. Reachability still requires device testing.")
                            }
                        }
                        Page.HEALTH -> {
                            InfoCard("Local health", status.detail)
                            InfoCard("Underlying network", SessionState.network.value)
                            InfoCard("Active transport", SessionState.sessionTransports.value)
                            InfoCard("Preflight", preflight)
                            Button(enabled = !status.active && !checking && !bridgeUnsaved, onClick = {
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
                            Spacer(Modifier.height(16.dp))
                            ActivityLog(SessionState.events.value) {
                                val clipboard = getSystemService(android.content.ClipboardManager::class.java)
                                clipboard.setPrimaryClip(android.content.ClipData.newPlainText("VeylRoute Nexus diagnostics", SessionState.events.value.joinToString("\n")))
                            }
                        }
                        Page.SETTINGS -> {
                            var haptics by remember { mutableStateOf(prefs.getBoolean(HAPTICS_PREF, true)) }
                            var rotationOpen by rememberSaveable { mutableStateOf(false) }
                            var holdOpen by rememberSaveable { mutableStateOf(false) }
                            var exitHold by remember(settingsRevision) { mutableIntStateOf(ExitHoldPolicy.validate(prefs.getInt(ExitHoldPolicy.PREF, ExitHoldPolicy.DEFAULT))) }
                            var blockAds by remember(settingsRevision) { mutableStateOf(prefs.getBoolean(NetworkPolicy.ADS_PREF, false)) }
                            ListGroup("Connection", listOf(
                                GroupLink("Connection methods", BridgePolicy.label(bridgeMode)) { navigate(Page.BRIDGES) },
                                GroupSwitch("Reconnect automatically", "After network changes or if the engine stops", autoReconnect, enabled = !status.active) {
                                    autoReconnect = it; prefs.edit().putBoolean(VeylVpnService.AUTO_RECONNECT, it).apply() },
                                GroupLink("New circuit automatically", if (rotation == 0) "Off" else "Every $rotation minutes") { rotationOpen = !rotationOpen },
                                GroupLink("Keep same exit IP for", ExitHoldPolicy.label(exitHold)) { holdOpen = !holdOpen },
                                GroupSwitch("Block ads and trackers", if (status.active) "Applies on next connection" else "Built-in list of about 80,000 domains", blockAds) {
                                    blockAds = it; prefs.edit().putBoolean(NetworkPolicy.ADS_PREF, it).apply() }
                            ))
                            if (rotationOpen) ListGroup(null, RotationPolicy.allowed.map { interval -> val row: @Composable () -> Unit = {
                                Row(Modifier.fillMaxWidth().heightIn(min=52.dp).selectable(selected=rotation == interval,enabled=!status.active,role=Role.RadioButton,onClick={ rotation = interval; prefs.edit().putInt(RotationPolicy.PREF, interval).apply() }).padding(horizontal = 16.dp),verticalAlignment=Alignment.CenterVertically) {
                                    Text(if (interval == 0) "Off" else "Every $interval minutes",modifier=Modifier.weight(1f))
                                    RadioButton(selected=rotation == interval,enabled=!status.active,onClick=null)
                                }
                            }; row })
                            if (holdOpen) {
                                ListGroup(null, ExitHoldPolicy.allowed.map { m -> val row: @Composable () -> Unit = {
                                    Row(Modifier.fillMaxWidth().heightIn(min=52.dp).selectable(selected=exitHold == m,enabled=!status.active,role=Role.RadioButton,onClick={ exitHold = m; prefs.edit().putInt(ExitHoldPolicy.PREF, m).apply() }).padding(horizontal=16.dp),verticalAlignment=Alignment.CenterVertically) {
                                        Text(ExitHoldPolicy.label(m),modifier=Modifier.weight(1f))
                                        RadioButton(selected=exitHold == m,enabled=!status.active,onClick=null)
                                    }
                                }; row })
                                Text("Tor moves new connections to a fresh exit after this time. Longer keeps logins steadier but makes your activity easier to link. Applies on next connection.", color = mutedColor, style = MaterialTheme.typography.bodySmall)
                            }
                            ListGroup("App", listOf(
                                GroupLink("Appearance", appearance.title + if (VeylThemePolicy.useWallpaper(android.os.Build.VERSION.SDK_INT, wallpaperColors)) " \u00b7 Wallpaper colors" else " \u00b7 VeylRoute colors") { navigate(Page.APPEARANCE) },
                                GroupLink("Connection notification", "Status, Disconnect button and quick tile") {
                                    runCatching { startActivity(Intent(android.provider.Settings.ACTION_APP_NOTIFICATION_SETTINGS).putExtra(android.provider.Settings.EXTRA_APP_PACKAGE, packageName)) } },
                                GroupSwitch("Haptic feedback", "On connect and disconnect", haptics) { haptics = it; prefs.edit().putBoolean(HAPTICS_PREF, it).apply() },
                                GroupLink("Battery settings", "Keep Android from stopping the connection") {
                                    runCatching { startActivity(Intent(android.provider.Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS)) } }
                            ))
                            ListGroup("More", listOf(
                                GroupLink("Connection profiles", "Save, restore and export settings") { navigate(Page.PROFILES) },
                                GroupLink("Diagnostics", "Connection checks and activity log") { navigate(Page.HEALTH) },
                                GroupLink("Updates", "Version ${BuildConfig.VERSION_NAME}") { navigate(Page.UPDATES) },
                                GroupLink("Setup guide", "First connection and bridge help") { navigate(Page.HELP) },
                                GroupLink("About", "Licences, source code and support") { navigate(Page.ABOUT) }
                            ))
                        }
                        Page.APPEARANCE -> AppearanceScreen(appearance, wallpaperColors,
                            onAppearance = { mode -> appearance = mode; prefs.edit().putString(ConnectionSettings.APPEARANCE, mode.name).apply() },
                            onWallpaper = { enabled -> wallpaperColors = enabled; prefs.edit().putBoolean(VeylThemePolicy.WALLPAPER_PREF, enabled).apply() })
                        Page.PROFILES -> ProfilesScreen(status.active, dirty || checking) { settingsRevision++ }
                        Page.NETWORK -> {
                            Text("DNS policy", fontWeight = FontWeight.SemiBold)
                            DnsMode.entries.forEach { mode ->
                                Row(Modifier.fillMaxWidth().heightIn(min=48.dp).selectable(selected=dnsMode == mode,enabled=!status.active,role=Role.RadioButton,onClick={ dnsMode = mode; networkDirty = true }),verticalAlignment=Alignment.CenterVertically) {
                                    RadioButton(selected=dnsMode == mode,enabled=!status.active,onClick=null)
                                    Text(mode.title,modifier=Modifier.weight(1f))
                                }
                            }
                            if (dnsMode == DnsMode.CUSTOM) OutlinedTextField(value = customDoh, onValueChange = { customDoh = it.take(512); networkDirty = true }, enabled = !status.active, label = { Text("HTTPS DNS endpoint") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                            Text("DoH modes send only virtual DNS requests through Tor. Other UDP is blocked; apps using their own DNS may not use this provider. Custom DoH requires an HTTPS hostname, port 443 and a valid path. Actual device DNS containment is not verified.", color = mutedColor)
                            var networkAdvanced by rememberSaveable { mutableStateOf(hostText.isNotBlank()) }
                            TextButton(onClick = { networkAdvanced = !networkAdvanced }) { Text(if (networkAdvanced) "Hide advanced" else "Advanced: website exceptions") }
                            if (networkAdvanced) {
                                Text("Direct HTTPS host exceptions", fontWeight = FontWeight.SemiBold)
                                OutlinedTextField(value = hostText, onValueChange = { hostText = it; networkDirty = true }, enabled = !status.active, label = { Text("Exact domain names, one per line") }, minLines = 3, maxLines = 8, modifier = Modifier.fillMaxWidth())
                                Text("Optional, mapped DNS only. A listed hostname must match a readable initial TLS ClientHello before any direct DNS or public IPv4 TCP/443. Ambiguous, encrypted or fragmented hello is denied. Other ports, IP-only and unmatched requests stay on Tor. This is not URL/path isolation. Leave empty for privacy.", color = mutedColor)
                            }
                            Button(enabled = !status.active, onClick = {
                                networkMessage = try {
                                    val policy = NetworkPolicy(dnsMode, NetworkPolicy.hosts(hostText), if (dnsMode == DnsMode.CUSTOM) customDoh.trim() else null)
                                    check(prefs.edit().putString(NetworkPolicy.DNS_PREF, policy.dns.name).putString(NetworkPolicy.CUSTOM_DOH_PREF, policy.customDoh.orEmpty()).putString(NetworkPolicy.HOST_PREF, policy.bypass.sorted().joinToString("\n")).commit())
                                    hostText = policy.bypass.sorted().joinToString("\n")
                                    customDoh = policy.customDoh.orEmpty()
                                    networkDirty = false
                                    savedNetworkKey = networkKey(policy.dns, customDoh, hostText)
                                    "Saved for next connection."
                                } catch (e: Exception) { "Invalid settings: ${e.message ?: "review DNS and host entries"}" }
                            }, modifier = Modifier.fillMaxWidth()) { Text("Save network policy") }
                            if (networkMessage.isNotBlank()) Text(networkMessage, color = accentColor)
                            OutlinedButton(onClick = { runCatching { startActivity(Intent(android.provider.Settings.ACTION_VPN_SETTINGS)) } }, modifier = Modifier.fillMaxWidth()) { Text("Android Always-on / lockdown settings") }
                            Text("Android controls Always-on and lockdown. Use system-wide without direct exceptions for lockdown. Crash and process-death behavior still requires qualification.", color = mutedColor)
                            OutlinedButton(onClick = { navigate(Page.HELP) }, modifier = Modifier.fillMaxWidth()) { Text("Setup and troubleshooting") }
                            if (networkAdvanced) {
                                InfoCard("Traffic capture", "Both IP families are routed to the test TUN. Explicitly excluded or non-selected apps and the engine UID use normal connectivity. Always-on/lockdown and crash recovery are not yet qualified.")
                                InfoCard("Distribution", "Channel: ${BuildConfig.FLAVOR}. " + if (BuildConfig.PUBLIC_DISTRIBUTION) "Public release; device privacy and recovery not independently verified." else if (BuildConfig.QUALIFICATION_CANDIDATE) "Non-debuggable qualification candidate; not qualified for privacy." else if (BuildConfig.QUALIFIED_RELEASE) "Qualified release." else "Development build.")
                            }
                        }
                        Page.UPDATES -> {
                            if (BuildConfig.FLAVOR == "github") {
                                Card(Modifier.fillMaxWidth()) {
                                    Column(Modifier.padding(16.dp),verticalArrangement=Arrangement.spacedBy(10.dp)) {
                                        Text("App updates",style=MaterialTheme.typography.titleLarge)
                                        Text("Installed version ${BuildConfig.VERSION_NAME}",color=mutedColor)
                                        Text(if(checkingUpdate && stagedUpdate==null) updateMessage else update.summary,style=MaterialTheme.typography.titleMedium)
                                        val asset=update.asset
                                        if(asset!=null) {
                                            Text("Available version ${asset.tag.removePrefix("android-v")} · " +
                                                (UpdatePolicy.expectedAbis(asset.tag,asset.name).singleOrNull() ?: "Universal") +
                                                String.format(Locale.ROOT," · %.1f MB",asset.bytes/1_000_000.0),color=mutedColor)
                                        }
                                        if(updateProgress>=-1) {
                                            Box(Modifier.fillMaxWidth().padding(8.dp),contentAlignment=Alignment.Center) {
                                                if(updateProgress<0) CircularProgressIndicator(Modifier.size(88.dp))
                                                else {
                                                    CircularProgressIndicator(progress={updateProgress.coerceIn(0,100)/100f},modifier=Modifier.size(88.dp))
                                                    Text(if(updateProgress==100) "Verified" else "$updateProgress%",fontWeight=FontWeight.Bold)
                                                }
                                            }
                                        }
                                        if(updateMessage.isNotBlank()) Text(updateMessage,color=mutedColor)
                                        if(status.active) Text("Disconnect before checking, downloading or installing. No direct update traffic is initiated during a VeylRoute session.",color=accentColor)
                                        if(asset!=null) Button(enabled=!status.active && !checking,onClick={downloadAndInstall(asset)},modifier=Modifier.fillMaxWidth()) {
                                            Text(if(stagedUpdate!=null) "Install" else "Download and install")
                                        }
                                        FlowRow(horizontalArrangement=Arrangement.spacedBy(8.dp)) {
                                            OutlinedButton(enabled=!status.active && !checking,onClick={checkUpdate()}) { Text("Check for updates") }
                                            update.url?.let { link -> TextButton(enabled=!status.active && !checking,onClick={runCatching { startActivity(Intent(Intent.ACTION_VIEW,Uri.parse(link))) }}) { Text("View release") } }
                                        }
                                    }
                                }
                                if(update.notes.isNotBlank()) InfoCard(if(update.asset!=null) "What's new" else "Current release notes",update.notes)
                                Row(Modifier.fillMaxWidth().heightIn(min=48.dp).toggleable(value=updateNotifications,enabled=!status.active && !checking,role=Role.Switch,onValueChange={
                                    updateNotifications=it; prefs.edit().putBoolean("updates.notify",it).apply()
                                }),verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.spacedBy(12.dp)) {
                                    Column(Modifier.weight(1f)) {
                                        Text("Tell me about new versions")
                                        Text("Optional check on app open or return to disconnected state, at most every six hours. Uses GitHub directly only when disconnected.",color=mutedColor,style=MaterialTheme.typography.bodySmall)
                                    }
                                    Switch(checked=updateNotifications,onCheckedChange=null,enabled=!status.active && !checking)
                                }
                                Text("Updates are verified against the official Android release, SHA-256 manifest, exact APK size, CPU architecture, application identity and installed signing certificate. Android always asks for installation confirmation.",color=mutedColor)
                            } else InfoCard("Google Play","Updates for this variant must be provided by Google Play. No sideload updater.")
                            InfoCard("Installed components", "Tor Android 0.4.9.17.1\nHevSocks5Tunnel 2.20.0\nIPtProxy 5.9.0\nApp ${BuildConfig.VERSION_NAME}\nComponents are packaged with the application.")
                        }
                        Page.HELP -> {
                            InfoCard("1 · Connect", "Start on Home and tap Connect. Automatic is recommended; you do not need to choose a country or enter bridge details for the built-in method. Allow the Android VPN request. Availability depends on your network.")
                            InfoCard("2 · Routing", "Choose system-wide or selected apps. Direct/bypass traffic is not protected.")
                            InfoCard("3 · Exit selection", "Automatic, fixed country, pool or one randomly selected country. No country selection guarantees access.")
                            InfoCard("4 · If connection fails", "Open Settings, then Connection methods. You can request private bridges or choose a different method. Diagnostics explains the connection stage and lets you copy a log. Never share private bridge lines.")
                            InfoCard("5 · Stop and recover", "Stop or Cancel explicitly if blocked. Ordinary connectivity may resume; no privacy promise after stopping. Copy diagnostics without sharing private bridge lines.")
                            Spacer(Modifier.height(8.dp))
                            PrivacyTips()
                            Spacer(Modifier.height(8.dp))
                            Button(onClick = { navigate(Page.HOME, true) }, modifier = Modifier.fillMaxWidth()) { Text("Go to Home") }
                            OutlinedButton(onClick = { navigate(Page.BRIDGES) }, modifier = Modifier.fillMaxWidth()) { Text("Connection methods") }
                        }
                        Page.ABOUT -> {
                            val unlock = remember { NexusUnlock() }
                            var nexus by remember { mutableStateOf(false) }
                            OutlinedCard(onClick = { if (unlock.tap(android.os.SystemClock.elapsedRealtime())) nexus = true },
                                modifier = Modifier.fillMaxWidth(), shape = MaterialTheme.shapes.large) {
                                Column(Modifier.padding(18.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                    Text("VeylRoute Nexus for Android", color = MaterialTheme.colorScheme.primary, fontWeight = FontWeight.SemiBold)
                                    Text("Version ${BuildConfig.VERSION_NAME}")
                                    Text("Adam Knight (@admknight)")
                                }
                            }
                            if (!BuildConfig.QUALIFIED_RELEASE) {
                                Text(if (BuildConfig.PUBLIC_DISTRIBUTION) "Public release · device privacy not verified" else "Test build", color = mutedColor, style = MaterialTheme.typography.bodySmall)
                            }
                            if (nexus) NexusDialog { nexus = false }
                            Spacer(Modifier.height(12.dp))
                            InfoCard("Licensing", "VeylRoute Nexus: MIT. Tor Android: BSD-3-Clause. HevSocks5Tunnel and IPtProxy: MIT. Public Snowflake configuration: Orbot BSD-3-Clause. Complete native and data notices remain release gates.")
                            OutlinedButton(onClick = { navigate(Page.UPDATES) }, modifier = Modifier.fillMaxWidth()) { Text("Versions & updates") }
                            OutlinedButton(onClick = { runCatching { startActivity(Intent(Intent.ACTION_VIEW, Uri.parse("https://github.com/admknight/VeylRoute/issues"))) } }, modifier = Modifier.fillMaxWidth()) { Text("Project support") }
                        }
                    }
                }

            }
            }
            if (updatePrompt && !status.active && update.asset != null) AlertDialog(
                onDismissRequest={updatePrompt=false},
                title={Text("VeylRoute Nexus update available")},
                text={DialogBody("${update.asset?.tag?.removePrefix("android-v")} is ready. Review release notes and install when you choose.")},
                confirmButton={TextButton(onClick={updatePrompt=false; navigate(Page.UPDATES)}) { Text("View update") }},
                dismissButton={FlowRow(horizontalArrangement=Arrangement.spacedBy(4.dp)) {
                    TextButton(onClick={updatePrompt=false; prefs.edit().putLong("updates.remind",System.currentTimeMillis()+6*60*60*1000L).apply()}) { Text("Later") }
                    TextButton(onClick={updatePrompt=false; prefs.edit().putString("updates.skipped",update.asset?.tag.orEmpty()).apply()}) { Text("Skip this version") }
                }})
            if (consentNotice) AlertDialog(onDismissRequest = { consentNotice = false }, title = { Text(if (BuildConfig.QUALIFIED_RELEASE || BuildConfig.PUBLIC_DISTRIBUTION) "Connect to VeylRoute Nexus?" else "Start test connection?") },
                text = { DialogBody(if (BuildConfig.QUALIFIED_RELEASE) "Android may ask permission to create a VPN connection. Selected routing rules apply; excluded apps and the VeylRoute Nexus engine use normal networking. If the connection fails, routed apps may be unable to access the internet." else if (BuildConfig.PUBLIC_DISTRIBUTION) "Android may request VPN permission. Device privacy, leak containment and recovery have not been independently verified. Do not rely on this app for sensitive activity. Routed apps may lose connectivity; excluded apps and engine traffic use the normal network." else "Android may ask you to allow the VPN connection. This is an unqualified test build; do not rely on it for privacy. Routed apps may lose connectivity. Excluded apps and VeylRoute Nexus engine traffic use the normal network. Continue only for controlled testing.") },
                confirmButton = { TextButton(enabled = cannotConnect == null && !status.active, onClick = { consentNotice = false; connect() }) { Text(if (BuildConfig.QUALIFIED_RELEASE || BuildConfig.PUBLIC_DISTRIBUTION) "Connect" else "Start test") } },
                dismissButton = { TextButton(onClick = { consentNotice = false }) { Text("Cancel") } })
            if (stopNotice) AlertDialog(onDismissRequest = { stopNotice = false }, title = { Text("Stop VPN?") },
                text = { DialogBody("Stopping the VPN can restore direct Internet connectivity.") },
                confirmButton = { TextButton(onClick = { stopNotice = false; command(VeylVpnService.STOP) }) { Text("Stop") } },
                dismissButton = { TextButton(onClick = { stopNotice = false }) { Text("Cancel") } })
        }
    }
}

@Composable
private fun InfoCard(title: String, value: String) {
    Surface(shape = MaterialTheme.shapes.medium, color = MaterialTheme.colorScheme.surfaceContainerLow, contentColor = MaterialTheme.colorScheme.onSurface, modifier = Modifier.fillMaxWidth()) {
        Column(Modifier.padding(18.dp)) {
            Text(title, color = MaterialTheme.colorScheme.primary, fontWeight = FontWeight.SemiBold)
            Spacer(Modifier.height(8.dp))
            Text(value, color = MaterialTheme.colorScheme.onSurface)
        }
    }
}
