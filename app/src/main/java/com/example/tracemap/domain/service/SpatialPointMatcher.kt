package com.example.tracemap.domain.service

import kotlin.math.floor

/**
 * 纯 Kotlin 空间网格索引 + 射线法点选判定。
 * 供两处高性能复用：
 * 1. 相册 EXIF 经纬度离线反查所属区县（O(1) 网格检索，扫描数千张照片 < 1 秒）
 * 2. 地图点击快速命中最优行政区
 */
class SpatialPointMatcher<T>(
    private val items: List<ItemEntry<T>>,
    private val cellSize: Double = 1.0
) {
    data class ItemEntry<T>(
        val data: T,
        val minX: Float,
        val minY: Float,
        val maxX: Float,
        val maxY: Float,
        /** Each polygon is a list of rings; ring[0] is outer, ring[1..] are holes. Flat [x0,y0,x1,y1,...]. */
        val polygons: List<List<FloatArray>>
    )

    private val grid = HashMap<Long, MutableList<ItemEntry<T>>>()

    init {
        for (item in items) {
            val x0 = floor(item.minX / cellSize).toInt()
            val x1 = floor(item.maxX / cellSize).toInt()
            val y0 = floor(item.minY / cellSize).toInt()
            val y1 = floor(item.maxY / cellSize).toInt()
            // Guard against degenerate giant boxes
            if ((x1 - x0) > 100 || (y1 - y0) > 100) continue
            for (gx in x0..x1) {
                for (gy in y0..y1) {
                    val key = packKey(gx, gy)
                    grid.getOrPut(key) { ArrayList(4) }.add(item)
                }
            }
        }
    }

    fun findContaining(x: Float, y: Float): T? {
        val gx = floor(x / cellSize).toInt()
        val gy = floor(y / cellSize).toInt()
        val candidates = grid[packKey(gx, gy)] ?: return null
        for (item in candidates) {
            if (x < item.minX || x > item.maxX || y < item.minY || y > item.maxY) continue
            if (isPointInPolygons(x, y, item.polygons)) {
                return item.data
            }
        }
        return null
    }

    companion object {
        private fun packKey(gx: Int, gy: Int): Long {
            return (gx.toLong() shl 32) or (gy.toLong() and 0xFFFFFFFFL)
        }

        fun isPointInPolygons(x: Float, y: Float, polygons: List<List<FloatArray>>): Boolean {
            for (poly in polygons) {
                if (poly.isEmpty()) continue
                if (isPointInRing(x, y, poly[0])) {
                    var inHole = false
                    for (h in 1 until poly.size) {
                        if (isPointInRing(x, y, poly[h])) {
                            inHole = true
                            break
                        }
                    }
                    if (!inHole) return true
                }
            }
            return false
        }

        fun isPointInRing(px: Float, py: Float, ring: FloatArray): Boolean {
            val n = ring.size / 2
            if (n < 3) return false
            var inside = false
            var j = n - 1
            for (i in 0 until n) {
                val xi = ring[i * 2]
                val yi = ring[i * 2 + 1]
                val xj = ring[j * 2]
                val yj = ring[j * 2 + 1]
                if ((yi > py) != (yj > py)) {
                    val xInt = (xj - xi) * (py - yi) / (yj - yi) + xi
                    if (px < xInt) inside = !inside
                }
                j = i
            }
            return inside
        }
    }
}
