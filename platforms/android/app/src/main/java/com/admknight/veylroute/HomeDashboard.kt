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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.luminance
import androidx.compose.foundation.background
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.delay
import java.util.Locale

@Composable internal fun HomeDashboard(status: SessionStatus, method: String, routing: String, countries: String,
    canConnect: Boolean, disabledReason: String?, connect: () -> Unit, stop: () -> Unit, newCircuit: () -> Unit,
    navigate: (Page) -> Unit, windowHeight: Dp, locationDetail: String = "Exit country \u00b7 tap to change",
    fixSettings: (() -> Unit)? = null) {
    var now by remember { mutableLongStateOf(SystemClock.elapsedRealtime()) }
    LaunchedEffect(status.active) { while (status.active) { now = SystemClock.elapsedRealtime(); delay(1000) } }
    val start = SessionState.sessionStarted.value
    val elapsed = if (status.active && start > 0L) ((now - start).coerceAtLeast(0L) / 1000L) else 0L
    val clock = String.format(Locale.ROOT,"%02d:%02d:%02d",elapsed/3600,(elapsed/60)%60,elapsed%60)
    val dark = MaterialTheme.colorScheme.background.luminance() < 0.5f
    val stateColor = Color(StateColors.argb(StateColors.state(status.phase), dark))
    val label = when(status.phase) {
        Phase.IDLE -> "UNPROTECTED"; Phase.STARTING -> "CONNECTING \u00b7 ${status.progress.coerceIn(0,100)}%"
        Phase.TEST_ROUTING -> "CONNECTED"; Phase.BLOCKED -> "INTERRUPTED"; Phase.STOPPING -> "DISCONNECTING"; Phase.ERROR -> "NOT CONNECTED"
    }
    val headline = when(status.phase) {
        Phase.IDLE -> "Your connection is not private"; Phase.STARTING -> "Reaching the Tor network"
        Phase.TEST_ROUTING -> "Connected through Tor"; Phase.BLOCKED -> "Connection interrupted"
        Phase.STOPPING -> "Disconnecting"; Phase.ERROR -> "Could not connect"
    }
    val subline = when(status.phase) {
        Phase.IDLE -> if (canConnect) "Apps use your normal internet. Tap to connect through Tor." else (disabledReason ?: "Check your settings")
        Phase.STARTING -> "Internet stays blocked until Tor is ready, so nothing leaks while connecting."
        Phase.TEST_ROUTING -> "Connected for $clock"
        Phase.BLOCKED -> status.detail
        Phase.STOPPING -> "Closing your connection."
        Phase.ERROR -> "Open Diagnostics for help, then try again."
    }
    val control = when(status.phase) {
        Phase.STARTING -> "Cancel"; Phase.STOPPING -> "Stopping"; Phase.BLOCKED -> "Stop VPN"
        Phase.TEST_ROUTING -> "Disconnect"; else -> if (BuildConfig.QUALIFIED_RELEASE || BuildConfig.PUBLIC_DISTRIBUTION) "Connect" else "Connect (test)"
    }
    BoxWithConstraints(Modifier.fillMaxWidth()) {
    val powerSize = AdaptiveLayoutPolicy.powerSize(maxWidth.value, windowHeight.value).dp
    val split = AdaptiveLayoutPolicy.splitDashboard(maxWidth.value, LocalDensity.current.fontScale)
    val connection: @Composable () -> Unit = {
    Column(Modifier.fillMaxWidth().padding(top = 8.dp).testTag("home_connection"), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Text(label, color = stateColor, fontWeight = FontWeight.Bold, style = MaterialTheme.typography.labelLarge, letterSpacing = 1.4.sp)
        Text(headline, fontWeight = FontWeight.Bold, style = MaterialTheme.typography.headlineSmall, textAlign = TextAlign.Center)
        if (status.phase == Phase.IDLE && !canConnect && fixSettings != null) {
            // Unsaved settings block connecting: take the user straight to the page that needs saving.
            FilledTonalButton(onClick = fixSettings, modifier = Modifier.testTag("home_fix_settings")) {
                Text(subline, textAlign = TextAlign.Center, style = MaterialTheme.typography.bodyMedium)
            }
        } else Text(subline, color = MaterialTheme.colorScheme.onSurfaceVariant, textAlign = TextAlign.Center, style = MaterialTheme.typography.bodyMedium)
        if (status.phase == Phase.STARTING) ConnectionTimeline(SessionState.bootstrapStep.value, stateColor)
        Spacer(Modifier.height(14.dp))
        val recovering = status.phase == Phase.BLOCKED &&
            (status.detail.contains("Retiring old engine") || status.detail.startsWith("Engine stopped. Preparing safe reconnection"))
        ConnectionPowerRing(status.phase, recovering, powerSize, stateColor) {
            Button(onClick = if (status.active) stop else connect,
                enabled = if (status.active) status.phase != Phase.STOPPING else canConnect,
                colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.surfaceContainerHigh, contentColor = stateColor),
                modifier = Modifier.size(powerSize - 18.dp).testTag("home_power").semantics { contentDescription = control }, shape = CircleShape, contentPadding = PaddingValues(0.dp)) {
                Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    val color = LocalContentColor.current
                    Canvas(Modifier.size(powerSize * .26f)) {
                        val w = size.minDimension
                        drawArc(color,startAngle=-55f,sweepAngle=290f,useCenter=false,topLeft=Offset(w*.12f,w*.12f),size=Size(w*.76f,w*.76f),style=Stroke(w*.09f,cap=StrokeCap.Round))
                        drawLine(color,Offset(w*.5f,w*.02f),Offset(w*.5f,w*.5f),w*.09f,StrokeCap.Round)
                    }
                    Text(control, color = MaterialTheme.colorScheme.onSurface, fontWeight = FontWeight.SemiBold, style = MaterialTheme.typography.titleMedium)
                }
            }
        }
    }
    }
    val details: @Composable () -> Unit = {
    Column(Modifier.fillMaxWidth().testTag("home_details"), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Surface(onClick = { navigate(Page.EXITS) }, modifier = Modifier.fillMaxWidth().testTag("link_Exit location"), shape = MaterialTheme.shapes.large,
            color = MaterialTheme.colorScheme.surfaceContainerLow) {
            ListRowContent(if (status.active) SessionState.sessionExits.value else countries, locationDetail) {
                Box(Modifier.size(38.dp).background(MaterialTheme.colorScheme.surfaceContainerHighest, MaterialTheme.shapes.small), contentAlignment = Alignment.Center) {
                    val globe = MaterialTheme.colorScheme.primary
                    Canvas(Modifier.size(20.dp)) {
                        val u = size.minDimension / 24f; val s = Stroke(1.9f*u)
                        drawCircle(globe, 9*u, Offset(12*u,12*u), style = s)
                        drawLine(globe, Offset(3*u,12*u), Offset(21*u,12*u), s.width)
                        drawOval(globe, Offset(8*u,3*u), Size(8*u,18*u), style = s)
                    }
                }
            }
        }
        if (status.phase == Phase.TEST_ROUTING) {
            Surface(Modifier.fillMaxWidth(), shape = MaterialTheme.shapes.large, color = MaterialTheme.colorScheme.surfaceContainerLow) {
                Row(Modifier.padding(horizontal = 16.dp, vertical = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text("Your Tor IP", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        Text(SessionState.exitIp.value, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                        when (SessionState.torVerified.value) {
                            true -> Text("\u2713 Verified by check.torproject.org", style = MaterialTheme.typography.bodySmall, fontWeight = FontWeight.SemiBold,
                                color = Color(StateColors.argb(StateColors.State.CONNECTED, dark)), modifier = Modifier.testTag("home_tor_verified"))
                            false -> Text("! Not confirmed as Tor \u00b7 see Diagnostics", style = MaterialTheme.typography.bodySmall, fontWeight = FontWeight.SemiBold,
                                color = Color(StateColors.argb(StateColors.State.CONNECTING, dark)))
                            null -> Text("Checking with check.torproject.org\u2026", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                        SessionState.traffic.value?.let { Text("\u2191 ${readableBytes(it.sent)}  \u2193 ${readableBytes(it.received)}", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant) }
                    }
                    FilledTonalButton(onClick = newCircuit) { Text("New circuit") }
                }
            }
        }
        if (status.phase == Phase.ERROR || (status.phase == Phase.BLOCKED && !status.active)) {
            FilledTonalButton(onClick = { navigate(Page.BRIDGES) }, modifier = Modifier.fillMaxWidth()) { Text("Can\u2019t connect? Get fresh bridges") }
        }
        TextButton(onClick = { navigate(Page.BRIDGES) }, modifier = Modifier.fillMaxWidth()) {
            Text(if (status.active) SessionState.sessionTransports.value else method, color = MaterialTheme.colorScheme.onSurfaceVariant,
                style = MaterialTheme.typography.bodySmall, textAlign = TextAlign.Center)
        }
        SettingsLink("Privacy and diagnostics", "Leak checks, connection log and Always-on VPN") { navigate(Page.HEALTH) }
    }
    }
    if (split) {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(20.dp), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) { connection() }
            Column(Modifier.weight(1f)) { details() }
        }
    } else {
        // BoxWithConstraints measures its children as a stack. Give compact mode one vertical child.
        Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(22.dp)) {
            connection()
            details()
        }
    }
    }
    if (!BuildConfig.QUALIFIED_RELEASE) Text(if (BuildConfig.PUBLIC_DISTRIBUTION) "Privacy not independently verified on devices. Tor doesn\u2019t carry every kind of traffic." else "Test build only. Do not rely on it for privacy.",
        style=MaterialTheme.typography.labelSmall,color=MaterialTheme.colorScheme.onSurfaceVariant, textAlign = TextAlign.Center, modifier = Modifier.fillMaxWidth())
}

/** Three-step progress shown while connecting, so a slow bootstrap never looks frozen. */
@Composable internal fun ConnectionTimeline(current: BootstrapTimeline.Step?, color: Color) {
    val steps = BootstrapTimeline.Step.entries
    val index = current?.ordinal ?: steps.size
    Column(Modifier.padding(top = 6.dp).testTag("home_timeline"), verticalArrangement = Arrangement.spacedBy(4.dp)) {
        steps.forEachIndexed { i, step ->
            val done = i < index; val now = i == index
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Box(Modifier.size(10.dp).background(if (done || now) color else MaterialTheme.colorScheme.outlineVariant, CircleShape))
                Text((if (done) "\u2713 " else "") + step.label, style = MaterialTheme.typography.bodySmall,
                    fontWeight = if (now) FontWeight.SemiBold else FontWeight.Normal,
                    color = if (now) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
    }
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
