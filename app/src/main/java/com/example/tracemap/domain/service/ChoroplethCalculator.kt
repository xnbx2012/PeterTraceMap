package com.example.tracemap.domain.service

import com.example.tracemap.data.preferences.MapColorMode
import com.example.tracemap.domain.model.AdminCode
import com.example.tracemap.domain.model.AdminLevel
import com.example.tracemap.domain.model.Footprint
import com.example.tracemap.domain.model.OverallStats
import com.example.tracemap.domain.model.RegionHeatInfo
import kotlin.math.min

/**
 * 区域元数据摘要（纯 Kotlin，便于 JVM 单元测试）
 */
data class RegionMeta(
    val adminCode: String,
    val level: AdminLevel,
    val parentProvinceCode: String,
    val parentCityCode: String,
    val totalChildCounties: Int
)

/**
 * 行政区划热力 / 探索度着色计算器。
 * 支持两种高级符号模式：
 * 1. COVERAGE（探索度）：展示该省/市下辖县已访问百分比（0~100%）
 * 2. FREQUENCY（访问热度）：按足迹累计次数渐变着色
 */
object ChoroplethCalculator {

    data class Result(
        val heatByCode: Map<String, RegionHeatInfo>,
        val overallStats: OverallStats,
        val maxVisitCount: Int
    )

