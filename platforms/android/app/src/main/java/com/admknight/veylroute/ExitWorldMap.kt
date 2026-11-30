package com.admknight.veylroute

import android.content.Context
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathFillType
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray

private fun loadWorldMap(context: Context): List<ExitMapPolygon> {
    val json = JSONArray(context.assets.open("locations/world-110m.json").bufferedReader().use { it.readText() })
    check(json.length() == 177)
    return buildList {
        for (i in 0 until json.length()) {
            val feature = json.getJSONArray(i)
            val code = feature.getString(0)
            val polygons = feature.getJSONArray(1)
            for (j in 0 until polygons.length()) {
                val polygon = polygons.getJSONArray(j)
                val rings = (0 until polygon.length()).map { r ->
                    val ring = polygon.getJSONArray(r)
                    check(ring.length() >= 4)
                    (0 until ring.length()).map { v ->
                        val point = ring.getJSONArray(v)
                        ExitMapPoint(point.getDouble(0).toFloat(),point.getDouble(1).toFloat())
                    }
                }
                check(rings.isNotEmpty())
                add(ExitMapPolygon(code,rings))
            }
        }
    }
}

/**
 * Fixed map colours, never taken from the theme or wallpaper, so the three states stay
 * distinct for everyone: they differ in lightness as well as hue, and "no exits" is striped.
 */
internal class MapPalette(dark: Boolean) {
    val ocean = Color(if (dark) 0xFF08111B else 0xFFE6F1FA)
    val land = Color(if (dark) 0xFF343E4B else 0xFF8E99A5)
    val available = Color(if (dark) 0xFF237A52 else 0xFF7ED6A8)
    val unavailable = Color(if (dark) 0xFF141920 else 0xFFF7F8FA)
    val stripe = Color(if (dark) 0xFF6B7684 else 0xFF8C96A1)
    val selected = Color(if (dark) 0xFF9AD8FF else 0xFF0A3F99)
    val border = Color(if (dark) 0xFF08111B else 0xFFFFFFFF)
    val focus = Color(0xFFFFC857)
}

private fun androidx.compose.ui.graphics.drawscope.DrawScope.stripes(path: Path, color: Color, gap: Float) {
    val b = path.getBounds()
    clipPath(path) {
        var x = b.left - b.height
        while (x < b.right) {
            drawLine(color, Offset(x, b.bottom), Offset(x + b.height, b.top), strokeWidth = gap / 4f)
            x += gap
        }
    }
}

@Composable private fun MapLegend(color: Color, label: String, striped: Color? = null) {
    Row(horizontalArrangement=Arrangement.spacedBy(6.dp), verticalAlignment=Alignment.CenterVertically) {
        Canvas(Modifier.size(14.dp).clip(MaterialTheme.shapes.extraSmall)) {
            drawRect(color)
            if (striped != null) stripes(Path().apply { addRect(Rect(Offset.Zero, size)) }, striped, size.width / 2.5f)
        }
        Text(label, style=MaterialTheme.typography.bodySmall)
    }
}

