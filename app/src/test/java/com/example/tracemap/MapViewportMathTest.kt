package com.example.tracemap

import com.example.tracemap.presentation.map.renderer.MapProjection
import com.example.tracemap.presentation.map.renderer.MapViewportMath
import com.example.tracemap.presentation.map.renderer.ViewportState
import org.junit.Assert.assertEquals
import org.junit.Test

class MapViewportMathTest {

    @Test
    fun projection_roundTrip_isAccurate() {
        val lon = 110.299
        val lat = 25.274 // Guilin
        val wx = MapProjection.lonToWorldX(lon)
        val wy = MapProjection.latToWorldY(lat)
        assertEquals(lon, MapProjection.worldXToLon(wx), 0.001)
        assertEquals(lat, MapProjection.worldYToLat(wy), 0.001)
    }

    @Test
    fun pinchZoom_keepsWorldPointUnderCentroidFixed() {
        val cw = 1080f
        val ch = 2200f
        val start = ViewportState(scale = 2.0f, offsetX = 120f, offsetY = -180f)
        val centroidX = 760f
        val centroidY = 640f

        val (wxBefore, wyBefore) = MapViewportMath.screenToWorld(centroidX, centroidY, start, cw, ch)
        val after = MapViewportMath.applyPinchAndPan(
            current = start,
            canvasWidth = cw,
            canvasHeight = ch,
            centroidX = centroidX,
            centroidY = centroidY,
            panX = 0f,
            panY = 0f,
            zoomFactor = 1.85f
        )
        val (wxAfter, wyAfter) = MapViewportMath.screenToWorld(centroidX, centroidY, after, cw, ch)

        assertEquals(wxBefore, wxAfter, 0.01f)
        assertEquals(wyBefore, wyAfter, 0.01f)
    }

    @Test
    fun pinchZoom_withPan_shiftsCorrectly() {
        val cw = 1080f
        val ch = 1920f
        val start = ViewportState(scale = 1.5f, offsetX = 0f, offsetY = 0f)
        val after = MapViewportMath.applyPinchAndPan(
            current = start,
            canvasWidth = cw,
            canvasHeight = ch,
            centroidX = 300f,
            centroidY = 400f,
            panX = 50f,
            panY = -30f,
            zoomFactor = 1.0f
        )
        assertEquals(50f, after.offsetX, 0.01f)
        assertEquals(-30f, after.offsetY, 0.01f)
    }

    @Test
    fun highZoom_keepsWorldPointFixedAndAllowsCountyFill() {
        val cw = 1080f
        val ch = 2200f
        // Verify MAX_SCALE supports deep county zoom
        assertEquals(true, MapViewportMath.MAX_SCALE >= 200f)

        val start = ViewportState(scale = 120f, offsetX = -400f, offsetY = 600f)
        val cx = 540f
        val cy = 1100f
        val (wxBefore, wyBefore) = MapViewportMath.screenToWorld(cx, cy, start, cw, ch)
        val after = MapViewportMath.applyPinchAndPan(
            current = start,
            canvasWidth = cw,
            canvasHeight = ch,
            centroidX = cx,
            centroidY = cy,
            panX = 0f,
            panY = 0f,
            zoomFactor = 220f / 120f
        )
        val (wxAfter, wyAfter) = MapViewportMath.screenToWorld(cx, cy, after, cw, ch)
        assertEquals(220f, after.scale, 0.01f)
        assertEquals(wxBefore, wxAfter, 0.01f)
        assertEquals(wyBefore, wyAfter, 0.01f)

        // Small county box (~8x8 world units) should focus past 25x
        val focused = MapViewportMath.computeFocusState(
            minWX = 500f, minWY = 400f, maxWX = 508f, maxWY = 408f,
            canvasWidth = cw, canvasHeight = ch
        )
        assertEquals(true, focused.scale > 25f)
    }
}
