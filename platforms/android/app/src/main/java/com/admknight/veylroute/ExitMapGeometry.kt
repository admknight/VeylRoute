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
internal data class ExitMapViewport private constructor(val center: ExitMapPoint, val zoom: Float) {
    private val width = 360f / zoom
    private val height = 180f / zoom
    private val left = center.lon - width / 2f
    private val top = center.lat + height / 2f
    fun project(p: ExitMapPoint): ExitMapPoint = ExitMapPoint((p.lon-left)/width, (top-p.lat)/height)
    fun unproject(x: Float, y: Float): ExitMapPoint = ExitMapPoint(left+x*width, top-y*height)
    /** Move by a drag expressed as a fraction of the view (positive x = finger moved right). */
    fun panned(dx: Float, dy: Float): ExitMapViewport =
        centered(ExitMapPoint(center.lon - dx*width, center.lat + dy*height), zoom)
    /** Pinch around a focal point (view fractions), keeping that point under the fingers. */
    fun zoomed(factor: Float, focalX: Float = 0.5f, focalY: Float = 0.5f): ExitMapViewport {
        val anchor = unproject(focalX, focalY)
        val next = (zoom*factor).coerceIn(MIN_ZOOM, MAX_ZOOM)
        val w = 360f/next; val h = 180f/next
        return centered(ExitMapPoint(anchor.lon - (focalX-0.5f)*w, anchor.lat + (focalY-0.5f)*h), next)
    }
    companion object {
        const val MIN_ZOOM = 1f
        const val MAX_ZOOM = 8f
        fun centered(point: ExitMapPoint = ExitMapPoint(0f,0f), scale: Int = 1): ExitMapViewport =
            centered(point, scale.coerceIn(1,4).toFloat())
        fun centered(point: ExitMapPoint, scale: Float): ExitMapViewport {
            val zoom = if (scale.isNaN()) MIN_ZOOM else scale.coerceIn(MIN_ZOOM, MAX_ZOOM)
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
