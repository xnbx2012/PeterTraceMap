package com.example.tracemap.data.repository

import android.content.Context
import com.example.tracemap.data.model.AreaCodeNode
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import javax.inject.Inject
import javax.inject.Singleton

/**
 * 行政区划数据仓库
 * 从assets/area_code_2024.json加载省市区数据
 * 保持正确的三级层级：省 -> 市 -> 县
 */
@Singleton
class AreaCodeRepository @Inject constructor(
    @ApplicationContext private val context: Context
) {
    private val json = Json {
        ignoreUnknownKeys = true
        isLenient = true
    }

    // 直辖市编码列表
    private val directCities = listOf("11", "12", "31", "50")  // 北京、天津、上海、重庆

    // 缓存
    private var cachedData: List<AreaCodeNode>? = null
    private var cachedProvinces: List<Pair<String, String>>? = null
    private val cachedCities = mutableMapOf<String, List<Pair<String, String>>>()
    private val cachedCounties = mutableMapOf<String, MutableMap<String, List<Pair<String, String>>>>()

    /**
     * 加载所有省份数据
     * @return List<Pair<省级编码, 省份名称>>
     */
    suspend fun getProvinces(): List<Pair<String, String>> = withContext(Dispatchers.IO) {
        cachedProvinces?.let { return@withContext it }

        val nodes = loadAreaCodeData()
        val provinces = nodes.map { node ->
            extractProvinceCode(node.code) to node.name
        }.sortedBy { it.first }

        cachedProvinces = provinces
        provinces
    }

    /**
     * 加载指定省份的城市数据
     * @param provinceCode 省级编码 (如 "11")
     * @return List<Pair<城市编码, 城市名称>>
     *
     * 对于直辖市（北京、天津、上海、重庆），返回一个统一的市级单位（如 "北京市市辖区"）
     * 对于普通省份，返回所有地级市
     */
    suspend fun getCities(provinceCode: String): List<Pair<String, String>> = withContext(Dispatchers.IO) {
        cachedCities[provinceCode]?.let { return@withContext it }

        val nodes = loadAreaCodeData()
        val provinceNode = nodes.find { extractProvinceCode(it.code) == provinceCode }

        val cities = if (provinceNode != null) {
            extractCities(provinceNode, provinceCode)
        } else {
            emptyList()
        }

        cachedCities[provinceCode] = cities
        cities
    }

    /**
     * 加载指定省份和城市的区县数据
     * @param provinceCode 省级编码 (如 "11")
     * @param cityCode 城市编码 (如 "01")
     * @return List<Pair<区县编码, 区县名称>>
     *
     * 对于直辖市，cityCode="01" 时返回所有区县
     * 对于普通省份，返回指定地级市的所有区县
     */
    suspend fun getCounties(provinceCode: String, cityCode: String): List<Pair<String, String>> = withContext(Dispatchers.IO) {
        cachedCounties[provinceCode]?.get(cityCode)?.let { return@withContext it }

        val nodes = loadAreaCodeData()
        val provinceNode = nodes.find { extractProvinceCode(it.code) == provinceCode }

        val counties = if (provinceNode != null) {
            extractCounties(provinceNode, provinceCode, cityCode)
        } else {
            emptyList()
        }

        cachedCounties.getOrPut(provinceCode) { mutableMapOf() }[cityCode] = counties
        counties
    }

    /**
     * 从assets加载area_code_2024.json
     */
    private fun loadAreaCodeData(): List<AreaCodeNode> {
        cachedData?.let { return it }

        return try {
            val jsonString = context.assets.open("area_code_2024.json").bufferedReader().use { it.readText() }
            val data = json.decodeFromString<List<AreaCodeNode>>(jsonString)
            cachedData = data
            data
        } catch (e: Exception) {
            emptyList()
        }
    }

    /**
     * 判断是否为直辖市
     */
    private fun isDirectCity(provinceCode: String): Boolean {
        return provinceCode in directCities
    }

    /**
     * 提取省级编码 (前2位)
     * 例如: 110000000000 -> "11"
     */
    private fun extractProvinceCode(code: Long): String {
        return (code / 10000000000).toString().padStart(2, '0')
    }

    /**
     * 提取城市编码 (第3-4位)
     * 例如: 110100000000 -> "01"
     */
    private fun extractCityCode(code: Long): String {
        return ((code / 100000000) % 100).toString().padStart(2, '0')
    }

    /**
     * 提取区县编码 (第5-6位)
     * 例如: 110101000000 -> "01"
     */
    private fun extractCountyCode(code: Long): String {
        return ((code / 1000000) % 100).toString().padStart(2, '0')
    }

    /**
     * 从省级节点提取城市列表
     *
     * 对于直辖市：返回一个统一的市级单位（编码为 "01"，名称为 "XX市市辖区"）
     * 对于普通省份：返回所有地级市
     */
    private fun extractCities(
        provinceNode: AreaCodeNode,
        provinceCode: String
    ): List<Pair<String, String>> {
        val cities = mutableListOf<Pair<String, String>>()

        if (isDirectCity(provinceCode)) {
            // 直辖市：返回一个统一的市级单位
            // 编码使用 "01"，名称使用 "XX市市辖区"
            val provinceName = provinceNode.name
            cities.add("01" to "${provinceName}市辖区")
        } else {
            // 普通省份：返回所有地级市
            for (cityLevel in provinceNode.children) {
                if (cityLevel.level == 2) {
                    val cityName = cityLevel.name
                    // 跳过 "市辖区"、"县" 等容器节点，它们是地级市的子节点
                    if (cityName != "市辖区" && cityName != "县") {
                        val cityCode = extractCityCode(cityLevel.code)
                        cities.add(cityCode to cityName)
                    }
                }
            }
        }

        return cities.sortedBy { it.first }
    }

    /**
     * 从省级节点提取指定城市的区县列表
     *
     * 对于直辖市（cityCode="01"）：返回所有区县
     * 对于普通省份：返回指定地级市的所有区县（包括"市辖区"下的区县）
     */
    private fun extractCounties(
        provinceNode: AreaCodeNode,
        provinceCode: String,
        cityCode: String
    ): List<Pair<String, String>> {
        val counties = mutableListOf<Pair<String, String>>()

        if (isDirectCity(provinceCode)) {
            // 直辖市：返回所有区县
            // 直辖市的结构是：省 -> 市辖区 -> 区县
            for (cityLevel in provinceNode.children) {
                if (cityLevel.level == 2) {
                    for (county in cityLevel.children) {
                        if (county.level == 3) {
                            val countyCode = extractCountyCode(county.code)
                            counties.add(countyCode to county.name)
                        }
                    }
                }
            }
        } else {
            // 普通省份：查找指定地级市的区县
            // 结构可能是：省 -> 市 -> 市辖区/县 -> 区县
            // 或者：省 -> 市 -> 区县
            for (cityLevel in provinceNode.children) {
                if (cityLevel.level == 2) {
                    val currentCityCode = extractCityCode(cityLevel.code)
                    val cityName = cityLevel.name

                    // 匹配地级市
                    if (currentCityCode == cityCode && cityName != "市辖区" && cityName != "县") {
                        // 查找该市下的所有区县
                        counties.addAll(extractCountiesFromCityNode(cityLevel))
                    }
                }
            }
        }

        return counties.sortedBy { it.first }
    }

    /**
     * 从市级节点提取所有区县
     * 处理两种情况：
     * 1. 市 -> 市辖区 -> 区县
     * 2. 市 -> 县 -> 区县
     */
    private fun extractCountiesFromCityNode(cityNode: AreaCodeNode): List<Pair<String, String>> {
        val counties = mutableListOf<Pair<String, String>>()

        for (subLevel in cityNode.children) {
            if (subLevel.level == 3) {
                // 直接是区县
                val countyCode = extractCountyCode(subLevel.code)
                counties.add(countyCode to subLevel.name)
            } else if (subLevel.level == 2 && (subLevel.name == "市辖区" || subLevel.name == "县")) {
                // "市辖区" 或 "县" 容器节点，继续查找其子节点
                for (county in subLevel.children) {
                    if (county.level == 3) {
                        val countyCode = extractCountyCode(county.code)
                        counties.add(countyCode to county.name)
                    }
                }
            }
        }

        return counties
    }
}
