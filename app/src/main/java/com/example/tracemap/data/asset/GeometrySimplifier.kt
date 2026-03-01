package com.example.tracemap.data.asset

import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sqrt

/**
 * Douglas-Peucker 几何简化算法
 * 用于减少多边形顶点数量，提高渲染性能
 */
object GeometrySimplifier {

    /**
     * 简化多边形
     * @param points 原始点列表
     * @param tolerance 简化容差，值越大简化越多
     * @return 简化后的点列表
     */
    fun simplify(points: List<List<Double>>, tolerance: Double): List<List<Double>> {
        if (points.size <= 2) return points

        // 找到距离起点和终点连线最远的点
        var maxDistance = 0.0
        var maxIndex = 0
        val startPoint = points.first()
        val endPoint = points.last()

        for (i in 1 until points.size - 1) {
            val distance = perpendicularDistance(points[i], startPoint, endPoint)
            if (distance > maxDistance) {
                maxDistance = distance
                maxIndex = i
            }
        }

        // 如果最大距离大于容差，递归简化
        return if (maxDistance > tolerance) {
            val left = simplify(points.subList(0, maxIndex + 1), tolerance)
            val right = simplify(points.subList(maxIndex, points.size), tolerance)
            left.dropLast(1) + right
        } else {
            // 距离小于容差，只保留起点和终点
            listOf(startPoint, endPoint)
        }
    }

    /**
     * 计算点到线段的垂直距离
     */
    private fun perpendicularDistance(
        point: List<Double>,
        lineStart: List<Double>,
        lineEnd: List<Double>
    ): Double {
        val x = point[0]
        val y = point[1]
        val x1 = lineStart[0]
        val y1 = lineStart[1]
        val x2 = lineEnd[0]
        val y2 = lineEnd[1]

        // 线段长度
        val dx = x2 - x1
        val dy = y2 - y1
        val length = sqrt(dx * dx + dy * dy)

        if (length == 0.0) {
            // 线段退化为点，计算点到点的距离
            return sqrt((x - x1) * (x - x1) + (y - y1) * (y - y1))
        }

        // 计算点到直线的垂直距离
        // 使用叉积公式: |AB x AC| / |AB|
        // 即 |dx*(y1-y) + dy*(x-x1)| / length
        val numerator = abs(dx * (y1 - y) - dy * (x1 - x))
        return numerator / length
    }

    /**
     * 根据缩放级别自动选择简化容差
     * @param scale 当前缩放级别
     * @return 推荐的容差值
     */
    fun getToleranceForScale(scale: Float): Double {
        // 缩放越小，容差越大（简化越多）
        // 缩放越大，容差越小（简化越少）
        return when {
            scale < 0.5f -> 0.01  // 大幅简化
            scale < 1.0f -> 0.005
            scale < 2.0f -> 0.002
            scale < 4.0f -> 0.001
            else -> 0.0           // 不简化
        }
    }

    /**
     * 简化整个 GeoJSON 特性集合
     * @param polygons 多边形集合
     * @param tolerance 简化容差
     * @return 简化后的多边形集合
     */
    fun simplifyPolygons(
        polygons: List<List<List<List<Double>>>>,
        tolerance: Double
    ): List<List<List<List<Double>>>> {
        return polygons.map { polygon ->
            polygon.map { ring ->
                if (ring.size > 2) {
                    simplify(ring, tolerance)
                } else {
                    ring
                }
            }
        }
    }
}
