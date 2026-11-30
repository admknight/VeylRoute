package com.admknight.veylroute

import android.os.Build
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp

/** Original native Compose Material 3 implementation; no platform View theme bridge is needed. */
internal val VeylShapes = Shapes(
    extraSmall = RoundedCornerShape(8.dp), small = RoundedCornerShape(14.dp),
    medium = RoundedCornerShape(18.dp), large = RoundedCornerShape(24.dp),
    extraLarge = RoundedCornerShape(32.dp)
)

@Composable internal fun veylColorScheme(appearance: Appearance, wallpaper: Boolean): ColorScheme {
    val dark = VeylThemePolicy.dark(appearance, isSystemInDarkTheme())
    val context = LocalContext.current
    // Observe configuration changes (including system color and night-mode changes).
    LocalConfiguration.current
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S && VeylThemePolicy.useWallpaper(Build.VERSION.SDK_INT, wallpaper)) {
        return if (dark) dynamicDarkColorScheme(context) else dynamicLightColorScheme(context)
    }
    val b = if (dark) VeylThemePolicy.dark else VeylThemePolicy.light
    val base = if (dark) darkColorScheme() else lightColorScheme()
    return base.copy(
        primary=Color(b.primary), onPrimary=Color(b.onPrimary),
        primaryContainer=Color(b.primaryContainer), onPrimaryContainer=Color(b.onPrimaryContainer),
        secondary=Color(b.secondary), onSecondary=Color(b.onSecondary),
        secondaryContainer=Color(b.secondaryContainer), onSecondaryContainer=Color(b.onSecondaryContainer),
        tertiary=Color(b.tertiary), onTertiary=Color(b.onTertiary),
        tertiaryContainer=Color(b.tertiaryContainer), onTertiaryContainer=Color(b.onTertiaryContainer),
        background=Color(b.background), onBackground=Color(b.onBackground),
        surface=Color(b.surface), onSurface=Color(b.onSurface),
        surfaceVariant=Color(b.surfaceVariant), onSurfaceVariant=Color(b.onSurfaceVariant),
        outline=Color(b.outline), outlineVariant=Color(b.outlineVariant),
        surfaceContainerLowest=Color(b.containerLowest), surfaceContainerLow=Color(b.containerLow),
        surfaceContainer=Color(b.container), surfaceContainerHigh=Color(b.containerHigh),
        surfaceContainerHighest=Color(b.containerHighest), surfaceDim=Color(b.surfaceDim),
        surfaceBright=Color(b.surfaceBright), inverseSurface=Color(b.inverseSurface),
        inverseOnSurface=Color(b.inverseOnSurface), inversePrimary=Color(b.inversePrimary),
        surfaceTint=Color(b.primary)
    )
}

@Composable internal fun AppearanceScreen(appearance: Appearance, wallpaper: Boolean,
    onAppearance: (Appearance) -> Unit, onWallpaper: (Boolean) -> Unit) {
    Text("Theme", style = MaterialTheme.typography.titleMedium)
    Spacer(Modifier.height(8.dp))
    Card(Modifier.fillMaxWidth(), colors=CardDefaults.cardColors(containerColor=MaterialTheme.colorScheme.surfaceContainerLow)) {
        Column(Modifier.selectableGroup()) {
            Appearance.entries.forEachIndexed { index, mode ->
                if (index > 0) HorizontalDivider(Modifier.padding(horizontal=16.dp))
                Row(Modifier.fillMaxWidth().heightIn(min=56.dp)
                    .selectable(selected=appearance==mode, role=Role.RadioButton, onClick={onAppearance(mode)})
                    .padding(horizontal=16.dp, vertical=12.dp), verticalAlignment=Alignment.CenterVertically) {
                    RadioButton(selected=appearance==mode, onClick=null)
                    Spacer(Modifier.width(12.dp))
                    Text(mode.title, modifier=Modifier.weight(1f), style=MaterialTheme.typography.bodyLarge)
                }
            }
        }
    }
    Spacer(Modifier.height(20.dp))
    Text("Colors", style = MaterialTheme.typography.titleMedium)
    Spacer(Modifier.height(8.dp))
    val supported=VeylThemePolicy.supportsWallpaper(Build.VERSION.SDK_INT)
    Card(Modifier.fillMaxWidth(), colors=CardDefaults.cardColors(containerColor=MaterialTheme.colorScheme.surfaceContainerLow)) {
        Row(Modifier.fillMaxWidth().heightIn(min=64.dp)
            .toggleable(value=supported && wallpaper, enabled=supported, role=Role.Switch, onValueChange=onWallpaper)
            .padding(16.dp), verticalAlignment=Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text("Match your wallpaper", style=MaterialTheme.typography.bodyLarge)
                Text(if (supported) "Use your Android system colors instead of VeylRoute Nexus signature palette." else "Wallpaper colors require Android 12 or newer. VeylRoute Nexus colors are used on this phone.",
                    style=MaterialTheme.typography.bodyMedium, color=MaterialTheme.colorScheme.onSurfaceVariant)
            }
            Spacer(Modifier.width(12.dp))
            Switch(checked=supported && wallpaper, onCheckedChange=null, enabled=supported)
        }
    }
    Spacer(Modifier.height(16.dp))
    Text("Changing the appearance does not change your connection or privacy settings.",
        color=MaterialTheme.colorScheme.onSurfaceVariant, style=MaterialTheme.typography.bodyMedium)
}
