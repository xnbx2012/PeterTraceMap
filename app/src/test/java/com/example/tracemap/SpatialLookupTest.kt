package com.example.tracemap

import com.example.tracemap.domain.service.SpatialPointMatcher
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class SpatialLookupTest {

    @Test
    fun pointInPolygon_withHole_detectsCorrectly() {
        val outer = floatArrayOf(
            0f, 0f,
            10f, 0f,
            10f, 10f,
            0f, 10f,
            0f, 0f
        )
        val hole = floatArrayOf(
            3f, 3f,
            7f, 3f,
            7f, 7f,
            3f, 7f,
            3f, 3f
        )
        val entry = SpatialPointMatcher.ItemEntry(
            data = "BOX",
            minX = 0f, minY = 0f, maxX = 10f, maxY = 10f,
            polygons = listOf(listOf(outer, hole))
        )
        val matcher = SpatialPointMatcher(listOf(entry), cellSize = 5.0)
        assertEquals("BOX", matcher.findContaining(1f, 1f))
        assertNull(matcher.findContaining(5f, 5f)) // inside hole
        assertNull(matcher.findContaining(12f, 5f)) // outside
    }
}
