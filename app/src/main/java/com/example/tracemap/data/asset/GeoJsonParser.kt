package com.example.tracemap.data.asset

import android.content.Context
import com.example.tracemap.domain.model.AdminLevel
import com.example.tracemap.domain.model.Feature
import com.example.tracemap.domain.model.GeoJsonCollection
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import java.io.InputStreamReader
import javax.inject.Inject
import javax.inject.Singleton

/**
 * GeoJSON 解析器
 * 负责从 assets 目录读取和解析 GeoJSON 文件
 */
@Singleton
class GeoJsonParser @Inject constructor(
    @ApplicationContext private val context: Context
) {
    private val json = Json {
        ignoreUnknownKeys = true
        isLenient = true
    }

    /**
     * 根据行政级别获取对应的文件名
     */
    private fun getFileName(level: AdminLevel): String {
        return when (level) {
            AdminLevel.PROVINCE -> "省级.json"
            AdminLevel.CITY -> "市级.json"
            AdminLevel.COUNTY -> "县级.json"
        }
    }

    /**
     * 解析指定级别的 GeoJSON 文件
     */
    suspend fun parseLevel(level: AdminLevel): Result<List<Feature>> = withContext(Dispatchers.IO) {
        try {
            val fileName = getFileName(level)
            val features = loadAndParse(fileName)
            Result.success(features)
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    /**
     * 解析指定省份的市级数据
     */
    suspend fun parseCityForProvince(provinceCode: String): Result<List<Feature>> = withContext(Dispatchers.IO) {
        try {
            val fileName = "市级.json"
            val allFeatures = loadAndParse(fileName)
            // 过滤出属于该省的市
            val filtered = allFeatures.filter { feature ->
                val code = feature.getAdminCode()
                code.startsWith("156$provinceCode")
            }
            Result.success(filtered)
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    /**
     * 解析指定城市的县级数据
     */
    suspend fun parseCountyForCity(provinceCode: String, cityCode: String): Result<List<Feature>> = withContext(Dispatchers.IO) {
        try {
            val fileName = "县级.json"
            val allFeatures = loadAndParse(fileName)
            // 过滤出属于该市的县
            val filtered = allFeatures.filter { feature ->
                val code = feature.getAdminCode()
                code.startsWith("156$provinceCode$cityCode")
            }
            Result.success(filtered)
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    /**
     * 从 assets 加载并解析 GeoJSON 文件
     */
    private fun loadAndParse(fileName: String): List<Feature> {
        val inputStream = context.assets.open(fileName)
        val reader = InputStreamReader(inputStream)
        val content = reader.readText()
        reader.close()

        val collection = json.decodeFromString(GeoJsonCollection.serializer(), content)
        return collection.features
    }

    /**
     * 获取指定级别的特性数量
     */
    suspend fun getFeatureCount(level: AdminLevel): Int = withContext(Dispatchers.IO) {
        try {
            val fileName = getFileName(level)
            val inputStream = context.assets.open(fileName)
            val reader = InputStreamReader(inputStream)
            val content = reader.readText()
            reader.close()

            val collection = json.decodeFromString(GeoJsonCollection.serializer(), content)
            collection.features.size
        } catch (e: Exception) {
            0
        }
    }

    /**
     * 预加载所有数据
     */
    suspend fun preloadAllData(): Map<AdminLevel, List<Feature>> = withContext(Dispatchers.IO) {
        try {
            val provinceFeatures = loadAndParse("省级.json")
            val cityFeatures = loadAndParse("市级.json")
            val countyFeatures = loadAndParse("县级.json")

            mapOf(
                AdminLevel.PROVINCE to provinceFeatures,
                AdminLevel.CITY to cityFeatures,
                AdminLevel.COUNTY to countyFeatures
            )
        } catch (e: Exception) {
            emptyMap()
        }
    }

    companion object {
        // 中国地图边界
        const val CHINA_MIN_LON = 73.5
        const val CHINA_MAX_LON = 135.0
        const val CHINA_MIN_LAT = 18.0
        const val CHINA_MAX_LAT = 54.0

        // 默认中心点
        val DEFAULT_CENTER = Pair(104.0, 35.0)
    }
}
