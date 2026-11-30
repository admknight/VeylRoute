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
import androidx.compose.ui.graphics.Color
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

@Composable private fun MapLegend(color: Color, label: String) {
    Row(horizontalArrangement=Arrangement.spacedBy(6.dp), verticalAlignment=Alignment.CenterVertically) {
        Box(Modifier.size(12.dp).background(color, MaterialTheme.shapes.extraSmall))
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
    val land=scheme.surfaceContainerHighest
    val available=scheme.secondaryContainer
    val unavailable=scheme.surfaceContainerLow
    val ocean=scheme.surfaceContainerLowest
    val selectedColor=scheme.primary
    val border=scheme.outlineVariant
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
                        drawPath(path,if(polygon.iso==focus) selectedColor else border,
                            style=Stroke(width=if(polygon.iso==focus) 2.dp.toPx() else 0.5.dp.toPx()))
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
                if(freshCounts!=null) { MapLegend(available,"Has exits"); MapLegend(unavailable,"No exits listed") }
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
