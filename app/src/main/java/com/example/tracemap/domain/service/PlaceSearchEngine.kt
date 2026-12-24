package com.example.tracemap.domain.service

import com.example.tracemap.domain.model.AdminLevel
import com.example.tracemap.domain.model.PlaceSearchItem

/**
 * 纯 Kotlin 地点搜索与自动补全引擎。
 * 用户无需理解省市县层级，只需输入“桂林”、“阳朔”、“朝阳”等关键词，即可实时匹配完整省市县信息。
 */
object PlaceSearchEngine {

    private val POPULAR_SHORT_NAMES = listOf(
        "北京市", "上海市", "广州市", "深圳市", "成都市", "杭州市",
        "西安市", "重庆市", "桂林市", "南京市", "武汉市", "长沙市"
    )

    fun popularPlaces(allItems: List<PlaceSearchItem>): List<PlaceSearchItem> {
        val byName = allItems.filter { it.level != AdminLevel.COUNTY }.associateBy { it.name }
        return POPULAR_SHORT_NAMES.mapNotNull { byName[it] }
    }

    fun search(
        allItems: List<PlaceSearchItem>,
        rawQuery: String,
        limit: Int = 30
    ): List<PlaceSearchItem> {
        val query = rawQuery.trim()
        if (query.isEmpty()) return emptyList()

        val tokens = query.split(Regex("\\s+")).filter { it.isNotBlank() }
        if (tokens.isEmpty()) return emptyList()

        val scored = ArrayList<Pair<Int, PlaceSearchItem>>()

        for (item in allItems) {
            val score = scoreItem(item, tokens, query)
            if (score > 0) {
                scored.add(score to item)
            }
        }

        scored.sortWith(
            compareByDescending<Pair<Int, PlaceSearchItem>> { it.first }
                .thenBy { levelPriority(it.second.level) }
                .thenBy { it.second.displayFullPath.length }
        )

        return scored.take(limit).map { it.second }
    }

    private fun levelPriority(level: AdminLevel): Int = when (level) {
        AdminLevel.CITY -> 0
        AdminLevel.PROVINCE -> 1
        AdminLevel.COUNTY -> 2
    }

    private fun stripAdminSuffix(name: String): String {
        val suffixes = listOf(
            "壮族自治区", "维吾尔自治区", "回族自治区", "自治区", "特别行政区",
            "自治州", "自治县", "自治旗", "地区", "林区", "省", "市", "区", "县", "盟", "旗"
        )
        for (s in suffixes) {
            if (name.endsWith(s) && name.length > s.length + 1) {
                return name.removeSuffix(s)
            }
        }
        return name
    }

    private fun scoreItem(item: PlaceSearchItem, tokens: List<String>, fullQuery: String): Int {
        // Every token must match somewhere in the item's full path or short name
        for (t in tokens) {
            if (!item.displayFullPath.contains(t, ignoreCase = true) &&
                !item.name.contains(t, ignoreCase = true) &&
                !item.shortName.contains(t, ignoreCase = true)
            ) {
                return 0
            }
        }

        val cleanName = stripAdminSuffix(item.name)
        val cleanShort = stripAdminSuffix(item.shortName)
        val cleanQuery = fullQuery.replace(" ", "")

        var score = 10
        when {
            item.name == cleanQuery || item.shortName == cleanQuery -> score += 1000
            cleanName == cleanQuery || cleanShort == cleanQuery -> score += 900
            item.name.startsWith(cleanQuery) || item.shortName.startsWith(cleanQuery) -> score += 600
            item.name.contains(cleanQuery) || item.shortName.contains(cleanQuery) -> score += 350
            item.cityName.contains(cleanQuery) -> score += 160
            item.provinceName.contains(cleanQuery) -> score += 100
            else -> score += 60
        }

        // Slightly boost city & province for short broad queries like "桂林" or "北京"
        if (item.level == AdminLevel.CITY && item.name.startsWith(cleanQuery)) score += 80
        if (item.level == AdminLevel.PROVINCE && item.shortName.startsWith(cleanQuery)) score += 120
        // Boost county if exact match on county name like "阳朔"
        if (item.level == AdminLevel.COUNTY && (cleanName == cleanQuery || item.name == cleanQuery)) score += 180

        return score
    }
}
