package com.admknight.veylroute

import android.content.Context
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import android.net.NetworkRequest

/** Observe non-VPN internet-capable networks only. Never change routing or open sockets. */
class UnderlyingNetworkWatcher(context: Context, private val changed: (Set<Network>) -> Unit) : AutoCloseable {
    private val cm = context.getSystemService(ConnectivityManager::class.java)
    private val lock = Any()
    private var running = false
    private var networks = emptySet<Network>()
    private fun eligible(c: NetworkCapabilities?): Boolean = c?.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET) == true && c.hasCapability(NetworkCapabilities.NET_CAPABILITY_NOT_VPN)
    private fun update(transform: (Set<Network>) -> Set<Network>) {
        synchronized(lock) {
            if (!running) return
            val next = transform(networks)
            if (next == networks) return
            networks = next
            changed(next)
        }
    }
    private val callback = object : ConnectivityManager.NetworkCallback() {
        override fun onAvailable(network: Network) { update { it + network } }
        override fun onLost(network: Network) { update { it - network } }
        override fun onCapabilitiesChanged(network: Network, capabilities: NetworkCapabilities) { update { if (eligible(capabilities)) it + network else it - network } }
    }
    fun start() {
        synchronized(lock) {
            check(!running)
            @Suppress("DEPRECATION")
            networks = cm.allNetworks.filter { eligible(cm.getNetworkCapabilities(it)) }.toSet()
            running = true
            try {
                cm.registerNetworkCallback(NetworkRequest.Builder().addCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET).addCapability(NetworkCapabilities.NET_CAPABILITY_NOT_VPN).build(), callback)
            } catch (e: Exception) { running = false; throw e }
            changed(networks)
        }
    }
    override fun close() {
        synchronized(lock) {
            if (!running) return
            running = false
            runCatching { cm.unregisterNetworkCallback(callback) }
            networks = emptySet()
        }
    }
}
