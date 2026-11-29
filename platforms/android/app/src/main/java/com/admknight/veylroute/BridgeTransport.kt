package com.admknight.veylroute

import IPtProxy.Controller
import IPtProxy.IPtProxy
import IPtProxy.OnTransportEvents
import android.content.Context
import java.io.File

/** A single process-owned IPtProxy controller. No bridge values are logged. */
object BridgeTransport {
    private var controller: Controller? = null
    private var running = false

    @Synchronized fun start(context: Context): Int {
        check(!running) { "Previous obfs4 transport is still running." }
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
            instance.start(IPtProxy.Obfs4, null)
            val port = instance.port(IPtProxy.Obfs4)
            check(port in 1L..65535L) { "obfs4 did not expose a valid local port." }
            running = true
            return port.toInt()
        } catch (e: Throwable) {
            runCatching { instance.stop(IPtProxy.Obfs4) }
            throw e
        }
    }

    @Synchronized fun stop() {
        if (!running) return
        controller?.stop(IPtProxy.Obfs4)
        running = false
    }
}
