package com.admknight.veylroute

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp

private val Navy = Color(0xFF091625)
private val PanelColor = Color(0xFF142539)
private val Cyan = Color(0xFF38C7D5)
private val Muted = Color(0xFFB4C1CE)
private enum class Page(val title: String) { HOME("Home"), EXITS("Exits"), APPS("Apps"), BRIDGES("Bridges"), SETTINGS("Settings"), UPDATES("Updates"), ABOUT("About") }

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent { VeylRouteScreen() }
    }
}

@Composable
private fun VeylRouteScreen() {
    var page by remember { mutableStateOf(Page.HOME) }
    val scheme = darkColorScheme(primary = Cyan, background = Navy, surface = PanelColor, onBackground = Color.White, onSurface = Color.White)
    MaterialTheme(colorScheme = scheme) {
        Column(Modifier.fillMaxSize().background(Navy)) {
            Row(Modifier.fillMaxWidth().padding(18.dp), verticalAlignment = Alignment.CenterVertically) {
                Image(painterResource(R.drawable.veylroute_mark), "VeylRoute logo", Modifier.size(40.dp))
                Spacer(Modifier.width(12.dp))
                Column {
                    Text("VeylRoute", fontWeight = FontWeight.Bold, style = MaterialTheme.typography.titleLarge)
                    Text("Android development foundation", color = Muted, style = MaterialTheme.typography.labelMedium)
                }
            }
            Row(Modifier.fillMaxWidth().padding(horizontal = 10.dp), horizontalArrangement = Arrangement.spacedBy(3.dp)) {
                listOf(Page.HOME, Page.EXITS, Page.APPS, Page.BRIDGES).forEach { item ->
                    TextButton(onClick = { page = item }, modifier = Modifier.weight(1f)) {
                        Text(item.title, color = if (page == item) Cyan else Muted)
                    }
                }
            }
            Column(Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(18.dp)) {
                Text(page.title, style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.Bold)
                Spacer(Modifier.height(16.dp))
                when(page) {
                    Page.HOME -> {
                        InfoCard("Connection status", RoutingPolicy.stateLabel(RoutingPolicy.ENGINE_AVAILABLE))
                        Spacer(Modifier.height(16.dp))
                        Button(onClick = {}, enabled = RoutingPolicy.canConnect(false, false, false), modifier = Modifier.fillMaxWidth()) { Text("Connect") }
                        Text("Connection is disabled: no verified Android Tor/TUN forwarding engine is installed.", color = Muted)
                        Spacer(Modifier.height(12.dp))
                        InfoCard("Protection", "VPN not active. Internet traffic is not routed by VeylRoute.")
                    }
                    Page.EXITS -> InfoCard("Tor exit countries", "Country selection will become available after Tor bootstrap and circuit-control validation.")
                    Page.APPS -> InfoCard("Per-app routing", "Android VpnService per-app allow/block policy is planned. No app is being intercepted or bypassed by this build.")
                    Page.BRIDGES -> InfoCard("obfs4 bridges", "Bridge configuration is unavailable until the transport engine and protected secret storage are integrated.")
                    Page.SETTINGS -> {
                        InfoCard("Privacy", "No VPN, DNS, firewall or device routing changes can be made by this developer build.")
                        Spacer(Modifier.height(12.dp))
                        InfoCard("Distribution", "GitHub and Play build flavors are separate, as in ScopeGrid.")
                    }
                    Page.UPDATES -> InfoCard("Application updates", "Update installation is disabled. Verified per-channel APK updates are scheduled for the next integration stage.")
                    Page.ABOUT -> {
                        InfoCard("VeylRoute for Android", "Version 0.1.0-dev | Adam Knight (@admknight)")
                        Spacer(Modifier.height(12.dp))
                        InfoCard("Licensing", "VeylRoute project: MIT. No third-party VPN or Tor binaries bundled.")
                    }
                }
            }
            Row(Modifier.fillMaxWidth().padding(10.dp), horizontalArrangement = Arrangement.SpaceEvenly) {
                listOf(Page.HOME, Page.SETTINGS, Page.UPDATES, Page.ABOUT).forEach { item ->
                    TextButton(onClick = { page = item }) { Text(item.title, color = if (page == item) Cyan else Muted) }
                }
            }
        }
    }
}

@Composable
private fun InfoCard(title: String, value: String) {
    Surface(shape = RoundedCornerShape(18.dp), color = PanelColor, modifier = Modifier.fillMaxWidth()) {
        Column(Modifier.padding(18.dp)) {
            Text(title, color = Cyan, fontWeight = FontWeight.SemiBold)
            Spacer(Modifier.height(8.dp))
            Text(value, color = Color.White)
        }
    }
}
