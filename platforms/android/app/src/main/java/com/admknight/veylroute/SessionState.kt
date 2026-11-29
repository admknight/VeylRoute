package com.admknight.veylroute

import android.os.Handler
import android.os.Looper
import androidx.compose.runtime.mutableStateOf

enum class Phase { IDLE, STARTING, TEST_ROUTING, BLOCKED, STOPPING, ERROR }
data class SessionStatus(val phase: Phase = Phase.IDLE, val detail: String = "No VPN is active.", val progress: Int = 0) {
    val active: Boolean get() = phase in setOf(Phase.STARTING, Phase.TEST_ROUTING, Phase.BLOCKED, Phase.STOPPING)
}
object SessionState {
    val status = mutableStateOf(SessionStatus())
    val events = mutableStateOf(listOf<String>())
    val exitIp = mutableStateOf("Not checked")
    val beforeCircuit = mutableStateOf("Not checked")
    val probe = mutableStateOf("Not checked")
    val sessionExits = mutableStateOf("Automatic")
    private val handler = Handler(Looper.getMainLooper())
    fun resetDiagnostics(countries: Set<String>) { handler.post {
        exitIp.value = "Not checked"; beforeCircuit.value = "Not checked"; probe.value = "Not checked"
        sessionExits.value = countries.sorted().joinToString(", ").ifBlank { "Automatic" }
    } }
    fun invalidateExit() { handler.post {
        exitIp.value = "Not checked"; beforeCircuit.value = "Not checked"
        probe.value = "Routing interrupted; exit must be checked again."
    } }
    fun markCircuit() { handler.post { beforeCircuit.value = exitIp.value } }
    fun probeMessage(message: String) { handler.post { probe.value = message } }
    fun probeResult(result: ExitResult, afterCircuit: Boolean) { handler.post {
        exitIp.value = result.ip
        probe.value = (if (result.isTor) "Tor check reports Tor exit." else "Tor check did not recognize this exit.") +
            (if (afterCircuit && beforeCircuit.value != "Not checked") " Previous IP: ${beforeCircuit.value}; current IP: ${result.ip}." else "") +
            " This checks the SOCKS path only, not device DNS or VPN leakage."
    } }
    fun publish(next: SessionStatus) {
        handler.post {
            if (status.value != next) {
                status.value = next
                // Progress still updates, but consecutive identical activity entries add no information.
                if (events.value.firstOrNull() != next.detail) events.value = (listOf(next.detail) + events.value).take(40)
            }
        }
    }
}
