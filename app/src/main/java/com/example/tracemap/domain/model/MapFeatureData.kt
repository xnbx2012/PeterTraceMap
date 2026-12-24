package com.example.tracemap.domain.model

import android.graphics.Path
import android.graphics.RectF

/**
 * 预计算完成的高性能地图要素模型。
 * 世界坐标 Path 只在加载时构建一次，渲染时直接通过 Canvas Matrix 变换绘制。
 */
class MapFeatureData(
    val adminCode: String,
    val name: String,
    val shortName: String,
    val level: AdminLevel,
    val parentProvinceCode: String,
    val parentCityCode: String,
    val totalChildCounties: Int,
    val minLon: Float,
    val minLat: Float,
    val maxLon: Float,
    val maxLat: Float,
    val labelWorldX: Float,
    val labelWorldY: Float,
    val areaWeight: Float,
    val worldBounds: RectF,
    val worldPolygons: List<List<FloatArray>>,
    val geoPolygons: List<List<FloatArray>>,
    val worldPath: Path
)

/**
 * 供添加足迹实时搜索提示使用的行政区条目
 */
data class PlaceSearchItem(
    val adminCode: String,
    val name: String,
    val shortName: String,
    val level: AdminLevel,
    val provinceCode: String,
    val provinceName: String,
    val cityCode: String,
    val cityName: String,
    val countyName: String,
    val displayFullPath: String
)

/**
 * 每个地图要素的着色统计信息（探索度 / 访问频次）
 */
data class RegionHeatInfo(
    val adminCode: String,
    val visitCount: Int = 0,
    val visitedCountyCount: Int = 0,
    val totalCountyCount: Int = 1,
    val coverageRatio: Float = 0f,
    val isVisited: Boolean = false,
    val isInferredFromParent: Boolean = false,
    val heatTier: Int = 0
)

/**
 * 全国总览统计
 */
data class OverallStats(
    val visitedProvinces: Int = 0,
    val totalProvinces: Int = 34,
    val visitedCities: Int = 0,
    val totalCities: Int = 375,
    val visitedCounties: Int = 0,
    val totalCounties: Int = 2891,
    val totalFootprints: Int = 0
)
