package com.example.tracemap.presentation.map.renderer

import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import com.example.tracemap.domain.model.Bounds
import com.example.tracemap.domain.model.MapTransform
import com.example.tracemap.domain.model.RenderFeature

/**
 * 地图渲染器
 * 负责将地理数据渲染到Canvas上
 */
class MapRenderer(
    private val canvasWidth: Float,
    private val canvasHeight: Float
) {
    // 中国地图边界 (正确的经纬度范围)
    private val chinaBounds = Bounds(73.5, 3.0, 135.0, 53.5)

    // 画笔
    private val strokePaint = Paint().apply {
        style = Paint.Style.STROKE
        color = 0xFF78909C.toInt()
        strokeWidth = 1f
        isAntiAlias = true
    }

    private val fillPaint = Paint().apply {
        style = Paint.Style.FILL
        isAntiAlias = true
    }

    private val selectedStrokePaint = Paint().apply {
        style = Paint.Style.STROKE
        color = 0xFFFFEB3B.toInt()
        strokeWidth = 3f
        isAntiAlias = true
    }

    // 颜色定义
    private val colorUnvisited = 0xFFB0BEC5.toInt()
    private val colorVisited = 0xFF66BB6A.toInt()
    private val colorSelected = 0xFF42A5F5.toInt()
    private val colorBackground = 0xFFECEFF1.toInt()

    /**
     * 当前视图边界（用于适配不同级别的地图）
     */
    private var currentBounds: Bounds = chinaBounds

    /**
     * 设置当前视图边界
     */
    fun setCurrentBounds(bounds: Bounds) {
        currentBounds = bounds
    }

    /**
     * 渲染整个地图
     */
    fun render(
        canvas: Canvas,
        features: List<RenderFeature>,
        transform: MapTransform,
        selectedFeature: RenderFeature? = null
    ) {
        // 清空画布
        canvas.drawColor(colorBackground)

        // 计算缩放和平移
        val scale = transform.scale
        val offsetX = transform.offsetX
        val offsetY = transform.offsetY

        // 渲染每个特性
        for (feature in features) {
            drawFeature(canvas, feature, scale, offsetX, offsetY, feature == selectedFeature)
        }
    }

    /**
     * 绘制单个特性
     */
    private fun drawFeature(
        canvas: Canvas,
        feature: RenderFeature,
        scale: Float,
        offsetX: Float,
        offsetY: Float,
        isSelected: Boolean
    ) {
        val path = createFeaturePath(feature, scale, offsetX, offsetY) ?: return

        // 设置填充颜色
        fillPaint.color = when {
            isSelected -> colorSelected
            feature.isVisited -> colorVisited
            else -> colorUnvisited
        }

        // 绘制填充
        canvas.drawPath(path, fillPaint)

        // 绘制边框
        if (isSelected) {
            canvas.drawPath(path, selectedStrokePaint)
        } else {
            canvas.drawPath(path, strokePaint)
        }
    }

    /**
     * 创建特性的路径
     */
    private fun createFeaturePath(
        feature: RenderFeature,
        scale: Float,
        offsetX: Float,
        offsetY: Float
    ): Path? {
        val path = Path()

        for (polygon in feature.polygons) {
            for ((ringIndex, ring) in polygon.withIndex()) {
                if (ring.isEmpty()) continue

                // ring is List<List<Double>> where each element is [lon, lat]
                val firstPoint = ring[0]
                val firstScreen = geoToScreen(
                    firstPoint[0].toFloat(),
                    firstPoint[1].toFloat(),
                    scale,
                    offsetX,
                    offsetY
                )

                if (ringIndex == 0) {
                    path.moveTo(firstScreen.first, firstScreen.second)
                } else {
                    // 内环（洞）
                    path.moveTo(firstScreen.first, firstScreen.second)
                }

                for (i in 1 until ring.size) {
                    val point = ring[i]
                    val screen = geoToScreen(
                        point[0].toFloat(),
                        point[1].toFloat(),
                        scale,
                        offsetX,
                        offsetY
                    )
                    path.lineTo(screen.first, screen.second)
                }

                path.close()
            }
        }

        return path
    }

    /**
     * 地理坐标转屏幕坐标
     * 使用等距投影保持正确的纵横比
     */
    fun geoToScreen(
        lon: Float,
        lat: Float,
        scale: Float = 1f,
        offsetX: Float = 0f,
        offsetY: Float = 0f
    ): Pair<Float, Float> {
        // 计算当前边界的宽高比（转换为Float）
        val boundsWidth = currentBounds.width.toFloat()
        val boundsHeight = currentBounds.height.toFloat()
        val boundsCenterLon = ((currentBounds.minLon + currentBounds.maxLon) / 2f).toFloat()
        val boundsCenterLat = ((currentBounds.minLat + currentBounds.maxLat) / 2f).toFloat()

        // 计算屏幕的宽高比
        val screenAspect = canvasWidth / canvasHeight
        val boundsAspect = boundsWidth / boundsHeight

        // 根据宽高比计算缩放，确保地图完整显示且保持比例
        val (baseScale, contentWidth, contentHeight) = if (screenAspect > boundsAspect) {
            // 屏幕更宽，以高度为准
            val s = canvasHeight / boundsHeight
            Triple(s, boundsWidth * s, canvasHeight)
        } else {
            // 屏幕更高，以宽度为准
            val s = canvasWidth / boundsWidth
            Triple(s, canvasWidth, boundsHeight * s)
        }

        // 应用90%的边距
        val finalScale = baseScale * 0.9f * scale

        // 计算居中偏移
        val centerX = canvasWidth / 2f
        val centerY = canvasHeight / 2f

        // 经度映射到X坐标（从左到右）
        val x = centerX + (lon - boundsCenterLon) * finalScale + offsetX

        // 纬度映射到Y坐标（从下到上，Y轴向下增长）
        val y = centerY - (lat - boundsCenterLat) * finalScale + offsetY

        return Pair(x, y)
    }

    /**
     * 屏幕坐标转地理坐标
     */
    fun screenToGeo(
        x: Float,
        y: Float,
        scale: Float = 1f,
        offsetX: Float = 0f,
        offsetY: Float = 0f
    ): Pair<Float, Float> {
        val boundsWidth = currentBounds.width.toFloat()
        val boundsHeight = currentBounds.height.toFloat()
        val boundsCenterLon = ((currentBounds.minLon + currentBounds.maxLon) / 2f).toFloat()
        val boundsCenterLat = ((currentBounds.minLat + currentBounds.maxLat) / 2f).toFloat()

        val screenAspect = canvasWidth / canvasHeight
        val boundsAspect = boundsWidth / boundsHeight

        val baseScale = if (screenAspect > boundsAspect) {
            canvasHeight / boundsHeight
        } else {
            canvasWidth / boundsWidth
        }

        val finalScale = baseScale * 0.9f * scale
        val centerX = canvasWidth / 2f
        val centerY = canvasHeight / 2f

        val lon = (x - centerX - offsetX) / finalScale + boundsCenterLon
        val lat = (centerY - y - offsetY) / finalScale + boundsCenterLat

        return Pair(lon, lat)
    }

    /**
     * 获取特性的屏幕边界框
     */
    fun getFeatureScreenBounds(
        feature: RenderFeature,
        scale: Float = 1f,
        offsetX: Float = 0f,
        offsetY: Float = 0f
    ): RectF {
        val minScreen = geoToScreen(
            feature.bounds.minLon.toFloat(),
            feature.bounds.maxLat.toFloat(),
            scale,
            offsetX,
            offsetY
        )
        val maxScreen = geoToScreen(
            feature.bounds.maxLon.toFloat(),
            feature.bounds.minLat.toFloat(),
            scale,
            offsetX,
            offsetY
        )

        return RectF(minScreen.first, minScreen.second, maxScreen.first, maxScreen.second)
    }

    /**
     * 检查点是否在特性内（使用屏幕坐标）
     */
    fun isPointInFeature(
        x: Float,
        y: Float,
        feature: RenderFeature,
        scale: Float = 1f,
        offsetX: Float = 0f,
        offsetY: Float = 0f
    ): Boolean {
        val bounds = getFeatureScreenBounds(feature, scale, offsetX, offsetY)

        // 先检查边界框
        if (!bounds.contains(x, y)) return false

        // 精确检测：使用射线法
        for (polygon in feature.polygons) {
            if (polygon.isEmpty()) continue
            val outerRing = polygon[0]

            if (isPointInPolygon(x, y, outerRing, scale, offsetX, offsetY)) {
                // 检查是否在洞内
                for (i in 1 until polygon.size) {
                    if (isPointInPolygon(x, y, polygon[i], scale, offsetX, offsetY)) {
                        return false
                    }
                }
                return true
            }
        }

        return false
    }

    /**
     * 射线法判断点是否在多边形内
     */
    private fun isPointInPolygon(
        x: Float,
        y: Float,
        ring: List<List<Double>>,
        scale: Float,
        offsetX: Float,
        offsetY: Float
    ): Boolean {
        if (ring.size < 3) return false

        var inside = false
        var j = ring.size - 1

        for (i in ring.indices) {
            val pi = ring[i]
            val pj = ring[j]

            val xi = geoToScreen(pi[0].toFloat(), pi[1].toFloat(), scale, offsetX, offsetY).first
            val yi = geoToScreen(pi[0].toFloat(), pi[1].toFloat(), scale, offsetX, offsetY).second
            val xj = geoToScreen(pj[0].toFloat(), pj[1].toFloat(), scale, offsetX, offsetY).first
            val yj = geoToScreen(pj[0].toFloat(), pj[1].toFloat(), scale, offsetX, offsetY).second

            if (((yi > y) != (yj > y)) && (x < (xj - xi) * (y - yi) / (yj - yi) + xi)) {
                inside = !inside
            }

            j = i
        }

        return inside
    }

    /**
     * 计算适合显示指定边界的变换
     */
    fun calculateFitTransform(bounds: Bounds): MapTransform {
        // 将视图边界设置为指定的边界
        currentBounds = bounds

        // 重置偏移和缩放
        return MapTransform(
            scale = 1f,
            offsetX = 0f,
            offsetY = 0f
        )
    }

    /**
     * 重置视图边界到中国地图
     */
    fun resetBounds() {
        currentBounds = chinaBounds
    }
}
