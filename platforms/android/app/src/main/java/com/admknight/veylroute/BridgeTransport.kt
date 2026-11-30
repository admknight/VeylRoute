package com.admknight.veylroute

import IPtProxy.Controller
import IPtProxy.OnTransportEvents
import android.content.Context
import java.io.File

/** One process-owned transport controller. Never log private bridge values. */
object BridgeTransport {
    private var controller: Controller? = null
    private val running = linkedSetOf<String>()

    @Synchronized fun start(context: Context, settings: BridgeSettings): Map<String, Int> {
        check(running.isEmpty()) { "Previous transport is still running." }
        val lines = BridgePolicy.activeLines(settings.mode, settings.lines)
        if (lines.isEmpty()) return emptyMap()
        val instance = controller ?: run {
            val dir = File(context.noBackupFilesDir, "transport-state")
            check(dir.isDirectory || dir.mkdirs())
            Controller(dir.absolutePath, false, false, "ERROR", object : OnTransportEvents {
                override fun connected(name: String?) = Unit
                override fun error(name: String?, error: Exception?) = Unit
                override fun stopped(name: String?, error: Exception?) = Unit
            }).also { controller = it }
        }
        val automatic = settings.mode == BridgePolicy.AUTO
        val available = lines.map { it.substringBefore(' ') }.toSet()
        val order = if (automatic) TransportSelection.order(available, ConnectionSettings.prefs(context).getString(ConnectionSettings.LAST_TRANSPORT, null)) else available.sorted()
        val ports = linkedMapOf<String,Int>()
        try {
            for (name in order) {
                try {
                    if (name == BridgePolicy.SNOWFLAKE) {
                        val args = PublicBridges.snowflake.first().split(' ').drop(3).associate {
                            val pair = it.split("=", limit = 2); pair[0] to pair[1]
                        }
                        instance.snowflakeBrokerUrl = args.getValue("url")
                        instance.snowflakeFrontDomains = args.getValue("fronts")
                        instance.snowflakeIceServers = args.getValue("ice")
                        instance.snowflakeAmpCacheUrl = ""
                        instance.snowflakeSqsUrl = ""
                        instance.snowflakeSqsCreds = ""
                    }
                    running.add(name)
                    instance.start(name, null)
                    val port = instance.port(name)
                    check(port in 1L..65535L) { "Transport did not expose a valid local port." }
                    ports[name] = port.toInt()
                } catch (e: Exception) {
                    // Do not silently move an explicit method to another one. In Automatic, only
                    // continue if a failed local transport is fully stopped. No direct fallback.
                    if (name in running) { instance.stop(name); running.remove(name) }
                    if (!automatic) throw e
                }
            }
            check(ports.isNotEmpty()) { "No permitted bridge transport started." }
            return ports.toMap()
        } catch (e: Throwable) {
            runCatching { stop() }
            throw e
        }
    }

    @Synchronized fun stop() {
        val instance = controller ?: return
        var failure: Throwable? = null
        running.toList().forEach { name ->
            try { instance.stop(name); running.remove(name) }
            catch (e: Exception) { if (failure == null) failure = e }
            catch (e: LinkageError) { if (failure == null) failure = e }
        }
        failure?.let { throw it }
    }
}
