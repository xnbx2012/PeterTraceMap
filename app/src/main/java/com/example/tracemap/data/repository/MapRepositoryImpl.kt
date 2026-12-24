package com.example.tracemap.data.repository

import com.example.tracemap.data.asset.BinaryMapLoader
import com.example.tracemap.domain.model.AdminCode
import com.example.tracemap.domain.model.AdminLevel
import com.example.tracemap.domain.model.MapFeatureData
import com.example.tracemap.domain.model.PlaceSearchItem
import com.example.tracemap.domain.repository.MapRepository
import com.example.tracemap.domain.service.SpatialPointMatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.util.concurrent.ConcurrentHashMap
import javax.inject.Inject
import javax.inject.Singleton

/**
 * 高速地图仓库实现：
 * - 内存缓存三级预计算要素
 * - 提供 O(1) 空间网格索引用于 EXIF 照片经纬度匹配与地图点击判定
 * - 自动构建全省/市/县搜索补全索引（直辖市自动去除冗杂“市辖区”层级）
 */
@Singleton
class MapRepositoryImpl @Inject constructor(
    private val binaryMapLoader: BinaryMapLoader
) : MapRepository {

    private val levelCache = ConcurrentHashMap<AdminLevel, List<MapFeatureData>>()
    private val levelMutexes = mapOf(
        AdminLevel.PROVINCE to Mutex(),
        AdminLevel.CITY to Mutex(),
        AdminLevel.COUNTY to Mutex()
    )

    private val provinceNameMap = ConcurrentHashMap<String, String>()
    private val cityNameMap = ConcurrentHashMap<String, String>()

    @Volatile
    private var countyGeoMatcher: SpatialPointMatcher<MapFeatureData>? = null

    private val worldMatchers = ConcurrentHashMap<AdminLevel, SpatialPointMatcher<MapFeatureData>>()

    @Volatile
    private var cachedSearchItems: List<PlaceSearchItem>? = null

    @Volatile
    private var cachedSearchByCode: Map<String, PlaceSearchItem>? = null

    private val searchMutex = Mutex()

    override fun getCachedFeatures(level: AdminLevel): List<MapFeatureData>? = levelCache[level]

    override suspend fun getFeatures(level: AdminLevel): List<MapFeatureData> {
        levelCache[level]?.let { return it }
        val mutex = levelMutexes.getValue(level)
        return mutex.withLock {
            levelCache[level]?.let { return@withLock it }
            val loaded = binaryMapLoader.loadLevel(level)
            levelCache[level] = loaded
            when (level) {
                AdminLevel.PROVINCE -> loaded.forEach { provinceNameMap[it.adminCode] = it.name }
                AdminLevel.CITY -> loaded.forEach { cityNameMap[it.adminCode] = it.name }
                AdminLevel.COUNTY -> {
                    // Build geo matcher lazily on first EXIF lookup
                }
            }
            loaded
        }
    }

    override suspend fun preloadAllLevels() = coroutineScope {
        val cityDeferred = async(Dispatchers.IO) { getFeatures(AdminLevel.CITY) }
        val countyDeferred = async(Dispatchers.IO) { getFeatures(AdminLevel.COUNTY) }
        getFeatures(AdminLevel.PROVINCE)
        cityDeferred.await()
        countyDeferred.await()
        // Pre-warm search items & world matchers off main thread
        launchWarmup()
    }

    private suspend fun launchWarmup() = withContext(Dispatchers.Default) {
        getPlaceSearchItems()
        AdminLevel.entries.forEach { level ->
            getWorldMatcher(level)
        }
    }

    private suspend fun getCountyGeoMatcher(): SpatialPointMatcher<MapFeatureData> {
        countyGeoMatcher?.let { return it }
        val counties = getFeatures(AdminLevel.COUNTY)
        return withContext(Dispatchers.Default) {
            countyGeoMatcher?.let { return@withContext it }
            val entries = counties.map { f ->
                SpatialPointMatcher.ItemEntry(
                    data = f,
                    minX = f.minLon,
                    minY = f.minLat,
                    maxX = f.maxLon,
                    maxY = f.maxLat,
                    polygons = f.geoPolygons
                )
            }
            val matcher = SpatialPointMatcher(entries, cellSize = 1.0)
            countyGeoMatcher = matcher
            matcher
        }
    }

    private suspend fun getWorldMatcher(level: AdminLevel): SpatialPointMatcher<MapFeatureData> {
        worldMatchers[level]?.let { return it }
        val features = getFeatures(level)
        return withContext(Dispatchers.Default) {
            worldMatchers[level]?.let { return@withContext it }
            val entries = features.map { f ->
                SpatialPointMatcher.ItemEntry(
                    data = f,
                    minX = f.worldBounds.left,
                    minY = f.worldBounds.top,
                    maxX = f.worldBounds.right,
                    maxY = f.worldBounds.bottom,
                    polygons = f.worldPolygons
                )
            }
            val cellSize = when (level) {
                AdminLevel.PROVINCE -> 60.0
                AdminLevel.CITY -> 25.0
                AdminLevel.COUNTY -> 12.0
            }
            val matcher = SpatialPointMatcher(entries, cellSize = cellSize)
            worldMatchers[level] = matcher
            matcher
        }
    }

    override suspend fun findCountyByLatLon(lat: Double, lon: Double): MapFeatureData? {
        // Quick China bounding box rejection
        if (lon < 73.0 || lon > 136.0 || lat < 3.0 || lat > 54.0) return null
        val matcher = getCountyGeoMatcher()
        return matcher.findContaining(lon.toFloat(), lat.toFloat())
    }

    override suspend fun findFeatureAtWorldPoint(
        level: AdminLevel,
        worldX: Float,
        worldY: Float
    ): MapFeatureData? {
        val matcher = getWorldMatcher(level)
        return matcher.findContaining(worldX, worldY)
    }

    override suspend fun getPlaceSearchItems(): List<PlaceSearchItem> {
        cachedSearchItems?.let { return it }
        return searchMutex.withLock {
            cachedSearchItems?.let { return@withLock it }
            val provs = getFeatures(AdminLevel.PROVINCE)
            val cities = getFeatures(AdminLevel.CITY)
            val counties = getFeatures(AdminLevel.COUNTY)

            val items = withContext(Dispatchers.Default) {
                val pNames = provs.associate { it.adminCode to it.name }
                val cNames = cities.associate { it.adminCode to it.name }

                val list = ArrayList<PlaceSearchItem>(provs.size + cities.size + counties.size)

                // Provinces
                for (p in provs) {
                    list.add(
                        PlaceSearchItem(
                            adminCode = p.adminCode,
                            name = p.name,
                            shortName = p.shortName,
                            level = AdminLevel.PROVINCE,
                            provinceCode = p.adminCode,
                            provinceName = p.name,
                            cityCode = "",
                            cityName = "",
                            countyName = "",
                            displayFullPath = p.name
                        )
                    )
                }

                // Cities (avoid duplicating direct municipalities already added as province)
                val provCodeSet = provs.map { it.adminCode }.toHashSet()
                for (c in cities) {
                    if (c.adminCode in provCodeSet) continue
                    val pName = pNames[c.parentProvinceCode].orEmpty()
                    val fullPath = listOf(pName, c.name).filter { it.isNotBlank() }.joinToString(" · ")
                    list.add(
                        PlaceSearchItem(
                            adminCode = c.adminCode,
                            name = c.name,
                            shortName = c.shortName,
                            level = AdminLevel.CITY,
                            provinceCode = c.parentProvinceCode,
                            provinceName = pName,
                            cityCode = c.adminCode,
                            cityName = c.name,
                            countyName = "",
                            displayFullPath = fullPath
                        )
                    )
                }

                // Counties
                val cityCodeSet = cities.map { it.adminCode }.toHashSet()
                for (co in counties) {
                    // Skip exact duplicates of Macau / province-direct cities already added
                    if (co.adminCode in provCodeSet || co.adminCode in cityCodeSet) continue
                    val pName = pNames[co.parentProvinceCode].orEmpty()
                    val rawCName = cNames[co.parentCityCode].orEmpty()
                    val cName = if (rawCName == pName) "" else rawCName
                    val fullPath = listOf(pName, cName, co.name).filter { it.isNotBlank() }.joinToString(" · ")
                    list.add(
                        PlaceSearchItem(
                            adminCode = co.adminCode,
                            name = co.name,
                            shortName = co.shortName,
                            level = AdminLevel.COUNTY,
                            provinceCode = co.parentProvinceCode,
                            provinceName = pName,
                            cityCode = co.parentCityCode,
                            cityName = cName,
                            countyName = co.name,
                            displayFullPath = fullPath
                        )
                    )
                }

                list
            }

            cachedSearchByCode = items.associateBy { it.adminCode }
            cachedSearchItems = items
            items
        }
    }

    override suspend fun getDisplayPathForCode(adminCode: String): String? {
        val norm = AdminCode.normalizeCode(adminCode)
        if (cachedSearchByCode == null) {
            getPlaceSearchItems()
        }
        return cachedSearchByCode?.get(norm)?.displayFullPath
    }

    override fun getProvinceName(provinceCode: String): String {
        val norm = AdminCode.normalizeCode(provinceCode)
        return provinceNameMap[norm].orEmpty()
    }

    override fun getCityName(cityCode: String): String {
        val norm = AdminCode.normalizeCode(cityCode)
        return cityNameMap[norm].orEmpty()
    }

    override fun clearCache() {
        levelCache.clear()
        worldMatchers.clear()
        countyGeoMatcher = null
        cachedSearchItems = null
        cachedSearchByCode = null
    }
}
