package com.admknight.veylroute

import android.app.Application
import android.app.Service
import android.content.BroadcastReceiver
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.ServiceConnection
import android.os.Bundle
import android.os.Handler
import android.os.HandlerThread
import android.os.IBinder
import android.os.Message
import android.os.Messenger
import android.os.ParcelFileDescriptor
import android.os.Process
import android.util.AtomicFile
import androidx.localbroadcastmanager.content.LocalBroadcastManager
import hev.htproxy.TProxyService
import org.torproject.jni.TorService
import java.io.File
import java.util.concurrent.Executors

/**
 * All native engines execute here, not in the VPN owner process.
 * A separate IPC looper can retire this process even if a native command is wedged.
 * Binding alone never starts a native engine. Only one owner and one start per process.
 */
class NativeEngineHost : Service() {
    private val commands = Executors.newSingleThreadExecutor()
    private lateinit var ipc: HandlerThread
    private lateinit var messenger: Messenger
    private var owner: IBinder? = null // IPC looper only
    @Volatile private var tor: TorService? = null
    @Volatile private var fault = false
    @Volatile private var torStarted = false
    private var transportMode: String? = null // commands executor only
    private var tunnelFd: ParcelFileDescriptor? = null // retained until native join or process death
    private val connection = object : ServiceConnection {
        override fun onServiceConnected(name: ComponentName?, binder: IBinder?) {
            tor = (binder as? TorService.LocalBinder)?.service
            if (tor == null) terminateOwnProcess()
        }
        override fun onServiceDisconnected(name: ComponentName?) { terminateOwnProcess() }
        override fun onBindingDied(name: ComponentName?) { terminateOwnProcess() }
        override fun onNullBinding(name: ComponentName?) { terminateOwnProcess() }
    }
    private val events = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) {
            if (torStarted && (intent.action == TorService.ACTION_ERROR ||
                (intent.action == TorService.ACTION_STATUS && intent.getStringExtra(TorService.EXTRA_STATUS) in
                    setOf(TorService.STATUS_STOPPING, TorService.STATUS_OFF)))) terminateOwnProcess()
        }
    }
    override fun onCreate() {
        super.onCreate()
        check(Application.getProcessName() == packageName + ":native_engine")
        ipc = HandlerThread("veyl-engine-ipc").apply { start() }
        messenger = Messenger(Handler(ipc.looper) { message -> receive(message); true })
        LocalBroadcastManager.getInstance(this).registerReceiver(events, IntentFilter().apply {
            addAction(TorService.ACTION_ERROR); addAction(TorService.ACTION_STATUS)
        })
    }
    override fun onBind(intent: Intent?): IBinder = messenger.binder
    private fun receive(message: Message) {
        // Private non-exported service plus same-UID and per-session owner authentication.
        val reply = message.replyTo ?: return
        if (message.sendingUid != Process.myUid()) return
        if (owner == null) {
            owner = reply.binder
            try { reply.binder.linkToDeath(IBinder.DeathRecipient { terminateOwnProcess() }, 0) }
            catch (_: android.os.RemoteException) { terminateOwnProcess(); return }
        }
        if (owner != reply.binder) return
        if (message.what == EngineProtocol.TERMINATE) { terminateOwnProcess(); return }
        val what = message.what
        val id = message.arg1
        val data = Bundle(message.data)
        try {
            commands.execute {
                try {
                    check(!fault)
                    val result = execute(what, data)
                    check(!fault)
                    respond(reply, id, true, result)
                } catch (_: Exception) {
                    // A failed native/control operation is not safe to continue.
                    fault = true; respond(reply, id, false, null); terminateOwnProcess()
                } catch (_: LinkageError) {
                    fault = true; respond(reply, id, false, null); terminateOwnProcess()
                }
            }
        } catch (_: java.util.concurrent.RejectedExecutionException) { terminateOwnProcess() }
    }
    @Suppress("DEPRECATION")
    private fun execute(what: Int, data: Bundle): String? = when (what) {
        EngineProtocol.TRANSPORTS -> {
            check(transportMode == null)
            val mode = requireNotNull(data.getString("mode"))
            val lines = BridgePolicy.parse(requireNotNull(data.getStringArrayList("lines")).joinToString("\n"))
            BridgePolicy.validateMode(mode, lines)
            val ports = BridgeTransport.start(this, BridgeSettings(mode, lines), data.getString("previous"))
            transportMode = mode
            ports.entries.joinToString("\n") { it.key + "=" + it.value }
        }
        EngineProtocol.START_TOR -> {
            check(!torStarted && transportMode != null)
            val config = requireNotNull(data.getString("config"))
            require(config.length in 1..65_536 && '\u0000' !in config)
            val bridgeLine = if (transportMode == BridgePolicy.DIRECT) "UseBridges 0" else "UseBridges 1"
            require(config.lines().count { it == "UseBridges 0" || it == "UseBridges 1" } == 1 && bridgeLine in config.lines())
            val file = TorService.getTorrc(this)
            writeAtomic(file, config)
            torStarted = true
            check(bindService(Intent(this, TorService::class.java), connection, BIND_AUTO_CREATE))
            null
        }
        EngineProtocol.GET_INFO -> {
            check(torStarted)
            val key = requireNotNull(data.getString("key"))
            require(key in setOf("status/bootstrap-phase", "status/circuit-established", "net/listeners/socks", "circuit-status"))
            // A null control connection before bootstrap is not a fatal failure.
            tor?.torControlConnection?.getInfo(key)
        }
        EngineProtocol.SET_CONF -> {
            val values = requireNotNull(data.getStringArrayList("values"))
            require(values.isNotEmpty() && values.size <= 65 && values.all { it.length <= 4096 && '\r' !in it && '\n' !in it })
            require(values.all { it == "DisableNetwork 0" || it == "DisableNetwork 1" || it == "UseBridges 1" || it.startsWith("Bridge ") })
            requireNotNull(tor?.torControlConnection).setConf(values)
            null
        }
        EngineProtocol.SIGNAL -> {
            require(data.getString("signal") == "NEWNYM")
            requireNotNull(tor?.torControlConnection).signal("NEWNYM")
            null
        }
        EngineProtocol.START_TUNNEL -> {
            check(torStarted && tunnelFd == null && !TProxyService.TProxyIsRunning())
            val fd = requireNotNull(data.getParcelable<ParcelFileDescriptor>("tun"))
            tunnelFd = fd
            val config = requireNotNull(data.getString("config"))
            require(config.length in 1..8192 && '\u0000' !in config)
            val file = File(filesDir, "tunnel-dev.yml")
            writeAtomic(file, config)
            check(TProxyService.TProxyStartService(file.absolutePath, fd.fd))
            check(TProxyService.TProxyIsRunning())
            null
        }
        EngineProtocol.STOP_TUNNEL -> {
            if (tunnelFd != null) {
                check(TProxyService.TProxyStopService())
                check(!TProxyService.TProxyIsRunning())
                tunnelFd?.close()
                tunnelFd = null
                AtomicFile(File(filesDir, "tunnel-dev.yml")).delete()
            }
            null
        }
        EngineProtocol.TUNNEL_RUNNING -> (tunnelFd != null && TProxyService.TProxyIsRunning()).toString()
        EngineProtocol.TUNNEL_STATS -> {
            // Pinned upstream JNI layout: tx_packets, rx_packets, tx_bytes, rx_bytes.
            // Optional presentation data; unsupported stats must not fail the engine.
            if (tunnelFd == null || !TProxyService.TProxyIsRunning()) null
            else runCatching { TProxyService.TProxyGetStats() }.getOrNull()
                ?.takeIf { it.size == 4 && it[2] >= 0 && it[3] >= 0 }
                ?.let { it[2].toString() + "," + it[3].toString() }
        }
        else -> error("Invalid engine command")
    }
    private fun writeAtomic(file: File, text: String) {
        val parent = requireNotNull(file.parentFile)
        check(parent.isDirectory || parent.mkdirs())
        val atomic = AtomicFile(file)
        val stream = atomic.startWrite()
        try { stream.write(text.toByteArray(Charsets.UTF_8)); atomic.finishWrite(stream) }
        catch (e: Throwable) { atomic.failWrite(stream); throw e }
        check(file.readText() == text)
    }
    private fun respond(reply: Messenger, id: Int, ok: Boolean, value: String?) {
        val response = Message.obtain(null, EngineProtocol.REPLY).apply {
            arg1 = id; arg2 = if (ok) 1 else 0
            data = Bundle().apply { putString("value", value) }
        }
        runCatching { reply.send(response) }
    }
    private fun terminateOwnProcess() {
        fault = true
        check(Application.getProcessName() == packageName + ":native_engine")
        // Only this private process can be terminated. All its native FDs are closed by the OS.
        Process.killProcess(Process.myPid())
    }
    override fun onDestroy() {
        fault = true
        LocalBroadcastManager.getInstance(this).unregisterReceiver(events)
        commands.shutdownNow()
        if (::ipc.isInitialized) ipc.quitSafely()
        super.onDestroy()
        terminateOwnProcess()
    }
}
