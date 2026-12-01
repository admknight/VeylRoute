package com.admknight.veylroute

import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import androidx.compose.runtime.mutableStateOf
import java.time.LocalTime
import java.time.format.DateTimeFormatter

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
    val sessionTransports = mutableStateOf("Not selected")
    val sessionStarted = mutableStateOf(0L)
    val network = mutableStateOf("Network state not checked")
    /** Android Always-on VPN and lockdown as last reported by the running service (null = unknown). */
    val alwaysOn = mutableStateOf<Boolean?>(null)
    val lockdown = mutableStateOf<Boolean?>(null)
    /** Current connection step for the Home timeline (null = done or not connecting). */
    internal val bootstrapStep = mutableStateOf<BootstrapTimeline.Step?>(null)
    internal fun bootstrap(step: BootstrapTimeline.Step?) { handler.post { if (bootstrapStep.value != step) bootstrapStep.value = step } }
    fun platformVpn(alwaysOnValue: Boolean, lockdownValue: Boolean) { handler.post { alwaysOn.value = alwaysOnValue; lockdown.value = lockdownValue } }
    internal val traffic = mutableStateOf<SessionTraffic?>(null)
    internal fun trafficSample(value: SessionTraffic) { handler.post { if (status.value.active) traffic.value = value } }
    private val handler = Handler(Looper.getMainLooper())
    private var lastDetail: String? = null
    private val clockFormat = DateTimeFormatter.ofPattern("HH:mm:ss")
    fun resetDiagnostics(countries: Set<String>) { handler.post {
        exitIp.value = "Not checked"; beforeCircuit.value = "Not checked"; probe.value = "Not checked"
        sessionExits.value = countries.sorted().joinToString(", ").ifBlank { "Automatic" }
        sessionTransports.value = "Preparing connection method"; network.value = "Checking underlying network"
        sessionStarted.value = 0L; traffic.value = null; lastDetail = null
    } }
    fun captureStarted() { handler.post { sessionStarted.value = SystemClock.elapsedRealtime() } }
    fun transports(text: String) { handler.post { sessionTransports.value = text } }
    fun network(text: String) { handler.post { network.value = text } }
    fun invalidateExit() { handler.post {
        exitIp.value = "Not checked"; beforeCircuit.value = "Not checked"
        probe.value = "Routing interrupted; exit must be checked again."
    } }
    fun markCircuit() { handler.post {
        beforeCircuit.value = if (exitIp.value in setOf("Not checked","Not confirmed")) "Not checked" else exitIp.value
        exitIp.value = "Not checked"
        probe.value = "New circuit requested; exit verification pending."
    } }
    fun probeMessage(message: String) { handler.post {
        exitIp.value = "Not checked"
        probe.value = message
    } }
    /** Result of the automatic check.torproject.org check for this connection (null = not checked yet). */
    val torVerified = mutableStateOf<Boolean?>(null)
    fun probeResult(result: ExitResult, afterCircuit: Boolean) { handler.post {
        torVerified.value = result.isTor
        exitIp.value = ExitProbeDisplay.ip(result)
        probe.value = ExitProbeDisplay.summary(result, afterCircuit, beforeCircuit.value)
    } }
    fun publish(next: SessionStatus) {
        handler.post {
            if (status.value != next) {
                status.value = next
                if (!next.active) { torVerified.value = null; traffic.value = null; sessionStarted.value = 0L; sessionTransports.value = "Not connected"; exitIp.value = "Not checked"; beforeCircuit.value = "Not checked"; probe.value = "No active routing session." }
                if (lastDetail != next.detail) {
                    val severity = if (next.phase in setOf(Phase.ERROR,Phase.BLOCKED)) "WARN" else "INFO"
                    events.value = (listOf("${LocalTime.now().format(clockFormat)} [$severity] ${next.detail}") + events.value).take(100)
                    lastDetail = next.detail
                }
            }
        }
    }
}