    fun calculate(
        footprints: List<Footprint>,
        provinceMetas: List<RegionMeta>,
        cityMetas: List<RegionMeta>,
        countyMetas: List<RegionMeta>,
        colorMode: MapColorMode
    ): Result {
        // Normalize footprints
        val normCodes = footprints.mapNotNull { fp ->
            val norm = AdminCode.normalizeCode(fp.adminCode)
            if (norm.length == 9) norm else null
        }

        val provVisitCount = HashMap<String, Int>()
        val cityVisitCount = HashMap<String, Int>()
        val countyVisitCount = HashMap<String, Int>()

        val directVisitedProvs = HashSet<String>()
        val directVisitedCities = HashSet<String>()
        val directVisitedCounties = HashSet<String>()

        val countyMetaByCode = countyMetas.associateBy { it.adminCode }
        val cityMetaByCode = cityMetas.associateBy { it.adminCode }

        val visitedCountySetByProv = HashMap<String, HashSet<String>>()
        val visitedCountySetByCity = HashMap<String, HashSet<String>>()

        val visitedProvStats = HashSet<String>()
        val visitedCityStats = HashSet<String>()
        val visitedCountyStats = HashSet<String>()

        for (code in normCodes) {
            val ac = try {
                AdminCode.fromString(code)
            } catch (_: Exception) {
                continue
            }
            val level = ac.getLevel()
            when (level) {
                AdminLevel.COUNTY -> {
                    val cm = countyMetaByCode[code]
                    val pProv = cm?.parentProvinceCode ?: ac.provinceFullCode
                    val pCity = cm?.parentCityCode ?: ac.cityFullCode

                    countyVisitCount[code] = (countyVisitCount[code] ?: 0) + 1
                    cityVisitCount[pCity] = (cityVisitCount[pCity] ?: 0) + 1
                    provVisitCount[pProv] = (provVisitCount[pProv] ?: 0) + 1

                    directVisitedCounties.add(code)
                    visitedCountySetByProv.getOrPut(pProv) { HashSet() }.add(code)
                    visitedCountySetByCity.getOrPut(pCity) { HashSet() }.add(code)

                    visitedCountyStats.add(code)
                    visitedCityStats.add(pCity)
                    visitedProvStats.add(pProv)
                }
                AdminLevel.CITY -> {
                    val cm = cityMetaByCode[code]
                    val pProv = cm?.parentProvinceCode ?: ac.provinceFullCode
                    cityVisitCount[code] = (cityVisitCount[code] ?: 0) + 1
                    provVisitCount[pProv] = (provVisitCount[pProv] ?: 0) + 1

                    directVisitedCities.add(code)
                    visitedCityStats.add(code)
                    visitedProvStats.add(pProv)
                }
                AdminLevel.PROVINCE -> {
                    provVisitCount[code] = (provVisitCount[code] ?: 0) + 1
                    directVisitedProvs.add(code)
                    visitedProvStats.add(code)
                }
            }
        }

        val heatMap = HashMap<String, RegionHeatInfo>(
            provinceMetas.size + cityMetas.size + countyMetas.size
        )

        var maxProvCount = 0
        for (pm in provinceMetas) {
            val count = provVisitCount[pm.adminCode] ?: 0
            if (count > maxProvCount) maxProvCount = count
        }

        for (pm in provinceMetas) {
            val code = pm.adminCode
            val visits = provVisitCount[code] ?: 0
            val vCounties = visitedCountySetByProv[code]?.size ?: 0
            val totalC = maxOf(1, pm.totalChildCounties)
            val ratio = (vCounties.toFloat() / totalC.toFloat()).coerceIn(0f, 1f)
            val isVisited = visits > 0
            val tier = computeTier(isVisited, ratio, visits, maxProvCount, colorMode)
            heatMap[code] = RegionHeatInfo(
                adminCode = code,
                visitCount = visits,
                visitedCountyCount = vCounties,
                totalCountyCount = totalC,
                coverageRatio = ratio,
                isVisited = isVisited,
                isInferredFromParent = false,
                heatTier = tier
            )
        }

        var maxCityCount = 0
        for (cm in cityMetas) {
            val count = cityVisitCount[cm.adminCode] ?: 0
            if (count > maxCityCount) maxCityCount = count
        }

        for (cm in cityMetas) {
            val code = cm.adminCode
            val directVisits = cityVisitCount[code] ?: 0
            val parentProvDirect = code != cm.parentProvinceCode && directVisitedProvs.contains(cm.parentProvinceCode)
            val vCounties = visitedCountySetByCity[code]?.size ?: 0
            val totalC = maxOf(1, cm.totalChildCounties)
            val ratio = (vCounties.toFloat() / totalC.toFloat()).coerceIn(0f, 1f)
            val isVisited = directVisits > 0 || parentProvDirect
            val tier = when {
                directVisits > 0 -> computeTier(true, ratio, directVisits, maxCityCount, colorMode)
                parentProvDirect -> 1
                else -> 0
            }
            heatMap[code] = RegionHeatInfo(
                adminCode = code,
                visitCount = directVisits,
                visitedCountyCount = vCounties,
                totalCountyCount = totalC,
                coverageRatio = ratio,
                isVisited = isVisited,
                isInferredFromParent = directVisits == 0 && parentProvDirect,
                heatTier = tier
            )
        }

        var maxCountyCount = 0
        for (cm in countyMetas) {
            val count = countyVisitCount[cm.adminCode] ?: 0
            if (count > maxCountyCount) maxCountyCount = count
        }

        for (cm in countyMetas) {
            val code = cm.adminCode
            val directVisits = countyVisitCount[code] ?: 0
            val parentCityDirect = directVisitedCities.contains(cm.parentCityCode)
            val parentProvDirect = directVisitedProvs.contains(cm.parentProvinceCode)
            val inferred = directVisits == 0 && (parentCityDirect || parentProvDirect)
            val isVisited = directVisits > 0 || inferred
            val ratio = if (directVisits > 0) 1f else 0f
            val tier = when {
                directVisits > 0 && colorMode == MapColorMode.COVERAGE -> 4
                directVisits > 0 -> computeFrequencyTier(directVisits, maxCountyCount)
                inferred -> 1
                else -> 0
            }
            heatMap[code] = RegionHeatInfo(
                adminCode = code,
                visitCount = directVisits,
                visitedCountyCount = if (directVisits > 0) 1 else 0,
                totalCountyCount = 1,
                coverageRatio = ratio,
                isVisited = isVisited,
                isInferredFromParent = inferred,
                heatTier = tier
            )
        }

        val overall = OverallStats(
            visitedProvinces = visitedProvStats.size,
            totalProvinces = maxOf(1, provinceMetas.size),
            visitedCities = visitedCityStats.size,
            totalCities = maxOf(1, cityMetas.size),
            visitedCounties = visitedCountyStats.size,
            totalCounties = maxOf(1, countyMetas.size),
            totalFootprints = normCodes.size
        )

        return Result(
            heatByCode = heatMap,
            overallStats = overall,
            maxVisitCount = maxOf(maxProvCount, maxCityCount, maxCountyCount)
        )
    }

    private fun computeTier(
        isVisited: Boolean,
        coverageRatio: Float,
        visits: Int,
        maxVisits: Int,
        colorMode: MapColorMode
    ): Int {
        if (!isVisited) return 0
        return when (colorMode) {
            MapColorMode.COVERAGE -> when {
                coverageRatio <= 0f -> 1 // Visited via province/city entry without county breakdown
                coverageRatio < 0.15f -> 1
                coverageRatio < 0.35f -> 2
                coverageRatio < 0.55f -> 3
                coverageRatio < 0.80f -> 4
                else -> 5
            }
            MapColorMode.FREQUENCY -> computeFrequencyTier(visits, maxVisits)
        }
    }

    private fun computeFrequencyTier(visits: Int, maxVisits: Int): Int {
        if (visits <= 0) return 0
        if (maxVisits <= 1) return 3
        val ratio = min(1f, visits.toFloat() / maxVisits.toFloat())
        return when {
            visits == 1 && ratio < 0.25f -> 1
            ratio < 0.25f -> 1
            ratio < 0.45f -> 2
            ratio < 0.65f -> 3
            ratio < 0.85f -> 4
            else -> 5
        }
    }
}
