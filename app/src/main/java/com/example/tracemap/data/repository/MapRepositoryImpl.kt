package com.example.tracemap.data.repository

import com.example.tracemap.data.asset.GeoJsonParser
import com.example.tracemap.domain.model.AdminLevel
import com.example.tracemap.domain.model.Feature
import com.example.tracemap.domain.repository.MapRepository
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow
import javax.inject.Inject
import javax.inject.Singleton

/**
 * 地图仓库实现
 */
@Singleton
class MapRepositoryImpl @Inject constructor(
    private val geoJsonParser: GeoJsonParser
) : MapRepository {

    private val featuresCache = mutableMapOf<AdminLevel, List<Feature>>()

    override suspend fun loadFeatures(level: AdminLevel): Result<List<Feature>> {
        // 先检查缓存
        featuresCache[level]?.let { cached ->
            return Result.success(cached)
        }

        return try {
            val result = geoJsonParser.parseLevel(level)
            result.onSuccess { features ->
                featuresCache[level] = features
            }
            result
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    override suspend fun loadCityFeatures(provinceCode: String): Result<List<Feature>> {
        return geoJsonParser.parseCityForProvince(provinceCode)
    }

    override suspend fun loadCountyFeatures(provinceCode: String, cityCode: String): Result<List<Feature>> {
        return geoJsonParser.parseCountyForCity(provinceCode, cityCode)
    }

    override suspend fun preloadAllFeatures(): Result<Map<AdminLevel, List<Feature>>> {
        return try {
            val data = geoJsonParser.preloadAllData()
            featuresCache.putAll(data)
            Result.success(data)
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    override fun getFeatureCount(level: AdminLevel): Flow<Int> = flow {
        emit(geoJsonParser.getFeatureCount(level))
    }

    override fun clearCache() {
        featuresCache.clear()
    }
}
