package com.admknight.veylroute

import android.content.Context
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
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
    Row(horizontalArrangement=Arrangement.spacedBy(8.dp), modifier=Modifier.fillMaxWidth()) {
        Box(Modifier.size(16.dp).background(color, MaterialTheme.shapes.extraSmall))
        Text(label, modifier=Modifier.weight(1f), style=MaterialTheme.typography.bodySmall)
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
    var focusPoint by remember { mutableStateOf(ExitMapPoint(0f,0f)) }
    var viewport by remember { mutableStateOf(ExitMapViewport.centered()) }
    val scheme=MaterialTheme.colorScheme
    val land=scheme.surfaceContainerHighest
    val available=scheme.secondaryContainer
    val unavailable=scheme.surfaceContainerLow
    val ocean=scheme.surface
    val selectedColor=scheme.primary
    val border=scheme.outline
    Card(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(12.dp),verticalArrangement=Arrangement.spacedBy(8.dp)) {
            Text("World map",style=MaterialTheme.typography.titleMedium)
            Text("Configured exit-country selection, not the actual Tor circuit or device location.",style=MaterialTheme.typography.bodySmall)
            val shapes=polygons
            if (shapes == null) {
                LinearProgressIndicator(Modifier.fillMaxWidth())
                Text("Loading offline map…")
            } else if (shapes.isEmpty()) {
                Text("Offline map unavailable. Use the country list.",color=scheme.error)
            } else {
                Canvas(Modifier.fillMaxWidth().aspectRatio(2f).clipToBounds().background(ocean)
                    .testTag("exit_world_map")
                    .semantics { contentDescription = "Offline world map. Tap a country to inspect it. The searchable list provides accessible country selection." }
                    .pointerInput(shapes,viewport,countries) {
                        detectTapGestures { tap ->
                            if (size.width > 0 && size.height > 0) {
                                val point=viewport.unproject(tap.x/size.width,tap.y/size.height)
                                focus=ExitMapGeometry.hit(shapes,point,countries.keys)
                                if(focus!=null) focusPoint=point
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
                            style=Stroke(width=if(polygon.iso==focus) 2.dp.toPx() else 0.55.dp.toPx()))
                    }
                }
                FlowRow(horizontalArrangement=Arrangement.spacedBy(4.dp)) {
                    TextButton(enabled=viewport.zoom<4,onClick={ viewport=ExitMapViewport.centered(if(focus!=null) focusPoint else viewport.center,viewport.zoom+1) }) { Text("Zoom in") }
                    TextButton(enabled=viewport.zoom>1,onClick={ viewport=ExitMapViewport.centered(viewport.center,viewport.zoom-1) }) { Text("Zoom out") }
                    TextButton(enabled=viewport.zoom!=1,onClick={ viewport=ExitMapViewport.centered() }) { Text("Reset map") }
                }
                MapLegend(selectedColor,"Selected for next connection")
                if(freshCounts!=null) {
                    MapLegend(available,"Exit relays listed in fresh snapshot")
                    MapLegend(unavailable,"No listed exits in fresh snapshot")
                } else MapLegend(land,"Exit availability unknown")
                val code=focus
                if(code==null) Text("Tap a country to inspect or select it.")
                else {
                    val name=countries[code] ?: code
                    val count=freshCounts?.let { it[code] ?: 0 }
                    Text("$name ($code)",modifier=Modifier.testTag("map_country"),style=MaterialTheme.typography.titleSmall)
                    Text(if(count==null) "Availability unknown" else "$count listed exits",style=MaterialTheme.typography.bodySmall)
                    Button(enabled=!active && (code in selected || count!=0),onClick={onSelection(code,code !in selected)},
                        modifier=Modifier.fillMaxWidth().testTag("map_selection")) {
                        Text(if(code in selected) "Remove $name" else "Select $name")
                    }
                }
                if(active) Text("Disconnect to edit the selection.",style=MaterialTheme.typography.bodySmall)
                Text("Made with Natural Earth · generalized de facto boundaries. Small territories remain available in the list. Relay counts do not guarantee connectivity.",
                    style=MaterialTheme.typography.bodySmall,color=scheme.onSurfaceVariant)
            }
        }
    }
}
