package com.admknight.veylroute

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.ComponentName
import android.content.Context
import android.content.IntentFilter
import android.content.Intent
import android.content.ServiceConnection
import android.content.pm.ServiceInfo
import android.net.VpnService
import android.os.Build
import android.os.IBinder
import android.os.ParcelFileDescriptor
import android.os.Handler
import android.os.Looper
import android.util.AtomicFile
import android.util.Log
import androidx.localbroadcastmanager.content.LocalBroadcastManager
import hev.htproxy.TProxyService
import org.torproject.jni.TorService
import java.io.File
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean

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
    @Volatile private var tor: TorService? = null
    @Volatile private var forwarding = false
    private var bound = false
    private var receiverRegistered = false
    @Volatile private var startupFailure: String? = null
    @Volatile private var runtimeTorrc: File? = null
    private var policyProxy: PolicyProxy? = null
    private var networkPolicy = NetworkPolicy(DnsMode.MAPPED, emptySet())
    private var autoReconnect = true
    private var rotationMinutes = 0
    private var nextRotation: Long? = null
    private var watcher: UnderlyingNetworkWatcher? = null
    private var underlying: Set<android.net.Network>? = null
    private var selectedBridgeMode = BridgePolicy.AUTO
    private var activeBridgeLines = emptyList<String>()
    private var observedTransport: String? = null
    private var afterCircuitPending = false
    private var automaticAttempts: AutomaticBridgeAttempts? = null
    private val torEvents = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) {
            if (intent.action == TorService.ACTION_ERROR && !stopping.get()) {
                failStartup("Tor runtime", "upstream engine error")
            }
        }
    }
    private var startedAt = 0L
    private var lastCircuit = 0L

    private val connection = object : ServiceConnection {
        override fun onServiceConnected(name: ComponentName?, binder: IBinder?) {
            if (!stopping.get()) tor = (binder as? TorService.LocalBinder)?.service
        }
        override fun onServiceDisconnected(name: ComponentName?) {
            tor = null
        }
        override fun onBindingDied(name: ComponentName?) {
            tor = null
            failStartup("Tor service binding", "binding died")
        }
        override fun onNullBinding(name: ComponentName?) {
            tor = null
            failStartup("Tor service binding", "null binding")
        }
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            STOP -> stopSession()
            NEW_CIRCUIT -> if (started.get() && !stopping.get()) worker.execute { requestCircuit() }
            HEALTH -> if (started.get() && !stopping.get()) probeExit(false)
            START -> if (started.compareAndSet(false, true)) startSession()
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
            nm.createNotificationChannel(NotificationChannel(CHANNEL, "VeylRoute development VPN", NotificationManager.IMPORTANCE_LOW))
            val n = notification("Starting test VPN")
            if (Build.VERSION.SDK_INT >= 34) {
                startForeground(NOTIFICATION, n, ServiceInfo.FOREGROUND_SERVICE_TYPE_SYSTEM_EXEMPTED)
            } else startForeground(NOTIFICATION, n)
            val prefs = getSharedPreferences(PREFS, MODE_PRIVATE)
            autoReconnect = prefs.getBoolean(AUTO_RECONNECT, true)
            rotationMinutes = RotationPolicy.validate(prefs.getInt(RotationPolicy.PREF, 0))
            networkPolicy = ConnectionSettings.network(prefs)
            val countries = RoutingPolicy.chooseExits(RoutingPolicy.countries(prefs.getString(EXITS, "") ?: ""), prefs.getBoolean(RANDOM_EXIT, false))
            SessionState.resetDiagnostics(countries)
            val mode = prefs.getString(ROUTING_MODE, RoutingPolicy.SYSTEM_WIDE) ?: RoutingPolicy.SYSTEM_WIDE
            val routingKey = if (mode == RoutingPolicy.SELECTED_APPS) TOR_APPS else BYPASS
            val packages = RoutingPolicy.routedPackages(mode, prefs.getStringSet(routingKey, emptySet())?.toSet() ?: emptySet(), packageName)
            // Never silently rewrite the user routing policy for lockdown.
            check(!isLockdownEnabled || (mode == RoutingPolicy.SYSTEM_WIDE && packages.isEmpty() && networkPolicy.bypass.isEmpty())) { "Lockdown requires system-wide routing without direct exceptions" }
            // Establish capture before Tor bootstrap; do not call allowBypass().
            val builder = Builder().setSession("VeylRoute development VPN").setMtu(RoutingPolicy.MTU)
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
                            stopForwarding()
                            publish(Phase.BLOCKED, "Underlying network changed; waiting for Tor readiness. Captured traffic blocked.")
                        }
                    }
                } }
            }
            try { watcher?.start() } catch (_: Exception) { watcher?.close(); watcher = null; SessionState.network("Underlying network monitoring unavailable") }
            publish(Phase.STARTING, "TUN established. Waiting for Tor; captured traffic is blocked.")
            worker.execute {
                var stage = "bridge configuration"
                try {
                    val bridge = BridgeStore.load(this)
                    stage = "IPv4 country database"
                    val ip = if (countries.isEmpty()) null else copyGeoip("geoip")
                    stage = "IPv6 country database"
                    val ip6 = if (countries.isEmpty()) null else copyGeoip("geoip6")
                    if (stopping.get()) return@execute
                    stage = "bridge transport startup"
                    val ports = BridgeTransport.start(this, bridge)
                    selectedBridgeMode = bridge.mode
                    activeBridgeLines = BridgePolicy.activeLines(bridge.mode, bridge.lines).filter { it.substringBefore(' ') in ports.keys }
                    automaticAttempts = if (bridge.mode == BridgePolicy.AUTO) AutomaticBridgeAttempts(ports.keys,
                        prefs.getString(ConnectionSettings.LAST_TRANSPORT, null)) else null
                    val attempts = automaticAttempts
                    SessionState.transports(if (attempts != null) "Automatic: ${attempts.current} (${attempts.position}/${attempts.total})"
                        else if (bridge.mode == BridgePolicy.DIRECT) "Direct Tor" else "Selected bridge: ${ports.keys.joinToString()}")
                    if (stopping.get()) return@execute
                    stage = "Tor configuration file"
                    val torrc = TorService.getTorrc(this)
                    val parent = requireNotNull(torrc.parentFile)
                    check(parent.isDirectory || parent.mkdirs()) { "Tor configuration directory unavailable" }
                    val fullConfig = RoutingPolicy.torConfig(countries, ip, ip6, bridge.mode, bridge.lines, ports)
                    val config = automaticAttempts?.initialConfig(fullConfig) ?: fullConfig
                    runtimeTorrc = torrc
                    writeAtomic(torrc) { it.write(config.toByteArray(Charsets.UTF_8)) }
                    check(torrc.readText() == config) { "Tor configuration verification failed" }
                    main.post {
                        if (!stopping.get() && startupFailure == null) {
                            try {
                                LocalBroadcastManager.getInstance(this).registerReceiver(torEvents, IntentFilter(TorService.ACTION_ERROR))
                                receiverRegistered = true
                                bound = bindService(Intent(this, TorService::class.java), connection, BIND_AUTO_CREATE)
                                if (!bound) failStartup("Tor service binding", "bind returned false")
                            } catch (e: Exception) {
                                failStartup("Tor service binding", e.javaClass.simpleName)
                            } catch (e: LinkageError) {
                                failStartup("Tor native library", e.javaClass.simpleName)
                            }
                        }
                    }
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
            } else publish(Phase.BLOCKED, "Startup failed. Captured traffic remains blocked.")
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

    private fun failStartup(stage: String, reason: String) {
        if (stopping.get()) return
        val detail = RoutingPolicy.startupFailureLabel(stage, reason)
        // Preserve the first actual failure rather than replacing it with generic 0% polling.
        synchronized(this) {
            if (startupFailure != null) return
            startupFailure = detail
        }
        Log.e("VeylRoute", detail)
        publish(Phase.BLOCKED, detail)
    }

    private fun checkEngine() {
        if (stopping.get() || tun == null) return
        if (startupFailure != null) {
            stopForwarding()
            return
        }
        if (underlying?.isEmpty() == true) {
            automaticAttempts?.poll(android.os.SystemClock.elapsedRealtime(), false, false)
            stopForwarding()
            publish(Phase.BLOCKED, "No underlying network; captured traffic blocked until Tor recovers.")
            return
        }
        try {
            if (isLockdownEnabled && networkPolicy.bypass.isNotEmpty()) {
                stopForwarding()
                failStartup("Lockdown policy", "Direct host exceptions are incompatible")
                return
            }
            val service = tor
            val control = service?.torControlConnection
            val bootstrap = if (control != null) control.getInfo("status/bootstrap-phase") else null
            val circuit = if (control != null) control.getInfo("status/circuit-established") else null
            val port = if (control != null) RoutingPolicy.loopbackPort(control.getInfo("net/listeners/socks")) else null
            val progress = Regex("PROGRESS=([0-9]{1,3})").find(bootstrap ?: "")?.groupValues?.get(1)?.toIntOrNull()?.coerceIn(0, 100) ?: 0
            if (startupFailure != null) { stopForwarding(); return }
            val ready = RoutingPolicy.torReady(bootstrap, circuit, port)
            val attempts = automaticAttempts
            if (attempts != null) {
                val now = android.os.SystemClock.elapsedRealtime()
                if (attempts.draining) {
                    stopForwarding()
                    if (attempts.poll(now, true, false) == AutomaticBridgeAttempts.Decision.DRAIN_TIMEOUT) {
                        attempts.fail(); failStartup("Automatic bridges", "Previous circuits did not close"); return
                    }
                    if (control != null && circuit == "0" && control.getInfo("circuit-status")?.lineSequence()?.none { it.contains(" BUILT ") } == true) {
                        check(!TProxyService.TProxyIsRunning()) { "Native forwarding still running" }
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
                            check(!TProxyService.TProxyIsRunning()) { "Native forwarding still running" }
                            check(!stopping.get()) { "VPN stopping" }
                            val live = requireNotNull(control) { "Tor control unavailable" }
                            live.setConf("DisableNetwork", "1")
                            attempts.beginAdvance(now)
                            live.setConf(attempts.bridgeCommands(activeBridgeLines))
                            SessionState.transports("Automatic: ${attempts.current} (${attempts.position}/${attempts.total})")
                            publish(Phase.BLOCKED, "Switching bridge method; waiting for previous circuits to close.")
                        } catch (_: Exception) {
                            attempts.fail(); failStartup("Automatic bridges", "Safe transition could not be confirmed")
                        } catch (_: LinkageError) {
                            attempts.fail(); failStartup("Automatic bridges", "Native engine unavailable")
                        }
                        return
                    }
                    AutomaticBridgeAttempts.Decision.EXHAUSTED -> {
                        stopForwarding()
                        runCatching { control?.setConf("DisableNetwork", "1") }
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
            synchronized(nativeLock) {
                if (stopping.get() || startupFailure != null) return
                if (forwarding && (lastPort != port || !TProxyService.TProxyIsRunning())) stopForwarding()
                if (!forwarding) {
                    val cfg = File(filesDir, "tunnel-dev.yml")
                    val torPort = requireNotNull(port)
                    // Mapped-only default preserves the previously tested configuration. Optional policies use the authenticated boundary.
                    val proxy = if (networkPolicy.dns != DnsMode.MAPPED || networkPolicy.bypass.isNotEmpty()) PolicyProxy(torPort, networkPolicy) else null
                    policyProxy = proxy
                    writeAtomic(cfg) { it.write(RoutingPolicy.tunnelConfig(proxy?.port ?: torPort, networkPolicy, proxy?.username, proxy?.password).toByteArray(Charsets.UTF_8)) }
                    val fd = tun?.fd ?: run { proxy?.close(); policyProxy = null; return }
                    forwarding = TProxyService.TProxyStartService(cfg.absolutePath, fd)
                    lastPort = port
                    if (forwarding) autoProbePending = true
                    if (!forwarding) { policyProxy?.close(); policyProxy = null }
                }
                if (!forwarding || !TProxyService.TProxyIsRunning()) {
                    publish(Phase.BLOCKED, "Tunnel worker unavailable; captured traffic blocked.", 100)
                    return
                }
            }
            everForwarded = true
            publish(Phase.TEST_ROUTING, "Tor circuit and tunnel worker reported ready. Traffic and leak tests are unverified.", 100)
            if (nextRotation == null) nextRotation = RotationPolicy.next(android.os.SystemClock.elapsedRealtime(), rotationMinutes)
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
        } catch (_: Exception) {
            stopForwarding()
            publish(Phase.BLOCKED, "Engine check failed; captured traffic blocked.")
        } catch (_: LinkageError) {
            stopForwarding()
            publish(Phase.BLOCKED, "Tunnel native library unavailable; captured traffic blocked.")
        }
    }

    private fun requestCircuit() {
        if (!forwarding || stopping.get() || startupFailure != null) return
        val now = android.os.SystemClock.elapsedRealtime()
        if (lastCircuit != 0L && now - lastCircuit < 10_000) return
        try {
            val control = tor?.torControlConnection ?: return
            control.signal("NEWNYM")
            lastCircuit = now
            nextRotation = RotationPolicy.next(now, rotationMinutes)
            SessionState.markCircuit()
            publish(Phase.TEST_ROUTING, "Tor accepted New Circuit request; existing streams are not closed.", 100)
            afterCircuitPending = true
        } catch (_: Exception) {
            publish(Phase.BLOCKED, "New Circuit request failed. Checking engine status.")
        }
    }

    private fun probeExit(afterCircuit: Boolean) {
        val port = lastPort ?: return
        if (!forwarding || stopping.get() || startupFailure != null || !probeBusy.compareAndSet(false, true)) return
        val generation = forwardingGeneration
        SessionState.probeMessage("Checking Tor exit through local SOCKS only…")
        try {
            probes.execute {
                try {
                    val result = TorProbe.check(port)
                    if (!stopping.get() && forwarding && lastPort == port && forwardingGeneration == generation && startupFailure == null) {
                        SessionState.probeResult(result, afterCircuit)
                        if (result.isTor && selectedBridgeMode != BridgePolicy.DIRECT) runCatching { worker.execute {
                            if (!stopping.get() && forwarding && forwardingGeneration == generation && startupFailure == null) {
                                val circuits = runCatching { tor?.torControlConnection?.getInfo("circuit-status") }.getOrNull()
                                val method = circuits?.let { TransportSelection.observed(it, activeBridgeLines) }
                                if (method != null && method != observedTransport) {
                                    observedTransport = method
                                    ConnectionSettings.prefs(this).edit().putString(ConnectionSettings.LAST_TRANSPORT, method).apply()
                                    SessionState.transports("Observed built bridge circuits: $method")
                                }
                            }
                        } }
                    }
                } catch (_: Exception) {
                    if (!stopping.get() && forwarding && forwardingGeneration == generation) SessionState.probeMessage("Tor exit check failed. No direct fallback was attempted.")
                } finally { probeBusy.set(false) }
            }
        } catch (_: java.util.concurrent.RejectedExecutionException) { probeBusy.set(false) }
    }

    private fun stopForwarding() = synchronized(nativeLock) {
        if (forwarding) {
            forwardingGeneration++
            SessionState.invalidateExit()
        }
        autoProbePending = false
        afterCircuitPending = false
        nextRotation = null
        policyProxy?.close()
        policyProxy = null
        if (forwarding) {
            // External descriptor remains owned by this VPN service.
            try { TProxyService.TProxyStopService() } catch (_: Exception) {} catch (_: LinkageError) {}
        }
        runCatching { AtomicFile(File(filesDir, "tunnel-dev.yml")).delete() }
        forwarding = false
        lastPort = null
    }

    private fun stopSession() {
        if (!stopping.compareAndSet(false, true)) return
        getSharedPreferences(PREFS, MODE_PRIVATE).edit().putBoolean(SESSION_REQUESTED, false).commit()
        publish(Phase.STOPPING, "Stopping test VPN. Direct connectivity will resume.")
        watcher?.close(); watcher = null
        worker.shutdownNow()
        probes.shutdownNow()
        Thread {
            // Wait for startup/configuration work to finish before deleting runtime files.
            runCatching { worker.awaitTermination(15, TimeUnit.SECONDS) }
            stopForwarding()
            runCatching { BridgeTransport.stop() }
            main.post {
                cleanup()
                publish(Phase.IDLE, "VPN stopped. Direct connectivity may resume.")
                stopForeground(STOP_FOREGROUND_REMOVE)
                stopSelf()
            }
        }.start()
    }

    private fun cleanup() {
        tor = null
        if (receiverRegistered) {
            LocalBroadcastManager.getInstance(this).unregisterReceiver(torEvents)
            receiverRegistered = false
        }
        if (bound) {
            try { unbindService(connection) } catch (_: IllegalArgumentException) {}
            bound = false
        }
        runtimeTorrc?.let { runCatching { AtomicFile(it).delete() } }
        runtimeTorrc = null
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
        stopForwarding()
        runCatching { BridgeTransport.stop() }
        cleanup()
        if (SessionState.status.value.phase != Phase.ERROR) {
            SessionState.publish(SessionStatus(Phase.IDLE, "VPN service ended. Protection is not active."))
        }
        main.post { QuickConnectTile.refresh(this) }
        super.onDestroy()
    }

    private fun publish(phase: Phase, detail: String, progress: Int = 0) {
        if (stopping.get() && phase !in setOf(Phase.STOPPING, Phase.IDLE)) return
        val failure = startupFailure
        if (failure != null && phase !in setOf(Phase.STOPPING, Phase.IDLE)) {
            if (phase != Phase.BLOCKED || detail != failure) return
        }
        SessionState.publish(SessionStatus(phase, detail, progress))
        main.post {
            QuickConnectTile.refresh(this)
            if (started.get() && !stopping.get()) {
                getSystemService(NotificationManager::class.java).notify(NOTIFICATION, notification(detail))
            }
        }
    }

    private fun notification(message: String): Notification {
        val open = PendingIntent.getActivity(this, 0, Intent(this, MainActivity::class.java), PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
        val stop = PendingIntent.getService(this, 1, Intent(this, VeylVpnService::class.java).setAction(STOP), PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
        return Notification.Builder(this, CHANNEL)
            .setSmallIcon(android.R.drawable.ic_lock_lock)
            .setContentTitle("VeylRoute — development VPN")
            .setContentText(message)
            .setContentIntent(open)
            .setOngoing(true)
            .addAction(Notification.Action.Builder(null, "Stop VPN", stop).build())
            .build()
    }
}