/** Offline map is a view of the existing country-selection model, never the actual circuit path. */
@OptIn(ExperimentalLayoutApi::class)
@Composable internal fun ExitWorldMap(countries: Map<String,String>, selected: Set<String>,
    freshCounts: Map<String,Int>?, active: Boolean, onSelection: (String,Boolean) -> Unit) {
    val context = LocalContext.current.applicationContext
    val polygons by produceState<List<ExitMapPolygon>?>(null,context) {
        value = withContext(Dispatchers.IO) { runCatching { loadWorldMap(context) }.getOrDefault(emptyList()) }
    }
    var focus by remember { mutableStateOf<String?>(null) }
    var viewport by remember { mutableStateOf(ExitMapViewport.centered()) }
    val currentViewport by rememberUpdatedState(viewport)
    val scheme=MaterialTheme.colorScheme
    val palette=MapPalette(scheme.background.luminance() < 0.5f)
    val land=palette.land
    val available=palette.available
    val unavailable=palette.unavailable
    val ocean=palette.ocean
    val selectedColor=palette.selected
    val border=palette.border
    Column(Modifier.fillMaxWidth(),verticalArrangement=Arrangement.spacedBy(8.dp)) {
        val shapes=polygons
        if (shapes == null) {
            LinearProgressIndicator(Modifier.fillMaxWidth())
        } else if (shapes.isEmpty()) {
            Text("Offline map unavailable. Use the country list.",color=scheme.error)
        } else {
            Box(Modifier.fillMaxWidth().aspectRatio(2f).clip(MaterialTheme.shapes.large)) {
                Canvas(Modifier.fillMaxSize().clipToBounds().background(ocean)
                    .testTag("exit_world_map")
                    .semantics { contentDescription = "Offline world map. Drag to move, pinch to zoom, tap a country to inspect it. The searchable list provides accessible country selection." }
                    .pointerInput(shapes) {
                        detectTransformGestures { centroid, pan, gestureZoom, _ ->
                            if (size.width > 0 && size.height > 0) {
                                var next = currentViewport
                                if (gestureZoom != 1f) next = next.zoomed(gestureZoom, centroid.x/size.width, centroid.y/size.height)
                                next = next.panned(pan.x/size.width, pan.y/size.height)
                                viewport = next
                            }
                        }
                    }
                    .pointerInput(shapes,countries) {
                        detectTapGestures { tap ->
                            if (size.width > 0 && size.height > 0) {
                                val point=currentViewport.unproject(tap.x/size.width,tap.y/size.height)
                                focus=ExitMapGeometry.hit(shapes,point,countries.keys)
                            }
                        }
                    }) {
                    for (polygon in shapes) {
                        val path=Path().apply {
                            fillType=PathFillType.EvenOdd
                            for (ring in polygon.rings) {
                                if(ring.isEmpty()) continue
                                val first=viewport.project(ring.first())
                                moveTo(first.lon*size.width,first.lat*size.height)
                                for (point in ring.drop(1)) {
                                    val xy=viewport.project(point)
                                    lineTo(xy.lon*size.width,xy.lat*size.height)
                                }
                                close()
                            }
                        }
                        val color=when {
                            polygon.iso in selected -> selectedColor
                            polygon.iso !in countries -> land
                            freshCounts == null -> land
                            (freshCounts[polygon.iso] ?: 0) > 0 -> available
                            else -> unavailable
                        }
                        drawPath(path,color)
                        if (color == unavailable) stripes(path, palette.stripe, 5.dp.toPx())
                        drawPath(path,if(polygon.iso==focus) palette.focus else border,
                            style=Stroke(width=if(polygon.iso==focus) 2.5.dp.toPx() else 0.5.dp.toPx()))
                    }
                }
                Row(Modifier.align(Alignment.BottomEnd).padding(6.dp), horizontalArrangement=Arrangement.spacedBy(4.dp)) {
                    FilledTonalIconButton(onClick={ viewport=viewport.zoomed(1.6f) }, enabled=viewport.zoom<ExitMapViewport.MAX_ZOOM, modifier=Modifier.size(40.dp)) { Text("+", style=MaterialTheme.typography.titleMedium) }
                    FilledTonalIconButton(onClick={ viewport=viewport.zoomed(1/1.6f) }, enabled=viewport.zoom>ExitMapViewport.MIN_ZOOM, modifier=Modifier.size(40.dp)) { Text("\u2212", style=MaterialTheme.typography.titleMedium) }
                    if (viewport.zoom > ExitMapViewport.MIN_ZOOM) FilledTonalIconButton(onClick={ viewport=ExitMapViewport.centered() }, modifier=Modifier.size(40.dp)) { Text("\u21BA", style=MaterialTheme.typography.titleMedium) }
                }
            }
            FlowRow(horizontalArrangement=Arrangement.spacedBy(14.dp), verticalArrangement=Arrangement.spacedBy(4.dp)) {
                MapLegend(selectedColor,"Selected")
                if(freshCounts!=null) { MapLegend(available,"Has exits"); MapLegend(unavailable,"No exits listed", palette.stripe) }
            }
            val code=focus
            if(code!=null) {
                val name=countries[code] ?: code
                val count=freshCounts?.let { it[code] ?: 0 }
                Row(Modifier.fillMaxWidth(), verticalAlignment=Alignment.CenterVertically, horizontalArrangement=Arrangement.spacedBy(12.dp)) {
                    Column(Modifier.weight(1f)) {
                        Text("$name ($code)",modifier=Modifier.testTag("map_country"),style=MaterialTheme.typography.titleSmall)
                        Text(if(count==null) "Exit availability not checked" else "$count listed exits",style=MaterialTheme.typography.bodySmall,color=scheme.onSurfaceVariant)
                    }
                    Button(enabled=!active && (code in selected || count!=0),onClick={onSelection(code,code !in selected)},
                        modifier=Modifier.testTag("map_selection")) {
                        Text(if(code in selected) "Remove" else "Select", maxLines=1)
                    }
                }
            }
        }
    }
}
