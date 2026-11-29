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
        try {
            val transports = lines.map { it.substringBefore(' ') }.toSet().sorted()
            if (BridgePolicy.SNOWFLAKE in transports) {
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
            return transports.associateWith { name ->
                running.add(name)
                instance.start(name, null)
                val port = instance.port(name)
                check(port in 1L..65535L) { "Transport did not expose a valid local port." }
                port.toInt()
            }
        } catch (e: Throwable) {
            runCatching { stop() }
            throw e
        }
    }

    @Synchronized fun stop() {
        // Preserve failed stop entries for a subsequent cleanup attempt.
        val instance = controller ?: return
        running.toList().forEach { name ->
            instance.stop(name)
            running.remove(name)
        }
    }
}
