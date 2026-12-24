package com.example.tracemap.domain.repository

import com.example.tracemap.domain.model.AdminLevel
import com.example.tracemap.domain.model.MapFeatureData
import com.example.tracemap.domain.model.PlaceSearchItem

/**
 * 地图仓库接口（统一使用高速二进制预计算模型 MapFeatureData）
 */
interface MapRepository {
    suspend fun getFeatures(level: AdminLevel): List<MapFeatureData>
    fun getCachedFeatures(level: AdminLevel): List<MapFeatureData>?
    suspend fun preloadAllLevels()
    suspend fun findCountyByLatLon(lat: Double, lon: Double): MapFeatureData?
    suspend fun findFeatureAtWorldPoint(level: AdminLevel, worldX: Float, worldY: Float): MapFeatureData?
    suspend fun getPlaceSearchItems(): List<PlaceSearchItem>
    suspend fun getDisplayPathForCode(adminCode: String): String?
    fun getProvinceName(provinceCode: String): String
    fun getCityName(cityCode: String): String
    fun clearCache()
}
