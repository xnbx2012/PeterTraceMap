package com.example.tracemap.domain.repository

import com.example.tracemap.domain.model.AdminLevel
import com.example.tracemap.domain.model.Feature
import kotlinx.coroutines.flow.Flow

/**
 * 地图仓库接口
 */
interface MapRepository {
    /**
     * 加载指定级别的特性
     */
    suspend fun loadFeatures(level: AdminLevel): Result<List<Feature>>

    /**
     * 加载指定省份的市级特性
     */
    suspend fun loadCityFeatures(provinceCode: String): Result<List<Feature>>

    /**
     * 加载指定城市的县级特性
     */
    suspend fun loadCountyFeatures(provinceCode: String, cityCode: String): Result<List<Feature>>

    /**
     * 预加载所有特性
     */
    suspend fun preloadAllFeatures(): Result<Map<AdminLevel, List<Feature>>>

    /**
     * 获取特性数量
     */
    fun getFeatureCount(level: AdminLevel): Flow<Int>

    /**
     * 清除缓存
     */
    fun clearCache()
}
