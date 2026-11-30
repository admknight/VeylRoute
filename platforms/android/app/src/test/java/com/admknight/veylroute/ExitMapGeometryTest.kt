package com.admknight.veylroute

import org.junit.Assert.*
import org.junit.Test

class ExitMapGeometryTest {
    private fun ring(left: Float,bottom: Float,right: Float,top: Float) = listOf(
        ExitMapPoint(left,bottom),ExitMapPoint(right,bottom),ExitMapPoint(right,top),
        ExitMapPoint(left,top),ExitMapPoint(left,bottom))
    @Test fun countryHitRespectsHolesAndIsoEligibility() {
        val shapes=listOf(ExitMapPolygon("US",listOf(ring(-120f,20f,-80f,50f),ring(-101f,31f,-99f,33f))),
            ExitMapPolygon("",listOf(ring(0f,0f,20f,20f))))
        assertEquals("US",ExitMapGeometry.hit(shapes,ExitMapPoint(-110f,40f),setOf("US")))
        assertNull(ExitMapGeometry.hit(shapes,ExitMapPoint(-100f,32f),setOf("US")))
        assertNull(ExitMapGeometry.hit(shapes,ExitMapPoint(-110f,40f),setOf("DE")))
        assertNull(ExitMapGeometry.hit(shapes,ExitMapPoint(10f,10f),setOf("US")))
    }
    @Test fun projectionAndZoomRemainReversibleAndBounded() {
        val point=ExitMapPoint(-100f,40f)
        for (scale in 1..4) {
            val view=ExitMapViewport.centered(point,scale)
            val projected=view.project(point)
            val actual=view.unproject(projected.lon,projected.lat)
            assertEquals(point.lon,actual.lon,0.001f)
            assertEquals(point.lat,actual.lat,0.001f)
            assertTrue(projected.lon in 0f..1f && projected.lat in 0f..1f)
        }
        val edge=ExitMapViewport.centered(ExitMapPoint(179f,89f),4)
        assertEquals(180f,edge.unproject(1f,0f).lon,0.001f)
        assertEquals(90f,edge.unproject(1f,0f).lat,0.001f)
        assertEquals(ExitMapPoint(0f,0f),ExitMapViewport.centered(point).center)
    }
    @Test fun pinchAndDragStayBoundedAndKeepFocalPoint() {
        val start=ExitMapViewport.centered()
        val zoomed=start.zoomed(3f,0.25f,0.3f)
        val before=start.unproject(0.25f,0.3f); val after=zoomed.unproject(0.25f,0.3f)
        assertEquals(before.lon,after.lon,0.01f); assertEquals(before.lat,after.lat,0.01f)
        assertEquals(ExitMapViewport.MAX_ZOOM,start.zoomed(100f).zoom,0.001f)
        assertEquals(ExitMapViewport.MIN_ZOOM,zoomed.zoomed(0.01f).zoom,0.001f)
        val dragged=zoomed.panned(-10f,10f)
        assertTrue(dragged.unproject(1f,1f).lon <= 180.001f && dragged.unproject(1f,1f).lat >= -90.001f)
        val right=ExitMapViewport.centered(ExitMapPoint(0f,0f),2).panned(-0.1f,0f)
        assertTrue(right.center.lon > 0f)
    }
    @Test fun exitProbeDisplayDistinguishesConfirmedFromUnverified() {
        val valid=ExitResult("147.90.235.227",true)
        val invalid=ExitResult("192.0.2.10",false)
        assertEquals(valid.ip,ExitProbeDisplay.ip(valid))
        assertEquals("Not confirmed",ExitProbeDisplay.ip(invalid))
        assertTrue(ExitProbeDisplay.summary(valid,true,"192.0.2.1").contains("Previous IP"))
        assertFalse(ExitProbeDisplay.summary(invalid,true,"192.0.2.1").contains("Previous IP"))
        assertTrue(ExitProbeDisplay.summary(valid,false,"Not checked").contains("SOCKS path only"))
    }
}
