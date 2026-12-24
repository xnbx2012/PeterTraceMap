package com.example.tracemap.presentation.map.renderer

import kotlin.math.PI
import kotlin.math.atan
import kotlin.math.exp
import kotlin.math.ln
import kotlin.math.max
import kotlin.math.min
import kotlin.math.tan

/**
 * Web Mercator 投影，将中国地理坐标映射到归一化世界坐标系 [0..WORLD_WIDTH] x [0..WORLD_HEIGHT]。
 * 主视图取中国陆地及海南、台湾的合理外框，保证画面饱满且比例真实不扁塌；
 * 南海诸岛纬度仍按同一投影精确落在主框下方，拖动即可查看。
 */
object MapProjection {
    const val FRAME_MIN_LON = 73.2
    const val FRAME_MAX_LON = 135.5
    const val FRAME_MIN_LAT = 17.8
    const val FRAME_MAX_LAT = 53.8

    const val WORLD_WIDTH = 1000f

    private const val MAX_MERCATOR_LAT = 85.05112878

    private fun latToMercY(lat: Double): Double {
        val clamped = lat.coerceIn(-MAX_MERCATOR_LAT, MAX_MERCATOR_LAT)
        val rad = clamped * PI / 180.0
        return ln(tan(PI / 4.0 + rad / 2.0))
    }

    private fun mercYToLat(y: Double): Double {
        return (2.0 * atan(exp(y)) - PI / 2.0) * 180.0 / PI
    }

    private val minMercX = FRAME_MIN_LON * PI / 180.0
    private val maxMercX = FRAME_MAX_LON * PI / 180.0
    private val minMercY = latToMercY(FRAME_MIN_LAT)
    private val maxMercY = latToMercY(FRAME_MAX_LAT)

    private val mercWidth = maxMercX - minMercX
    private val mercHeight = maxMercY - minMercY

    val WORLD_HEIGHT: Float = (WORLD_WIDTH * (mercHeight / mercWidth)).toFloat()

    private val scaleX = WORLD_WIDTH / mercWidth
    private val scaleY = WORLD_HEIGHT / mercHeight

    fun lonToWorldX(lon: Double): Float {
        return ((lon * PI / 180.0 - minMercX) * scaleX).toFloat()
    }

    fun latToWorldY(lat: Double): Float {
        return ((maxMercY - latToMercY(lat)) * scaleY).toFloat()
    }

    fun worldXToLon(wx: Float): Double {
        return (wx / scaleX + minMercX) * 180.0 / PI
    }

    fun worldYToLat(wy: Float): Double {
        return mercYToLat(maxMercY - wy / scaleY)
    }

    /**
     * 计算将整个世界坐标框 [0..WORLD_WIDTH, 0..WORLD_HEIGHT] 适配到视口内的基础缩放比例。
     */
    fun computeBaseFitScale(canvasWidth: Float, canvasHeight: Float, paddingRatio: Float = 0.94f): Float {
        if (canvasWidth <= 0f || canvasHeight <= 0f) return 1f
        val sx = (canvasWidth * paddingRatio) / WORLD_WIDTH
        val sy = (canvasHeight * paddingRatio) / WORLD_HEIGHT
        return max(0.01f, min(sx, sy))
    }
}
