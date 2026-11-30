package com.admknight.veylroute

import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp

private data class OnboardingPage(val title: String, val points: List<String>)

private val onboardingPages = listOf(
    OnboardingPage("Private by default", listOf(
        "VeylRoute sends your apps through the Tor network, run by volunteers worldwide.",
        "Websites see a Tor address instead of yours, and your network can’t see which sites you visit.",
        "It’s free and open source. No account, no tracking.")),
    OnboardingPage("What Tor can’t do", listOf(
        "If you sign in to a site, that site still knows it’s you.",
        "Calls, games and other UDP traffic can’t use Tor, so they won’t work while connected.",
        "Tor is slower than your normal connection. That’s the cost of privacy.")),
    OnboardingPage("Stay protected", listOf(
        "Turn on Android’s Always-on VPN and “Block connections without VPN” so nothing leaks if the app closes.",
        "If Tor is blocked on your network, use Get bridges in Connection methods.",
        "Tap the big button on Home to connect."))
)

/** Three short screens shown once. Opening Android VPN settings is the only action it takes. */
@Composable internal fun OnboardingScreen(openVpnSettings: () -> Unit, finish: () -> Unit) {
    var index by rememberSaveable { mutableIntStateOf(0) }
    val page = onboardingPages[index]
    val last = index == onboardingPages.lastIndex
    Column(Modifier.fillMaxSize().padding(24.dp).testTag("onboarding")) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Image(painterResource(R.drawable.veylroute_mark), null, Modifier.size(32.dp))
            Spacer(Modifier.width(10.dp))
            Text("VeylRoute", fontWeight = FontWeight.Bold, style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f))
            if (!last) TextButton(onClick = finish) { Text("Skip") }
        }
        Column(Modifier.weight(1f).fillMaxWidth().verticalScroll(rememberScrollState()).padding(top = 40.dp), verticalArrangement = Arrangement.spacedBy(18.dp)) {
            Text("${index + 1} of ${onboardingPages.size}", color = MaterialTheme.colorScheme.primary, style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.Bold)
            Text(page.title, style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.Bold)
            page.points.forEach { point ->
                Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    Text("•", color = MaterialTheme.colorScheme.primary, style = MaterialTheme.typography.titleMedium)
                    Text(point, style = MaterialTheme.typography.bodyLarge)
                }
            }
            if (last) OutlinedButton(onClick = openVpnSettings, modifier = Modifier.fillMaxWidth()) { Text("Open Android VPN settings") }
        }
        Row(Modifier.fillMaxWidth().padding(vertical = 12.dp), horizontalArrangement = Arrangement.Center) {
            onboardingPages.indices.forEach { i ->
                Surface(Modifier.padding(4.dp).size(if (i == index) 22.dp else 8.dp, 8.dp), shape = MaterialTheme.shapes.extraSmall,
                    color = if (i == index) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outlineVariant) {}
            }
        }
        Button(onClick = { if (last) finish() else index++ }, modifier = Modifier.fillMaxWidth().heightIn(min = 52.dp)) {
            Text(if (last) "Get started" else "Next", textAlign = TextAlign.Center)
        }
    }
}
