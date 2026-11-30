package com.admknight.veylroute

internal data class ExitMapPoint(val lon: Float, val lat: Float)
internal data class ExitMapPolygon(val iso: String, val rings: List<List<ExitMapPoint>>) {
    private val points = rings.flatten()
    private val west = points.minOf { it.lon }
    private val east = points.maxOf { it.lon }
    private val south = points.minOf { it.lat }
    private val north = points.maxOf { it.lat }
    fun contains(p: ExitMapPoint): Boolean {
        if (p.lon < west || p.lon > east || p.lat < south || p.lat > north) return false
        var inside = false
        for (ring in rings) {
            var previous = ring.last()
            for (current in ring) {
                if ((current.lat > p.lat) != (previous.lat > p.lat) &&
                    p.lon < (previous.lon - current.lon) * (p.lat - current.lat) /
                    (previous.lat - current.lat) + current.lon) inside = !inside
                previous = current
            }
        }
        return inside
    }
}

/** A normalized equirectangular viewport, never an IP-geolocation lookup. */
internal data class ExitMapViewport private constructor(val center: ExitMapPoint, val zoom: Int) {
    private val width = 360f / zoom
    private val height = 180f / zoom
    private val left = center.lon - width / 2f
    private val top = center.lat + height / 2f
    fun project(p: ExitMapPoint): ExitMapPoint = ExitMapPoint((p.lon-left)/width, (top-p.lat)/height)
    fun unproject(x: Float, y: Float): ExitMapPoint = ExitMapPoint(left+x*width, top-y*height)
    companion object {
        fun centered(point: ExitMapPoint = ExitMapPoint(0f,0f), scale: Int = 1): ExitMapViewport {
            val zoom = scale.coerceIn(1,4)
            val halfWidth = 180f / zoom
            val halfHeight = 90f / zoom
            return ExitMapViewport(ExitMapPoint(point.lon.coerceIn(-180f+halfWidth,180f-halfWidth),
                point.lat.coerceIn(-90f+halfHeight,90f-halfHeight)), zoom)
        }
    }
}

internal object ExitMapGeometry {
    fun hit(polygons: List<ExitMapPolygon>, point: ExitMapPoint, known: Set<String>): String? =
        polygons.asReversed().firstOrNull { it.iso in known && it.contains(point) }?.iso
}
