package com.admknight.veylroute

/** Never infer a live or protected VPN session from UI state or stored preferences. */
object RoutingPolicy {
    const val ENGINE_AVAILABLE = false
    const val VPN_QUALIFIED = false
    const val UPDATES_ENABLED = false

    fun canConnect(engineAvailable: Boolean, consentGranted: Boolean, tunnelReady: Boolean): Boolean =
        engineAvailable && consentGranted && tunnelReady && VPN_QUALIFIED

    fun stateLabel(engineAvailable: Boolean): String = if (engineAvailable && VPN_QUALIFIED)
        "Disconnected" else "Routing unavailable — engine not qualified"

    fun appSelectionAvailable(): Boolean = false
}
