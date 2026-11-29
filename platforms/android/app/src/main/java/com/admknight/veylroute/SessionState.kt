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
    private val handler = Handler(Looper.getMainLooper())
    fun publish(next: SessionStatus) {
        handler.post {
            if (status.value != next) {
                status.value = next
                events.value = (listOf(next.detail) + events.value).take(40)
            }
        }
    }
}
