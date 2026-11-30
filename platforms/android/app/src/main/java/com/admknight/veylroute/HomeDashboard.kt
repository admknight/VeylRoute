package com.admknight.veylroute

import android.os.SystemClock
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.delay
import java.util.Locale

@Composable internal fun HomeDashboard(status: SessionStatus, method: String, routing: String, countries: String,
    canConnect: Boolean, disabledReason: String?, connect: () -> Unit, stop: () -> Unit, newCircuit: () -> Unit,
    navigate: (Page) -> Unit, windowHeight: Dp) {
    var now by remember { mutableLongStateOf(SystemClock.elapsedRealtime()) }
    LaunchedEffect(status.active) { while (status.active) { now = SystemClock.elapsedRealtime(); delay(1000) } }
    val start = SessionState.sessionStarted.value
    val elapsed = if (status.active && start > 0L) ((now - start).coerceAtLeast(0L) / 1000L) else 0L
    val title = when(status.phase) {
        Phase.IDLE -> "Disconnected"; Phase.STARTING -> "Connecting"; Phase.TEST_ROUTING -> "Tor connection ready"
        Phase.BLOCKED -> "Connection interrupted"; Phase.STOPPING -> "Disconnecting"; Phase.ERROR -> "Connection failed"
    }
    val control = when(status.phase) {
        Phase.STARTING -> "Cancel"; Phase.STOPPING -> "Stopping"; Phase.BLOCKED -> "Stop VPN"
        Phase.TEST_ROUTING -> "Disconnect"; else -> if (BuildConfig.QUALIFIED_RELEASE || BuildConfig.PUBLIC_DISTRIBUTION) "Connect" else "Connect (test)"
    }
    BoxWithConstraints(Modifier.fillMaxWidth()) {
    val powerSize = AdaptiveLayoutPolicy.powerSize(maxWidth.value, windowHeight.value).dp
    val split = AdaptiveLayoutPolicy.splitDashboard(maxWidth.value, LocalDensity.current.fontScale)
    val connection: @Composable () -> Unit = {
    Column(Modifier.fillMaxWidth().testTag("home_connection"), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(title, fontWeight = FontWeight.Bold, style = MaterialTheme.typography.headlineSmall, textAlign=TextAlign.Center)
        Text(if (status.active) String.format(Locale.ROOT,"%02d:%02d:%02d",elapsed/3600,(elapsed/60)%60,elapsed%60) else if (canConnect) "Tap Connect to get started" else "Check your settings",color=MaterialTheme.colorScheme.onSurfaceVariant)
        val recovering = status.phase == Phase.BLOCKED &&
            (status.detail.contains("Retiring old engine") || status.detail.startsWith("Engine stopped. Preparing safe reconnection"))
        ConnectionPowerRing(status.phase, recovering, powerSize) {
        Button(onClick = if (status.active) stop else connect,
            enabled = if (status.active) status.phase != Phase.STOPPING else canConnect,
            modifier = Modifier.size(powerSize - 12.dp).testTag("home_power").semantics { contentDescription = control }, shape = CircleShape, contentPadding=PaddingValues(0.dp)) {
            val color = LocalContentColor.current
            Canvas(Modifier.size(powerSize * .44f)) {
                val w = size.minDimension
                drawArc(color,startAngle=-55f,sweepAngle=290f,useCenter=false,topLeft=Offset(w*.14f,w*.14f),size=Size(w*.72f,w*.72f),style=Stroke(w*.065f,cap=StrokeCap.Round))
                drawLine(color,Offset(w*.5f,w*.04f),Offset(w*.5f,w*.5f),w*.065f,StrokeCap.Round)
            }
        }
        }
        Text(control, fontWeight=FontWeight.SemiBold,style=MaterialTheme.typography.titleMedium)
        Text(when (status.phase) {
            Phase.IDLE -> "VeylRoute Nexus is not connected. Your device uses its normal network settings."
            Phase.STARTING -> "Finding a Tor connection. Routed apps cannot connect yet."
            Phase.TEST_ROUTING -> "Tor reports a working circuit. See diagnostics for verification."
            Phase.BLOCKED -> status.detail
            Phase.STOPPING -> "Closing your connection."
            Phase.ERROR -> "Could not start the connection. Open diagnostics for help."
        }, color=MaterialTheme.colorScheme.onSurfaceVariant, textAlign=TextAlign.Center,style=MaterialTheme.typography.bodySmall)
        if (status.phase == Phase.STARTING) {
            LinearProgressIndicator(progress={status.progress.coerceIn(0,100)/100f},modifier=Modifier.fillMaxWidth())
            Text("Connecting: ${status.progress}%",style=MaterialTheme.typography.labelMedium)
        }
        if (!status.active && disabledReason != null) Text(disabledReason,color=MaterialTheme.colorScheme.error)
    }
    }
    val details: @Composable () -> Unit = {
    Column(Modifier.fillMaxWidth().testTag("home_details"), verticalArrangement = Arrangement.spacedBy(10.dp)) {
    SettingsLink("Connection method", if(status.active) SessionState.sessionTransports.value else method) { navigate(Page.BRIDGES) }
    SettingsLink("Exit location", if(status.active) SessionState.sessionExits.value else countries) { navigate(Page.EXITS) }
    SettingsLink("Routing",routing) { navigate(Page.APPS) }
    ElevatedCard(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(16.dp),verticalArrangement=Arrangement.spacedBy(6.dp)) {
            Text("Tor SOCKS exit IP", style=MaterialTheme.typography.labelLarge,color=MaterialTheme.colorScheme.onSurfaceVariant)
            Text(if(status.active) SessionState.exitIp.value else "Not connected",style=MaterialTheme.typography.titleLarge,fontWeight=FontWeight.Bold)
            Text(SessionState.probe.value,style=MaterialTheme.typography.bodySmall)
            OutlinedButton(onClick=newCircuit,enabled=status.phase==Phase.TEST_ROUTING,modifier=Modifier.fillMaxWidth()) { Text("Request new circuit") }
        }
    }
    SessionTrafficCard(status.active, SessionState.traffic.value)
    SettingsLink("Privacy and diagnostics", "DNS / IPv6 containment and recovery require independent qualification.") { navigate(Page.HEALTH) }
    }
    }
    if (split) {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(20.dp)) {
            Column(Modifier.weight(1f)) { connection() }
            Column(Modifier.weight(1f)) { details() }
        }
    } else {
        // BoxWithConstraints measures its children as a stack. Give compact mode one vertical child.
        Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(20.dp)) {
            connection()
            details()
        }
    }
    }
    if (!BuildConfig.QUALIFIED_RELEASE) Text(if (BuildConfig.PUBLIC_DISTRIBUTION) "Device privacy and recovery not independently verified. Do not rely on this app for sensitive activity. Tor does not support every kind of network traffic." else "Test build only. Do not rely on it for privacy. Tor does not support every kind of network traffic.",style=MaterialTheme.typography.bodySmall,color=MaterialTheme.colorScheme.onSurfaceVariant)
}

@Composable internal fun ActivityLog(events: List<String>, copy: () -> Unit) {
    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Text("Activity",fontWeight=FontWeight.SemiBold,modifier=Modifier.weight(1f))
            TextButton(onClick=copy,enabled=events.isNotEmpty(),modifier=Modifier.weight(1f)) { Text("Copy log") }
        }
        if (events.isEmpty()) Text("No activity yet.",style=MaterialTheme.typography.bodySmall)
        else events.forEachIndexed { index, event ->
            if (index > 0) HorizontalDivider()
            Text(event, color=MaterialTheme.colorScheme.onSurfaceVariant, style=MaterialTheme.typography.bodySmall)
        }
    }
}
