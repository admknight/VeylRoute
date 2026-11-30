package com.admknight.veylroute

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.key
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.Dp
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp

internal enum class RootTab(val title: String) { HOME("Home"), LOCATIONS("Locations"), PRIVACY("Privacy"), SETTINGS("Settings") }
internal enum class Page(val title: String, val tab: RootTab) {
    HOME("Home", RootTab.HOME), EXITS("Locations", RootTab.LOCATIONS), PRIVACY("Privacy", RootTab.PRIVACY),
    SETTINGS("Settings", RootTab.SETTINGS), APPS("App routing", RootTab.PRIVACY), NETWORK("DNS & website rules", RootTab.PRIVACY),
    BRIDGES("Connection methods", RootTab.SETTINGS), HEALTH("Diagnostics", RootTab.SETTINGS),
    UPDATES("Updates", RootTab.SETTINGS), ABOUT("About", RootTab.SETTINGS), HELP("Setup guide", RootTab.SETTINGS),
    PROFILES("Connection profiles", RootTab.SETTINGS), APPEARANCE("Appearance", RootTab.SETTINGS);
    fun parent(): Page = root(tab)
    companion object { fun root(tab: RootTab): Page = when(tab) {
        RootTab.HOME -> HOME; RootTab.LOCATIONS -> EXITS; RootTab.PRIVACY -> PRIVACY; RootTab.SETTINGS -> SETTINGS
    } }
}

