package com.admknight.veylroute

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Intent
import android.content.pm.ServiceInfo
import android.net.VpnService
import android.os.Build
import android.os.ParcelFileDescriptor
import android.os.Handler
import android.os.Looper
import android.util.AtomicFile
import android.util.Log
import java.io.File
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicLong

/**
 * Development-only routing integration. Do not infer privacy assurance from the
 * TUN interface or native thread state. No direct fallback for captured traffic.
 */
class VeylVpnService : VpnService() {
    companion object {
        const val START = "com.admknight.veylroute.START"
        const val STOP = "com.admknight.veylroute.STOP"
        const val NEW_CIRCUIT = "com.admknight.veylroute.NEW_CIRCUIT"
        const val HEALTH = "com.admknight.veylroute.HEALTH"
        const val RANDOM_EXIT = "random_single_exit"
        const val PREFS = "routing_settings"
        const val EXITS = "exit_countries"
        const val BYPASS = "bypass_apps"
        const val ROUTING_MODE = "routing_mode"
        const val TOR_APPS = "tor_apps"
        const val AUTO_RECONNECT = "auto_reconnect"
        const val SESSION_REQUESTED = "session_requested"
        private const val CHANNEL = "veylroute_vpn_dev"
        private const val NOTIFICATION = 1001
    }

