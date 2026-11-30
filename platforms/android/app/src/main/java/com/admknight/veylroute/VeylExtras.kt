package com.admknight.veylroute

import android.animation.ValueAnimator
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import java.util.Locale
import kotlin.math.cos
import kotlin.math.sin

internal const val HAPTICS_PREF = "ui_haptics_enabled"

@Composable
internal fun ConnectionPowerRing(phase: Phase, activeRecovery: Boolean, buttonSize: Dp,
    stateColor: androidx.compose.ui.graphics.Color? = null, content: @Composable () -> Unit) {
    val color = stateColor ?: if (phase == Phase.BLOCKED || phase == Phase.ERROR) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.primary
    val moving = (phase == Phase.STARTING || activeRecovery) && ValueAnimator.areAnimatorsEnabled()
    val target = when (phase) {
        Phase.TEST_ROUTING -> .85f
        Phase.STARTING, Phase.BLOCKED -> .65f
        else -> .22f
    }
    val alpha by animateFloatAsState(target, animationSpec = tween(if (ValueAnimator.areAnimatorsEnabled()) 350 else 0), label = "connection ring")
    Box(Modifier.size(buttonSize), contentAlignment = Alignment.Center) {
        if (moving) CircularProgressIndicator(modifier = Modifier.fillMaxSize(), color = color, strokeWidth = 3.dp)
        else Canvas(Modifier.fillMaxSize()) {
            val width = 3.dp.toPx()
            drawCircle(color.copy(alpha = alpha), radius = (size.minDimension - width) / 2f, style = Stroke(width))
        }
        content()
    }
}

internal fun readableBytes(n: Long): String {
    val units = listOf("B", "KiB", "MiB", "GiB", "TiB", "PiB", "EiB")
    var value = n.toDouble()
    var unit = 0
    while (value >= 1024.0 && unit < units.lastIndex) { value /= 1024.0; unit++ }
    return if (unit == 0) n.toString() + " B" else String.format(Locale.getDefault(), "%.1f %s", value, units[unit])
}

@Composable
internal fun SessionTrafficCard(active: Boolean, sample: SessionTraffic?) {
    if (!active) return
    ElevatedCard(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Text("Session traffic", style = MaterialTheme.typography.titleMedium)
            Text("Sent: " + (sample?.let { readableBytes(it.sent) } ?: "Waiting for sample"))
            Text("Received: " + (sample?.let { readableBytes(it.received) } ?: "Waiting for sample"))
            Text("Approximate sampled tunnel bytes. Excludes bypassed traffic and may miss data during a restart. Not a privacy or speed test.",
                style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

private val privacyTips = listOf(
    "Start with Automatic bridges. You do not need to know bridge details to try the built-in method.",
    "Use system-wide routing without exceptions if you want all eligible apps included. Bypassed apps use normal networking.",
    "Do not share private bridge lines or private profile contents. Portable settings omit private bridge details by default.",
    "A new circuit can change your route, but does not guarantee a different IP or close existing streams.",
    "A Tor exit check is not a complete leak test. Review diagnostics and Android VPN lockdown settings."
)

@OptIn(ExperimentalLayoutApi::class)
@Composable internal fun PrivacyTips() {
    var index by remember { mutableIntStateOf(0) }
    Card(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text("Privacy tip", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
            Text(privacyTips[index])
            FlowRow(Modifier.fillMaxWidth(), horizontalArrangement=Arrangement.SpaceBetween, verticalArrangement=Arrangement.spacedBy(4.dp)) {
                Text((index + 1).toString() + " / " + privacyTips.size, color = MaterialTheme.colorScheme.onSurfaceVariant)
                TextButton(onClick = { index = (index + 1) % privacyTips.size }) { Text("Another tip") }
            }
        }
    }
}

/** Offline artwork: fictional nodes, never real traffic, routes, IPs or active VPN settings. */
@Composable internal fun NexusDialog(onClose: () -> Unit) {
    var selected by remember { mutableIntStateOf(0) }
    val rotation by animateFloatAsState(
        targetValue = selected * 30f,
        animationSpec = tween(if (ValueAnimator.areAnimatorsEnabled()) 450 else 0),
        label = "Nexus orbit"
    )
    val scheme = MaterialTheme.colorScheme
    AlertDialog(
        onDismissRequest = onClose,
        title = { Text("VeylRoute Nexus") },
        text = {
            Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState()),
                horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Canvas(Modifier.fillMaxWidth().height(160.dp)) {
                    val r = size.minDimension * .40f
                    val c = center
                    for (fraction in listOf(.44f, .72f, 1f)) drawCircle(
                        scheme.primary.copy(alpha = .25f), radius = r * fraction, style = Stroke(1.5.dp.toPx()))
                    fun point(angle: Float, radius: Float): Offset {
                        val rad = Math.toRadians(angle.toDouble())
                        return Offset(c.x + cos(rad).toFloat() * radius, c.y + sin(rad).toFloat() * radius)
                    }
                    for (i in 0 until 12) {
                        val p = point(i * 30f + rotation, r)
                        val active = i % 3 == 0
                        drawLine(scheme.primary.copy(alpha = .22f), c, p, 1.dp.toPx())
                        drawCircle(if (active) scheme.primary else scheme.secondary, radius = (if (active) 4 else 2).dp.toPx(), center = p)
                    }
                    val hex = Path().apply {
                        for (i in 0 until 6) {
                            val p = point(30f + i * 60f, r * .40f)
                            if (i == 0) moveTo(p.x,p.y) else lineTo(p.x,p.y)
                        }
                        close()
                    }
                    drawPath(hex, scheme.primaryContainer)
                    drawPath(hex, scheme.primary, style = Stroke(2.dp.toPx()))
                    val v = r * .18f
                    drawLine(scheme.onPrimaryContainer, Offset(c.x-v,c.y-v), Offset(c.x,c.y+v), 3.dp.toPx(), cap = StrokeCap.Round)
                    drawLine(scheme.onPrimaryContainer, Offset(c.x,c.y+v), Offset(c.x+v,c.y-v), 3.dp.toPx(), cap = StrokeCap.Round)
                }
                Text("Privacy is a choice. Freedom is a right.", textAlign = TextAlign.Center, fontWeight = FontWeight.SemiBold)
                Text("You discovered the hidden network. Created by Adam Knight.", textAlign = TextAlign.Center)
                Text("Offline artwork only. It never reads or changes your connection.", style = MaterialTheme.typography.bodySmall,
                    textAlign = TextAlign.Center, color = scheme.onSurfaceVariant)
                OutlinedButton(onClick = { selected = (selected + 1) % 12 }, modifier = Modifier.fillMaxWidth()) { Text("Explore network") }
            }
        },
        confirmButton = { TextButton(onClick = onClose) { Text("Close") } }
    )
}