@Composable internal fun VeylHeader(page: Page, onBack: (() -> Unit)?) {
    Row(Modifier.fillMaxWidth().padding(horizontal = 18.dp, vertical = 12.dp), verticalAlignment = Alignment.CenterVertically) {
        if (onBack != null) TextButton(onClick = onBack, modifier = Modifier.testTag("page_back")) { Text("Back") }
        else Image(painterResource(R.drawable.veylroute_mark), "VeylRoute Nexus logo", Modifier.size(40.dp))
        Spacer(Modifier.width(10.dp))
        Column(Modifier.weight(1f)) {
            Text(if (onBack != null) page.title else "VeylRoute Nexus", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
            if (onBack == null) Text("Version ${BuildConfig.VERSION_NAME}", color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.labelMedium)
        }

    }
}

@Composable internal fun VeylNavigation(page: Page, navigate: (Page) -> Unit) {
    NavigationBar(containerColor = MaterialTheme.colorScheme.surfaceContainer, tonalElevation = 0.dp, windowInsets = WindowInsets(0,0,0,0)) {
        RootTab.entries.forEach { tab ->
            NavigationBarItem(selected = page.tab == tab, onClick = { navigate(Page.root(tab)) },
                icon = { NavIcon(tab) }, label = { Text(tab.title, maxLines = 2) }, alwaysShowLabel = true, modifier = Modifier.testTag("nav_${tab.name}"))
        }
    }
}

/** Reflows from bottom navigation to a side rail; all pages remain scrollable. */
@Composable internal fun AdaptiveShell(page: Page, navigate: (Page) -> Unit, onBack: (() -> Unit)?,
    content: @Composable (listHeight: Dp, windowHeight: Dp) -> Unit) {
    BackHandler(enabled = onBack != null) { onBack?.invoke() }
    val scroll = key(page) { rememberScrollState() }
    val density = LocalDensity.current
    val fontScale = density.fontScale
    val keyboardVisible = WindowInsets.ime.getBottom(density) > 0
    BoxWithConstraints(Modifier.fillMaxSize()) {
        val rail = AdaptiveLayoutPolicy.useRail(maxWidth.value, maxHeight.value, fontScale)
        val padding = AdaptiveLayoutPolicy.pagePadding(maxWidth.value).dp
        val listHeight = AdaptiveLayoutPolicy.listHeight(maxHeight.value).dp
        val windowHeight = maxHeight
        val scrollHeader = keyboardVisible || maxHeight < 440.dp || (fontScale >= 1.5f && maxHeight < 560.dp)
        Row(Modifier.fillMaxSize()) {
            if (rail) {
                NavigationRail(containerColor = MaterialTheme.colorScheme.surfaceContainer,
                    windowInsets = WindowInsets(0,0,0,0)) {
                    RootTab.entries.forEach { tab ->
                        NavigationRailItem(selected = page.tab == tab, onClick = { navigate(Page.root(tab)) },
                            icon = { NavIcon(tab) }, label = { Text(tab.title, maxLines = 2) }, alwaysShowLabel = true, modifier = Modifier.testTag("nav_${tab.name}"))
                    }
                }
            }
            Column(Modifier.weight(1f).fillMaxHeight()) {
                if (!scrollHeader) VeylHeader(page, onBack)
                Box(Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.TopCenter) {
                    Column(Modifier.widthIn(max = AdaptiveLayoutPolicy.contentMaxWidth(page == Page.HOME).dp)
                        .fillMaxWidth().fillMaxHeight().verticalScroll(scroll).padding(horizontal = padding, vertical = 12.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        if (scrollHeader) VeylHeader(page, onBack)
                        content(listHeight, windowHeight)
                    }
                }
                if (!rail && !keyboardVisible) {
                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                    VeylNavigation(page, navigate)
                }
            }
        }
    }
}

@Composable private fun NavIcon(tab: RootTab) {
    val color = LocalContentColor.current
    Canvas(Modifier.size(23.dp)) {
        val u = size.minDimension / 24f
        fun o(x: Float,y: Float) = Offset(x*u,y*u)
        val stroke = Stroke(width = 1.8f*u)
        when(tab) {
            RootTab.HOME -> {
                val p = Path().apply { moveTo(3*u,11*u); lineTo(12*u,3*u); lineTo(21*u,11*u); lineTo(19*u,11*u); lineTo(19*u,21*u); lineTo(5*u,21*u); lineTo(5*u,11*u); close() }
                drawPath(p,color,style=stroke)
            }
            RootTab.LOCATIONS -> {
                drawCircle(color, radius=9*u,center=o(12f,12f),style=stroke)
                drawLine(color,o(3f,12f),o(21f,12f),stroke.width)
                drawOval(color, topLeft=o(8f,3f),size=androidx.compose.ui.geometry.Size(8*u,18*u),style=stroke)
            }
            RootTab.PRIVACY -> {
                val p=Path().apply { moveTo(12*u,3*u); lineTo(21*u,7*u); lineTo(20*u,15*u); quadraticTo(18*u,20*u,12*u,22*u); quadraticTo(6*u,20*u,4*u,15*u); lineTo(3*u,7*u); close() }
                drawPath(p,color,style=stroke)
                drawLine(color,o(8f,12f),o(11f,15f),stroke.width); drawLine(color,o(11f,15f),o(16f,9f),stroke.width)
            }
            RootTab.SETTINGS -> {
                for (i in 0..2) { val y=5f+i*7f; drawLine(color,o(3f,y),o(21f,y),stroke.width); drawCircle(color,radius=2.5f*u,center=o(if(i==1) 8f else 16f,y)) }
            }
        }
    }
}

@Composable internal fun SettingsLink(title: String, detail: String, onClick: () -> Unit) {
    OutlinedCard(onClick = onClick, modifier = Modifier.fillMaxWidth().testTag("link_$title"), shape = MaterialTheme.shapes.large) {
        Row(Modifier.heightIn(min = 64.dp).padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text(title, fontWeight = FontWeight.SemiBold, style = MaterialTheme.typography.titleMedium)
                Text(detail, color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodySmall)
            }
            Text("›", style = MaterialTheme.typography.headlineSmall, color = MaterialTheme.colorScheme.primary)
        }
    }
}

@Composable internal fun DialogBody(message: String) {
    Column(Modifier.fillMaxWidth().heightIn(max = 320.dp).verticalScroll(rememberScrollState())) {
        Text(message)
    }
}
