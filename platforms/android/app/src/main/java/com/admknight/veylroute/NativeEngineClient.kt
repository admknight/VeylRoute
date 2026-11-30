package com.admknight.veylroute

import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.ServiceConnection
import android.os.Bundle
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.os.Message
import android.os.Messenger
import android.os.ParcelFileDescriptor
import android.os.Process
import android.os.RemoteException
import java.io.IOException
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicInteger

internal object EngineProtocol {
    const val TRANSPORTS = 1
    const val START_TOR = 2
    const val GET_INFO = 3
    const val SET_CONF = 4
    const val SIGNAL = 5
    const val START_TUNNEL = 6
    const val STOP_TUNNEL = 7
    const val TUNNEL_RUNNING = 8
    const val TERMINATE = 9
    const val REPLY = 10
    const val TUNNEL_STATS = 11
}
internal class EngineFault(message: String) : IOException(message)

/** One generation of the private process. All control calls are bounded and run off the main looper. */
internal class NativeEngineClient(private val context: Context, private val onFault: (NativeEngineClient) -> Unit) {
    private class Pending(val id: Int) {
        val done = CountDownLatch(1)
        @Volatile var ok = false
        @Volatile var value: String? = null
    }
    private val lock = Any()
    private val connected = CountDownLatch(1)
    private val sequence = AtomicInteger(0)
    private val retiring = AtomicBoolean(false)
    private val broken = AtomicBoolean(false)
    private val deathObserved = AtomicBoolean(false)
    @Volatile private var binder: IBinder? = null
    @Volatile private var bound = false
    @Volatile private var pending: Pending? = null
    val faulted: Boolean get() = broken.get() || binder?.isBinderAlive == false
    // No START or native operation is possible until a binder has been accepted.
    // If a binder was accepted, only its actual death is sufficient, never a disconnect callback.
    val retirementConfirmed: Boolean get() = retiring.get() && !bound &&
        (binder == null || deathObserved.get() || binder?.isBinderAlive == false)
    private fun fault() {
        broken.set(true)
        connected.countDown()
        pending?.done?.countDown()
        if (!retiring.get()) onFault(this)
    }
    private val death = IBinder.DeathRecipient { deathObserved.set(true); fault() }
    private val replies = Messenger(Handler(Looper.getMainLooper()) { msg ->
        val p = pending
        if (msg.sendingUid == Process.myUid() && msg.what == EngineProtocol.REPLY && p != null && p.id == msg.arg1) {
            p.value = msg.data.getString("value")
            p.ok = msg.arg2 == 1
            p.done.countDown()
        }
        true
    })
    private val connection = object : ServiceConnection {
        override fun onServiceConnected(name: ComponentName?, service: IBinder?) {
            synchronized(lock) {
                if (retiring.get() || binder != null) return
                if (service == null) { fault(); return }
                binder = service
                try { service.linkToDeath(death, 0) }
                catch (_: RemoteException) { deathObserved.set(true); fault() }
                connected.countDown()
            }
        }
        override fun onServiceDisconnected(name: ComponentName?) { fault() }
        override fun onBindingDied(name: ComponentName?) { fault() }
        override fun onNullBinding(name: ComponentName?) { fault() }
    }
    fun connect() {
        check(Looper.myLooper() != Looper.getMainLooper())
        synchronized(lock) {
            check(!retiring.get() && !bound)
            try {
                bound = context.bindService(Intent(context, NativeEngineHost::class.java), connection, Context.BIND_AUTO_CREATE)
            } catch (_: Exception) { throw EngineFault("Engine binding failed") }
            if (!bound) throw EngineFault("Engine binding refused")
        }
        if (!connected.await(12, TimeUnit.SECONDS) || binder == null || faulted || retiring.get())
            throw EngineFault("Engine binding unavailable")
    }
    private fun call(code: Int, data: Bundle = Bundle(), timeoutSeconds: Long = 8L): String? {
        check(Looper.myLooper() != Looper.getMainLooper())
        val target = binder ?: throw EngineFault("Engine not bound")
        if (faulted || retiring.get()) throw EngineFault("Engine unavailable")
        check(pending == null)
        val next = Pending(sequence.incrementAndGet())
        pending = next
        try {
            val request = Message.obtain(null, code).apply { arg1 = next.id; replyTo = replies; this.data = data }
            try { Messenger(target).send(request) } catch (_: RemoteException) { throw EngineFault("Engine IPC failed") }
            if (!next.done.await(timeoutSeconds, TimeUnit.SECONDS)) throw EngineFault("Engine command timed out")
            if (faulted || retiring.get() || !next.ok) throw EngineFault("Engine command failed")
            return next.value
        } catch (_: InterruptedException) {
            Thread.currentThread().interrupt()
            throw EngineFault("Engine command interrupted")
        } finally { pending = null }
    }
    fun transports(settings: BridgeSettings, previous: String?): Map<String,Int> {
        val value = call(EngineProtocol.TRANSPORTS, Bundle().apply {
            putString("mode", settings.mode); putStringArrayList("lines", ArrayList(settings.lines)); putString("previous", previous)
        }, 30L) ?: throw EngineFault("Missing transport result")
        if (value.isEmpty()) return emptyMap()
        return value.lines().associate {
            val parts = it.split('=', limit = 2)
            require(parts.size == 2 && parts[0] in setOf(BridgePolicy.OBFS4, BridgePolicy.WEBTUNNEL, BridgePolicy.SNOWFLAKE))
            parts[0] to requireNotNull(parts[1].toIntOrNull()?.takeIf { p -> p in 1..65535 })
        }
    }
    fun startTor(config: String) { call(EngineProtocol.START_TOR, Bundle().apply { putString("config", config) }, 15L) }
    fun getInfo(key: String): String? = call(EngineProtocol.GET_INFO, Bundle().apply { putString("key", key) })
    fun setConf(key: String, value: String) = setConf(listOf("$key $value"))
    fun setConf(values: List<String>) { call(EngineProtocol.SET_CONF, Bundle().apply { putStringArrayList("values", ArrayList(values)) }) }
    fun signal(value: String) { call(EngineProtocol.SIGNAL, Bundle().apply { putString("signal", value) }) }
    fun startTunnel(config: String, tun: ParcelFileDescriptor) {
        ParcelFileDescriptor.dup(tun.fileDescriptor).use { duplicate ->
            call(EngineProtocol.START_TUNNEL, Bundle().apply { putString("config", config); putParcelable("tun", duplicate) })
        }
    }
    fun stopTunnel() { call(EngineProtocol.STOP_TUNNEL) }
    fun tunnelRunning(): Boolean = call(EngineProtocol.TUNNEL_RUNNING) == "true"
    fun tunnelStats(): SessionTraffic? {
        val fields = call(EngineProtocol.TUNNEL_STATS, timeoutSeconds = 2L)?.split(',') ?: return null
        if (fields.size != 2) return null
        val sent = fields[0].toLongOrNull() ?: return null
        val received = fields[1].toLongOrNull() ?: return null
        return if (sent >= 0 && received >= 0) SessionTraffic(sent, received) else null
    }
    /** No new commands after retirement; keep the old Binder reference until its death is proven. */
    fun retire() {
        synchronized(lock) {
            retiring.set(true)
            pending?.done?.countDown()
            connected.countDown()
            binder?.takeIf { it.isBinderAlive }?.let {
                runCatching { Messenger(it).send(Message.obtain(null, EngineProtocol.TERMINATE).apply { replyTo = replies }) }
            }
            if (bound) {
                try { context.unbindService(connection); bound = false }
                catch (_: IllegalArgumentException) {
                    // Do not assume retirement if the binding cannot be released.
                }
            }
        }
    }
    fun awaitRetirement(timeoutMillis: Long): Boolean {
        val deadline = android.os.SystemClock.elapsedRealtime() + timeoutMillis
        while (!retirementConfirmed && android.os.SystemClock.elapsedRealtime() < deadline) {
            try { Thread.sleep(50) } catch (_: InterruptedException) { Thread.currentThread().interrupt(); return retirementConfirmed }
        }
        return retirementConfirmed
    }
}