    private val main = Handler(Looper.getMainLooper())
    private val worker = Executors.newSingleThreadScheduledExecutor()
    private val probes = Executors.newSingleThreadExecutor()
    private val probeBusy = AtomicBoolean(false)
    @Volatile private var lastPort: Int? = null
    @Volatile private var everForwarded = false
    @Volatile private var forwardingGeneration = 0L
    private var autoProbePending = false
    private val started = AtomicBoolean(false)
    private val stopping = AtomicBoolean(false)
    private val nativeLock = Any()
    @Volatile private var tun: ParcelFileDescriptor? = null
    @Volatile private var engine: NativeEngineClient? = null
    private val recovery = NativeRecoveryPolicy()
    private var recoveryCleaned = false
    private var sessionBridge: BridgeSettings? = null
    private var sessionCountries = emptySet<String>()
    private var geoip: String? = null
    private var geoip6: String? = null
    private var previousTransport: String? = null
    private var controlDeadline = 0L
    @Volatile private var tunnelMayRun = false
    @Volatile private var torExitConfirmed = false
    private val notificationRevision = AtomicLong(0)
    private val notificationSessionUri = android.net.Uri.parse("veylroute://notification/" + java.util.UUID.randomUUID().toString())
    @Volatile private var confirmedExitIp: String? = null
    @Volatile private var forwarding = false
    @Volatile private var startupFailure: String? = null
    @Volatile private var policyProxy: PolicyProxy? = null
    private var networkPolicy = NetworkPolicy(DnsMode.MAPPED, emptySet())
    private var autoReconnect = true
    private var rotationMinutes = 0
    private var exitHoldMinutes = ExitHoldPolicy.DEFAULT
    /** When to re-check the exit IP so Home matches what sites see after Tor swaps circuits. */
    private var nextRecheck: Long? = null
    private var nextRotation: Long? = null
    private var watcher: UnderlyingNetworkWatcher? = null
    private var underlying: Set<android.net.Network>? = null
    private var selectedBridgeMode = BridgePolicy.AUTO
    private var activeBridgeLines = emptyList<String>()
    private var observedTransport: String? = null
    private var afterCircuitPending = false
    private var automaticAttempts: AutomaticBridgeAttempts? = null
    private var startedAt = 0L
    private var lastCircuit = 0L
    private val trafficCounter = SessionTrafficCounter()
    private var lastTrafficSample = 0L

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        val actionUri = intent?.data
        if (actionUri?.scheme == "veylroute" && actionUri.host == "notification" && actionUri != notificationSessionUri) {
            if (!started.get()) stopSelf()
            return if (started.get() && !stopping.get() && (autoReconnect || isAlwaysOn)) START_STICKY else START_NOT_STICKY
        }
        when (intent?.action) {
            STOP -> if (started.get()) stopSession() else stopSelf()
            NEW_CIRCUIT -> if (started.get() && !stopping.get() && startupFailure == null)
                runCatching { worker.execute { requestCircuit() } } else if (!started.get()) stopSelf()
            HEALTH -> if (started.get() && !stopping.get()) runCatching { worker.execute { probeExit(false) } } else if (!started.get()) stopSelf()
            START -> if (!stopping.get() && started.compareAndSet(false, true)) startSession()
            else -> {
                val prefs = getSharedPreferences(PREFS, MODE_PRIVATE)
                val permittedRestart = isAlwaysOn || (intent == null && prefs.getBoolean(AUTO_RECONNECT, true) && prefs.getBoolean(SESSION_REQUESTED, false))
                if (permittedRestart && started.compareAndSet(false, true)) startSession()
                else if (!started.get()) stopSelf()
            }
        }
        return if (started.get() && !stopping.get() && (autoReconnect || isAlwaysOn)) START_STICKY else START_NOT_STICKY
    }

    private fun startSession() {
        if ((!BuildConfig.DEBUG && !BuildConfig.QUALIFICATION_CANDIDATE && !BuildConfig.QUALIFIED_RELEASE) || prepare(this) != null) {
            getSharedPreferences(PREFS, MODE_PRIVATE).edit().putBoolean(SESSION_REQUESTED, false).commit()
            publish(Phase.ERROR, "Development VPN is unavailable or permission was not granted.")
            stopSelf()
            return
        }
        try {
            val nm = getSystemService(NotificationManager::class.java)
            nm.createNotificationChannel(NotificationChannel(CHANNEL, "VeylRoute Nexus connection", NotificationManager.IMPORTANCE_LOW).apply { setShowBadge(false) })
            val n = notification(Phase.STARTING, "Preparing your connection", 0)
            if (Build.VERSION.SDK_INT >= 34) {
                startForeground(NOTIFICATION, n, ServiceInfo.FOREGROUND_SERVICE_TYPE_SYSTEM_EXEMPTED)
            } else startForeground(NOTIFICATION, n)
            val prefs = getSharedPreferences(PREFS, MODE_PRIVATE)
            autoReconnect = prefs.getBoolean(AUTO_RECONNECT, true)
            rotationMinutes = RotationPolicy.validate(prefs.getInt(RotationPolicy.PREF, 0))
            exitHoldMinutes = ExitHoldPolicy.validate(prefs.getInt(ExitHoldPolicy.PREF, ExitHoldPolicy.DEFAULT))
            networkPolicy = ConnectionSettings.network(prefs)
            val countries = RoutingPolicy.chooseExits(RoutingPolicy.countries(prefs.getString(EXITS, "") ?: ""), prefs.getBoolean(RANDOM_EXIT, false))
            SessionState.resetDiagnostics(countries)
            val mode = prefs.getString(ROUTING_MODE, RoutingPolicy.SYSTEM_WIDE) ?: RoutingPolicy.SYSTEM_WIDE
            val routingKey = if (mode == RoutingPolicy.SELECTED_APPS) TOR_APPS else BYPASS
            val packages = RoutingPolicy.routedPackages(mode, prefs.getStringSet(routingKey, emptySet())?.toSet() ?: emptySet(), packageName)
            // Never silently rewrite the user routing policy for lockdown.
            check(!isLockdownEnabled || (mode == RoutingPolicy.SYSTEM_WIDE && packages.isEmpty() && networkPolicy.bypass.isEmpty())) { "Lockdown requires system-wide routing without direct exceptions" }
            // Establish capture before Tor bootstrap; do not call allowBypass().
            val builder = Builder().setSession("VeylRoute Nexus VPN").setMtu(RoutingPolicy.MTU)
                .addAddress(RoutingPolicy.TUN_IPV4, 24).addRoute("0.0.0.0", 0)
                .addAddress(RoutingPolicy.TUN_IPV6, 64).addRoute("::", 0)
                .addDnsServer(RoutingPolicy.DNS_IPV4)
            // Only the application hosting Tor, and explicit user bypass choices, are excluded.
            if (mode == RoutingPolicy.SELECTED_APPS) {
                // Do not mix allowed and disallowed application APIs. An empty or stale list must never become system-wide.
                packages.sorted().forEach { builder.addAllowedApplication(it) }
            } else {
                builder.addDisallowedApplication(packageName)
                packages.sorted().forEach { builder.addDisallowedApplication(it) }
            }
            tun = builder.establish() ?: error("VPN permission revoked")
            SessionState.platformVpn(isAlwaysOn, isLockdownEnabled)
            prefs.edit().putBoolean(SESSION_REQUESTED, true).commit()
            startedAt = android.os.SystemClock.elapsedRealtime()
            SessionState.captureStarted()
            watcher = UnderlyingNetworkWatcher(this) { networks ->
                runCatching { worker.execute {
                    if (!stopping.get()) {
                        val previous = underlying
                        underlying = networks
                        SessionState.network(if (networks.isEmpty()) "No underlying Internet-capable network" else "${networks.size} Internet-capable underlying network(s); reachability unverified")
                        if (previous != null && networks != previous) {
                            try {
                                stopForwarding()
                                // A lost network leaves Tor holding bridge/guard connections that can no longer
                                // carry traffic, so pages stall until they time out. Re-open Tor's network
                                // so it reconnects over the new path. Nothing is ever sent outside Tor.
                                if (networks.isNotEmpty() && !networks.containsAll(previous)) refreshTorNetwork()
                                if (recovery.state == NativeRecoveryPolicy.State.ACTIVE && startupFailure == null)
                                    publish(Phase.BLOCKED, "Underlying network changed; waiting for Tor readiness. Captured traffic blocked.")
                            } catch (_: EngineFault) { recoverNative("Tunnel stop failed during network change") }
                        }
                    }
                } }
            }
            try { watcher?.start() } catch (_: Exception) { watcher?.close(); watcher = null; SessionState.network("Underlying network monitoring unavailable") }
            publish(Phase.STARTING, "TUN established. Waiting for Tor; captured traffic is blocked.")
            worker.execute {
                var stage = "bridge configuration"
                try {
                    sessionBridge = BridgeStore.load(this)
                    sessionCountries = countries
                    previousTransport = prefs.getString(ConnectionSettings.LAST_TRANSPORT, null)
                    stage = "IPv4 country database"
                    geoip = if (countries.isEmpty()) null else copyGeoip("geoip")
                    stage = "IPv6 country database"
                    geoip6 = if (countries.isEmpty()) null else copyGeoip("geoip6")
                    if (!stopping.get()) launchEngine()
                } catch (_: EngineFault) {
                    recoverNative("Native engine startup failed")
                } catch (e: Exception) {
                    failStartup(stage, e.javaClass.simpleName)
                } catch (e: LinkageError) {
                    failStartup(stage, e.javaClass.simpleName)
                }
            }
            worker.scheduleWithFixedDelay({ checkEngine() }, 1, 2, TimeUnit.SECONDS)
        } catch (_: Exception) {
            if (tun == null) {
                getSharedPreferences(PREFS, MODE_PRIVATE).edit().putBoolean(SESSION_REQUESTED, false).commit()
                publish(Phase.ERROR, "VPN could not be established. No protection is active.")
                stopSelf()
            } else failStartup("VPN initialization", "Could not start routing")
        }
    }

    /** Always reuse the immutable settings chosen at connection start. Never change the TUN or bypass policy. */
    private fun launchEngine() {
        if (stopping.get()) return
        val bridge = requireNotNull(sessionBridge)
        val client = NativeEngineClient(this) { failed ->
            runCatching { worker.execute {
                if (engine === failed && !stopping.get() && startupFailure == null) recoverNative("Native engine disconnected")
            } }
        }
        synchronized(nativeLock) {
            if (stopping.get()) return
            check(engine == null)
            engine = client
        }
        client.connect()
        val ports = client.transports(bridge, observedTransport ?: previousTransport)
        selectedBridgeMode = bridge.mode
        activeBridgeLines = BridgePolicy.activeLines(bridge.mode, bridge.lines).filter { it.substringBefore(' ') in ports.keys }
        automaticAttempts = if (bridge.mode == BridgePolicy.AUTO) AutomaticBridgeAttempts(ports.keys, observedTransport ?: previousTransport) else null
        val attempts = automaticAttempts
        SessionState.transports(if (attempts != null) "Automatic: " + attempts.current + " (" + attempts.position + "/" + attempts.total + ")"
            else if (bridge.mode == BridgePolicy.DIRECT) "Direct Tor" else "Selected bridge: " + ports.keys.joinToString())
        val fullConfig = RoutingPolicy.torConfig(sessionCountries, geoip, geoip6, bridge.mode, bridge.lines, ports, exitHoldMinutes)
        if (stopping.get()) { client.retire(); return }
        client.startTor(automaticAttempts?.initialConfig(fullConfig) ?: fullConfig)
        startedAt = android.os.SystemClock.elapsedRealtime()
        controlDeadline = startedAt + 30_000L
        publish(Phase.STARTING, if (recovery.restarts > 0) "Reconnecting to Tor. Waiting for a new circuit." else "Connecting to Tor. Captured traffic remains blocked.")
    }

    private fun cleanupRetiredFiles() {
        // Same private TorService directory used by the pinned upstream library, without
        // referencing its JNI-loaded class in the VPN process. Only after confirmed death.
        runCatching { AtomicFile(File(getDir("TorService", MODE_PRIVATE), "torrc")).delete() }
        runCatching { AtomicFile(File(filesDir, "tunnel-dev.yml")).delete() }
    }

    private fun recoverNative(reason: String) {
        if (stopping.get() || startupFailure != null || tun == null) return
        if (!recovery.fail(android.os.SystemClock.elapsedRealtime(), autoReconnect || isAlwaysOn)) return
        clearLocalForwarding()
        recoveryCleaned = false
        engine?.retire()
        publish(Phase.BLOCKED, "$reason. Retiring old engine before reconnecting; wait for confirmation.")
    }

    private fun checkRecovery() {
        val old = engine
        val retired = old == null || old.retirementConfirmed
        if (retired && !recoveryCleaned) {
            tunnelMayRun = false
            cleanupRetiredFiles()
            recoveryCleaned = true
        }
        when (recovery.poll(android.os.SystemClock.elapsedRealtime(), retired, retired, underlying?.isEmpty() != true)) {
            NativeRecoveryPolicy.Decision.WAIT -> {
                if (retired && recovery.state == NativeRecoveryPolicy.State.BACKOFF)
                    publish(Phase.BLOCKED, if (underlying?.isEmpty() == true) "Engine stopped. Waiting for internet; captured traffic blocked." else "Engine stopped. Preparing safe reconnection; captured traffic blocked.")
            }
            NativeRecoveryPolicy.Decision.RESTART -> {
                if (stopping.get()) return
                engine = null
                try { launchEngine() }
                catch (_: EngineFault) { recoverNative("Replacement engine failed") }
                catch (e: Exception) { failStartup("Native engine configuration", e.javaClass.simpleName) }
                catch (_: LinkageError) { recoverNative("Replacement engine unavailable") }
            }
            NativeRecoveryPolicy.Decision.DISABLED -> failStartup("Native engine", "Automatic recovery disabled")
            NativeRecoveryPolicy.Decision.EXHAUSTED -> failStartup("Native engine", "Recovery attempts exhausted")
            NativeRecoveryPolicy.Decision.RETIREMENT_UNCONFIRMED -> terminalFailure("Could not confirm the old native engine stopped. No replacement started. Disconnect or use Android VPN settings.")
        }
    }

    private fun writeAtomic(target: File, write: (java.io.FileOutputStream) -> Unit) {
        val atomic = AtomicFile(target)
        val stream = atomic.startWrite()
        try {
            write(stream)
            atomic.finishWrite(stream)
        } catch (e: Throwable) {
            atomic.failWrite(stream)
            throw e
        }
    }

    private fun copyGeoip(name: String): String {
        val target = File(filesDir, name)
        writeAtomic(target) { out ->
            val size = assets.open("tor-geoip/$name").use { input -> input.copyTo(out) }
            val expected = if (name == "geoip") 9895356L else 16342488L
            check(size == expected) { "Country database size mismatch" }
        }
        check(target.isFile && target.length() > 0)
        return target.absolutePath
    }

    private fun terminalFailure(detail: String) {
        if (stopping.get()) return
        synchronized(this) {
            if (startupFailure != null) return
            startupFailure = detail
        }
        clearLocalForwarding()
        engine?.retire()
        Log.e("VeylRoute", detail)
        publish(Phase.BLOCKED, detail)
    }

    private fun failStartup(stage: String, reason: String) {
        val confirmed = engine?.retirementConfirmed != false
        terminalFailure(if (confirmed) RoutingPolicy.startupFailureLabel(stage, reason)
            else "Connection failed at $stage ($reason). Stopping native engine. Disconnect or review diagnostics.")
    }

    private fun checkEngine() {
        if (stopping.get() || tun == null) return
        if (startupFailure != null) {
            if (!recoveryCleaned && engine?.retirementConfirmed != false) {
                tunnelMayRun = false; cleanupRetiredFiles(); recoveryCleaned = true
            }
            return
        }
        if (recovery.state != NativeRecoveryPolicy.State.ACTIVE) { checkRecovery(); return }
        try {
            val control = engine ?: return
            if (control.faulted) throw EngineFault("Native process failed")
            if (underlying?.isEmpty() == true) {
                automaticAttempts?.poll(android.os.SystemClock.elapsedRealtime(), false, false)
                stopForwarding()
                publish(Phase.BLOCKED, "No underlying network; captured traffic blocked until Tor recovers.")
                return
            }
            if (isLockdownEnabled && networkPolicy.bypass.isNotEmpty()) {
                stopForwarding()
                failStartup("Lockdown policy", "Direct host exceptions are incompatible")
                return
            }
            val bootstrap = control.getInfo("status/bootstrap-phase")
            val circuit = control.getInfo("status/circuit-established")
            val port = RoutingPolicy.loopbackPort(control.getInfo("net/listeners/socks"))
            if (bootstrap == null || circuit == null) {
                if (android.os.SystemClock.elapsedRealtime() >= controlDeadline) throw EngineFault("Tor control did not become available")
            } else controlDeadline = android.os.SystemClock.elapsedRealtime() + 30_000L
            val progress = Regex("PROGRESS=([0-9]{1,3})").find(bootstrap ?: "")?.groupValues?.get(1)?.toIntOrNull()?.coerceIn(0, 100) ?: 0
            SessionState.bootstrap(BootstrapTimeline.step(bootstrap))
            if (startupFailure != null || stopping.get() || control.faulted) { stopForwarding(); return }
            val ready = RoutingPolicy.torReady(bootstrap, circuit, port)
            val attempts = automaticAttempts
            if (attempts != null) {
                val now = android.os.SystemClock.elapsedRealtime()
                if (attempts.draining) {
                    stopForwarding()
                    if (attempts.poll(now, true, false) == AutomaticBridgeAttempts.Decision.DRAIN_TIMEOUT) {
                        attempts.fail(); failStartup("Automatic bridges", "Previous circuits did not close"); return
                    }
                    if (circuit == "0" && control.getInfo("circuit-status")?.lineSequence()?.none { it.contains(" BUILT ") } == true) {
                        check(!control.tunnelRunning()) { "Native forwarding still running" }
                        check(!stopping.get()) { "VPN stopping" }
                        control.setConf("DisableNetwork", "0")
                        attempts.finishDrain()
                        startedAt = now
                        publish(Phase.STARTING, "Trying ${attempts.current}; captured traffic remains blocked until Tor is ready.")
                    }
                    return
                }
                when (attempts.poll(now, true, ready)) {
                    AutomaticBridgeAttempts.Decision.ADVANCE -> {
                        stopForwarding()
                        try {
                            check(!control.tunnelRunning()) { "Native forwarding still running" }
                            check(!stopping.get()) { "VPN stopping" }
                            val live = control
                            live.setConf("DisableNetwork", "1")
                            attempts.beginAdvance(now)
                            live.setConf(attempts.bridgeCommands(activeBridgeLines))
                            SessionState.transports("Automatic: ${attempts.current} (${attempts.position}/${attempts.total})")
                            publish(Phase.BLOCKED, "Switching bridge method; waiting for previous circuits to close.")
                        } catch (_: EngineFault) {
                            attempts.fail(); recoverNative("Native failure while switching bridges")
                        } catch (_: Exception) {
                            attempts.fail(); failStartup("Automatic bridges", "Safe transition could not be confirmed")
                        } catch (_: LinkageError) {
                            attempts.fail(); recoverNative("Native engine unavailable")
                        }
                        return
                    }
                    AutomaticBridgeAttempts.Decision.EXHAUSTED -> {
                        stopForwarding()
                        runCatching { control.setConf("DisableNetwork", "1") }
                        failStartup("Automatic bridges", "All permitted methods exhausted")
                        return
                    }
                    AutomaticBridgeAttempts.Decision.DRAIN_TIMEOUT -> {
                        attempts.fail(); failStartup("Automatic bridges", "Previous circuits did not close"); return
                    }
                    AutomaticBridgeAttempts.Decision.WAIT -> Unit
                }
                if (!attempts.canForward) { stopForwarding(); return }
            }
            if (!ready) {
                stopForwarding()
                val timedOut = android.os.SystemClock.elapsedRealtime() - startedAt > 120_000
                publish(if (timedOut || everForwarded) Phase.BLOCKED else Phase.STARTING,
                    if (everForwarded) "Circuit interrupted; waiting for Tor recovery. Captured traffic blocked." else "Tor circuit not ready; captured traffic blocked.", progress)
                return
            }
            if (stopping.get() || startupFailure != null || control.faulted) return
            if (forwarding && !control.tunnelRunning()) throw EngineFault("Native tunnel worker stopped")
            if (forwarding && lastPort != port) stopForwarding()
            if (!forwarding) {
                val torPort = requireNotNull(port)
                val proxy = if (networkPolicy.dns != DnsMode.MAPPED || networkPolicy.bypass.isNotEmpty() || networkPolicy.blockAds)
                    PolicyProxy(torPort, networkPolicy, if (networkPolicy.blockAds) AdBlockList.load(applicationContext) else null) else null
                synchronized(nativeLock) {
                    if (stopping.get() || startupFailure != null) { proxy?.close(); return }
                    policyProxy = proxy
                }
                val cfg = RoutingPolicy.tunnelConfig(proxy?.port ?: torPort, networkPolicy, proxy?.username, proxy?.password)
                val descriptor = tun ?: run { clearLocalForwarding(); return }
                tunnelMayRun = true
                control.startTunnel(cfg, descriptor)
                if (stopping.get() || control.faulted || !control.tunnelRunning()) throw EngineFault("Native tunnel did not remain ready")
                forwarding = true
                lastPort = port
                autoProbePending = true
                trafficCounter.beginTunnel()
                lastTrafficSample = 0L
                // Publish readiness only on a forwarding transition. A periodic poll must
                // not replace a completed (or failed) exit probe, or generate repeated logs.
                publish(Phase.TEST_ROUTING, "Tor circuit and tunnel worker reported ready. Traffic and leak tests are unverified.", 100)
            }
            everForwarded = true
            val sampleNow = android.os.SystemClock.elapsedRealtime()
            if (sampleNow - lastTrafficSample >= 5_000L) {
                lastTrafficSample = sampleNow
                // Presentation only; the normal health check handles IPC/native failures.
                runCatching { control.tunnelStats() }.getOrNull()?.let { raw ->
                    if (forwarding && !stopping.get() && engine === control && !control.faulted)
                        trafficCounter.sample(raw)?.let { SessionState.trafficSample(it) }
                }
            }
            if (nextRotation == null) nextRotation = RotationPolicy.next(android.os.SystemClock.elapsedRealtime(), rotationMinutes)
            val nowMs = android.os.SystemClock.elapsedRealtime()
            if (!forwarding) nextRecheck = null
            else if (nextRecheck == null) nextRecheck = nowMs + exitHoldMinutes * 60_000L + 20_000L
            else if (nowMs >= nextRecheck!! && !probeBusy.get() && !afterCircuitPending && !autoProbePending) {
                nextRecheck = nowMs + exitHoldMinutes * 60_000L + 20_000L
                probeExit(false)
            }
            if (afterCircuitPending && !probeBusy.get()) {
                afterCircuitPending = false
                probeExit(true)
            } else if (autoProbePending && !probeBusy.get()) {
                autoProbePending = false
                probeExit(false)
            }
            if (RotationPolicy.due(android.os.SystemClock.elapsedRealtime(), nextRotation, forwarding) && !probeBusy.get() && !afterCircuitPending) {
                nextRotation = RotationPolicy.next(android.os.SystemClock.elapsedRealtime(), rotationMinutes)
                requestCircuit()
            }
        } catch (_: EngineFault) {
            recoverNative("Native engine control or forwarding failed")
        } catch (e: Exception) {
            failStartup("Engine check", e.javaClass.simpleName)
        } catch (_: LinkageError) {
            recoverNative("Native engine unavailable")
        }
    }

    /** Close Tor's connections bound to a lost network and let it reconnect. Worker thread only. */
    private fun refreshTorNetwork() {
        val control = engine ?: return
        if (stopping.get() || startupFailure != null || control.faulted) return
        if (recovery.state != NativeRecoveryPolicy.State.ACTIVE || automaticAttempts?.draining == true) return
        control.setConf("DisableNetwork", "1")
        control.setConf("DisableNetwork", "0")
        forwardingGeneration++
        torExitConfirmed = false
        confirmedExitIp = null
        SessionState.network("Network changed; Tor is reconnecting over the new network")
    }

    private fun requestCircuit() {
        if (!forwarding || stopping.get() || startupFailure != null) return
        val now = android.os.SystemClock.elapsedRealtime()
        if (lastCircuit != 0L && now - lastCircuit < 10_000) return
        try {
            val control = engine ?: return
            control.signal("NEWNYM")
            lastCircuit = now
            nextRotation = RotationPolicy.next(now, rotationMinutes)
            SessionState.markCircuit()
            forwardingGeneration++
            torExitConfirmed = false
            confirmedExitIp = null
            autoProbePending = false
            publish(Phase.TEST_ROUTING, "New circuit requested. Existing streams may continue; exit verification pending.", 100)
            afterCircuitPending = true
        } catch (_: EngineFault) {
            recoverNative("New Circuit control failed")
        } catch (_: Exception) {
            // Rejected NEWNYM alone does not stop an already-running tunnel.
            publish(Phase.TEST_ROUTING, "New circuit request could not be confirmed. Existing streams may continue; see diagnostics.", 100)
        }
    }

    private fun probeExit(afterCircuit: Boolean) {
        val port = lastPort ?: return
        val sourceEngine = engine ?: return
        if (!forwarding || stopping.get() || startupFailure != null || sourceEngine.faulted || !probeBusy.compareAndSet(false, true)) return
        val generation = forwardingGeneration
        torExitConfirmed = false
        confirmedExitIp = null
        SessionState.probeMessage("Checking Tor exit through local SOCKS only…")
        publish(Phase.TEST_ROUTING, "Tor SOCKS exit verification in progress. Device traffic remains unverified.", 100)
        try {
            probes.execute {
                val outcome = runCatching { TorProbe.check(port) }
                try {
                    worker.execute resultHandler@{
                        try {
                            // Process results on the same worker as stop, restart and NEWNYM.
                            if (stopping.get() || !forwarding || lastPort != port || forwardingGeneration != generation ||
                                startupFailure != null || engine !== sourceEngine || sourceEngine.faulted) return@resultHandler
                            val result = outcome.getOrNull()
                            if (result == null) {
                                torExitConfirmed = false
                                confirmedExitIp = null
                                SessionState.probeMessage("Tor exit check failed. No direct fallback was attempted.")
                                publish(Phase.TEST_ROUTING, "Tor exit check failed; connection verification unavailable.", 100)
                                return@resultHandler
                            }
                            torExitConfirmed = result.isTor
                            confirmedExitIp = result.ip.takeIf { result.isTor }
                            SessionState.probeResult(result, afterCircuit)
                            publish(Phase.TEST_ROUTING, if (result.isTor) "Verified as Tor by check.torproject.org" else "Not confirmed as Tor. Open Diagnostics.", 100)
                            if (result.isTor && selectedBridgeMode != BridgePolicy.DIRECT) {
                                val circuits = runCatching { sourceEngine.getInfo("circuit-status") }.getOrNull()
                                val method = circuits?.let { TransportSelection.observed(it, activeBridgeLines) }
                                if (method != null && method != observedTransport && !sourceEngine.faulted) {
                                    observedTransport = method
                                    ConnectionSettings.prefs(this).edit().putString(ConnectionSettings.LAST_TRANSPORT, method).apply()
                                    SessionState.transports("Observed built bridge circuits: $method")
                                }
                            }
                        } finally { probeBusy.set(false) }
                    }
                } catch (_: java.util.concurrent.RejectedExecutionException) { probeBusy.set(false) }
            }
        } catch (_: java.util.concurrent.RejectedExecutionException) {
            probeBusy.set(false)
            SessionState.probeMessage("Tor exit check could not start.")
            publish(Phase.TEST_ROUTING, "Tor exit check could not start; verification unavailable.", 100)
        }
    }

    private fun clearLocalForwarding() = synchronized(nativeLock) {
        trafficCounter.endTunnel()
        if (forwarding || tunnelMayRun) {
            forwardingGeneration++
            SessionState.invalidateExit()
        }
        torExitConfirmed = false
        confirmedExitIp = null
        autoProbePending = false
        afterCircuitPending = false
        nextRotation = null
        nextRecheck = null
        runCatching { policyProxy?.close() }
        policyProxy = null
        forwarding = false
        lastPort = null
    }

    /** Only the VPN worker issues native commands. Never start another tunnel without stop confirmation. */
    private fun stopForwarding() {
        val mightRun = tunnelMayRun
        clearLocalForwarding()
        if (mightRun) {
            val client = engine ?: throw EngineFault("Tunnel owner unavailable")
            client.stopTunnel()
            tunnelMayRun = false
        }
    }

    private fun stopSession() {
        if (!stopping.compareAndSet(false, true)) return
        getSharedPreferences(PREFS, MODE_PRIVATE).edit().putBoolean(SESSION_REQUESTED, false).commit()
        publish(Phase.STOPPING, "Disconnecting VeylRoute Nexus.")
        watcher?.close(); watcher = null
        worker.shutdownNow()
        probes.shutdownNow()
        // Retire immediately; an in-flight IPC command must not start a replacement.
        engine?.retire()
        Thread {
            runCatching { worker.awaitTermination(15, TimeUnit.SECONDS) }
            val old = engine
            old?.retire()
            val retired = old == null || old.awaitRetirement(15_000)
            clearLocalForwarding()
            main.post {
                if (!retired && tun != null && prepare(this) == null) {
                    stopping.set(false)
                    startupFailure = "Could not confirm engine shutdown. Disconnect again or use Android VPN settings."
                    publish(Phase.BLOCKED, requireNotNull(startupFailure))
                } else {
                    if (retired) cleanupRetiredFiles()
                    cleanup()
                    started.set(false)
                    publish(Phase.IDLE, "VPN disconnected. Normal network settings apply.")
                    stopForeground(STOP_FOREGROUND_REMOVE)
                    getSystemService(NotificationManager::class.java).cancel(NOTIFICATION)
                    stopSelf()
                }
            }
        }.start()
    }

    private fun cleanup() {
        clearLocalForwarding()
        try { tun?.close() } catch (_: Exception) {}
        tun = null
    }

    override fun onRevoke() {
        getSharedPreferences(PREFS, MODE_PRIVATE).edit().putBoolean(SESSION_REQUESTED, false).commit()
        stopSession()
    }

    override fun onDestroy() {
        stopping.set(true)
        watcher?.close(); watcher = null
        worker.shutdownNow()
        probes.shutdownNow()
        engine?.retire()
        if (engine?.retirementConfirmed != false) cleanupRetiredFiles()
        cleanup()
        started.set(false)
        notificationRevision.incrementAndGet()
        stopForeground(STOP_FOREGROUND_REMOVE)
        getSystemService(NotificationManager::class.java).cancel(NOTIFICATION)
        if (SessionState.status.value.phase != Phase.ERROR) {
            SessionState.publish(SessionStatus(Phase.IDLE, "VPN service ended. Protection is not active."))
        }
        main.post { QuickConnectTile.refresh(this) }
        super.onDestroy()
    }

    private fun publish(phase: Phase, detail: String, progress: Int = 0) {
        if (stopping.get() && phase !in setOf(Phase.STOPPING, Phase.IDLE)) return
        if (phase == Phase.TEST_ROUTING && (!forwarding || engine?.faulted != false)) return
        val failure = startupFailure
        if (failure != null && phase !in setOf(Phase.STOPPING, Phase.IDLE)) {
            if (phase != Phase.BLOCKED || detail != failure) return
        }
        val revision = notificationRevision.incrementAndGet()
        SessionState.publish(SessionStatus(phase, detail, progress))
        main.post {
            if (revision != notificationRevision.get()) return@post
            QuickConnectTile.refresh(this)
            val nm = getSystemService(NotificationManager::class.java)
            if (started.get() && phase in setOf(Phase.STARTING, Phase.TEST_ROUTING, Phase.BLOCKED, Phase.STOPPING)) {
                nm.notify(NOTIFICATION, notification(phase, detail, progress))
            } else nm.cancel(NOTIFICATION)
        }
    }

    /** Actions are explicit, immutable, and never start a disconnected VPN. */
    private fun notification(phase: Phase, message: String, progress: Int): Notification {
        val open = PendingIntent.getActivity(this, 0, Intent(this, MainActivity::class.java), PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
        val stop = PendingIntent.getService(this, 1, Intent(this, VeylVpnService::class.java).setAction(STOP).setData(notificationSessionUri), PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
        val circuit = PendingIntent.getService(this, 2, Intent(this, VeylVpnService::class.java).setAction(NEW_CIRCUIT).setData(notificationSessionUri), PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
        val ready = phase == Phase.TEST_ROUTING && forwarding && !stopping.get() && engine?.faulted == false && startupFailure == null
        val displayedPhase = if (phase == Phase.TEST_ROUTING && !ready) Phase.BLOCKED else phase
        val title = when (displayedPhase) {
            Phase.STARTING -> if (recovery.restarts > 0) "VeylRoute Nexus · Reconnecting" else "VeylRoute Nexus · Connecting"
            Phase.TEST_ROUTING -> if (torExitConfirmed) "VeylRoute Nexus · Connected to Tor" else "VeylRoute Nexus · Tor connection ready"
            Phase.BLOCKED -> "VeylRoute Nexus · Connection interrupted"
            Phase.STOPPING -> "VeylRoute Nexus · Disconnecting"
            else -> "VeylRoute Nexus"
        }
        val displayMessage = if (phase == Phase.TEST_ROUTING && !ready) "Connection interrupted. Checking engine status." else message
        val summary = if (ready && torExitConfirmed) confirmedExitIp?.let { "Tor exit: $it" } ?: "Tor exit confirmed" else displayMessage
        val builder = Notification.Builder(this, CHANNEL)
            .setSmallIcon(R.drawable.ic_veylroute_tile)
            .setContentTitle(title)
            .setContentText(summary)
            .setStyle(Notification.BigTextStyle().bigText(if (ready && torExitConfirmed) summary + "\n" + displayMessage else displayMessage))
            .setContentIntent(open)
            .setCategory(Notification.CATEGORY_SERVICE)
            .setVisibility(Notification.VISIBILITY_PRIVATE)
            .setOnlyAlertOnce(true)
            .setOngoing(true)
            .setShowWhen(false)
        if (phase == Phase.STARTING) builder.setProgress(100, progress.coerceIn(0, 100), progress == 0)
        if (phase != Phase.STOPPING) builder.addAction(Notification.Action.Builder(null, "Disconnect", stop).build())
        if (ready)
            builder.addAction(Notification.Action.Builder(null, "New circuit", circuit).build())
        return builder.build()
    }
}
