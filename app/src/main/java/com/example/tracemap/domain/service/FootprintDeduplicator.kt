package com.example.tracemap.domain.service

import com.example.tracemap.data.service.DiscoveredFootprint
import com.example.tracemap.domain.model.AdminCode
import com.example.tracemap.domain.model.AdminLevel
import com.example.tracemap.domain.model.Footprint
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * 跨来源统一增量去重器（纯 Kotlin，可直接在 JVM 单元测试）。
 *
 * 去重规则：
 * 1. 同一天（yyyy-MM-dd）完全相同的 9 位行政区编码，不重复记录；
 * 2. 同一天若已有更精细的下级足迹（例如已记录“阳朔县”），不再补录同日更粗的“桂林市”或“广西”；
 * 3. 同一次批量扫描里同时出现县/市/省时，优先保留最精细的区县级记录；
 * 4. 不同日期的重复到访正常保留。
 */
object FootprintDeduplicator {

    class ExistingIndex(
        val exactKeys: MutableSet<String> = HashSet(),
        val cityPrefixes: MutableSet<String> = HashSet(),
        val provincePrefixes: MutableSet<String> = HashSet()
    ) {
        fun record(adminCode: String, level: AdminLevel, dayKey: String) {
            val norm = AdminCode.normalizeCode(adminCode)
            if (norm.length != 9) return
            exactKeys.add("$norm|$dayKey")
            when (level) {
                AdminLevel.COUNTY -> {
                    cityPrefixes.add("${norm.substring(0, 7)}|$dayKey")
                    provincePrefixes.add("${norm.substring(0, 5)}|$dayKey")
                }
                AdminLevel.CITY -> {
                    provincePrefixes.add("${norm.substring(0, 5)}|$dayKey")
                }
                AdminLevel.PROVINCE -> Unit
            }
        }

        fun isAlreadyRecorded(adminCode: String, level: AdminLevel, dayKey: String): Boolean {
            val norm = AdminCode.normalizeCode(adminCode)
            if (norm.length != 9) return true
            if ("$norm|$dayKey" in exactKeys) return true
            return when (level) {
                AdminLevel.COUNTY -> false
                AdminLevel.CITY -> "${norm.substring(0, 7)}|$dayKey" in cityPrefixes
                AdminLevel.PROVINCE -> "${norm.substring(0, 5)}|$dayKey" in provincePrefixes
            }
        }
    }

    fun formatDayKey(timestampMillis: Long): String {
        val fmt = SimpleDateFormat("yyyy-MM-dd", Locale.CHINA)
        return fmt.format(Date(timestampMillis))
    }

    fun buildIndex(existing: List<Footprint>): ExistingIndex {
        val index = ExistingIndex()
        val fmt = SimpleDateFormat("yyyy-MM-dd", Locale.CHINA)
        for (fp in existing) {
            val norm = AdminCode.normalizeCode(fp.adminCode)
            if (norm.length != 9) continue
            val level = try {
                AdminCode.fromString(norm).getLevel()
            } catch (_: Exception) {
                fp.level
            }
            val dayKey = fmt.format(Date(fp.visitDate))
            index.record(norm, level, dayKey)
        }
        return index
    }

    /**
     * 从候选项中过滤掉已存在或被同批更精细记录覆盖的项。
     * 按 COUNTY -> CITY -> PROVINCE 顺序处理，保证最精细位置胜出。
     */
    fun filterNew(
        candidates: List<DiscoveredFootprint>,
        existing: List<Footprint>
    ): List<DiscoveredFootprint> {
        val index = buildIndex(existing)
        val sorted = candidates.sortedBy {
            when (it.level) {
                AdminLevel.COUNTY -> 0
                AdminLevel.CITY -> 1
                AdminLevel.PROVINCE -> 2
            }
        }
        val kept = ArrayList<DiscoveredFootprint>(sorted.size)
        for (item in sorted) {
            val norm = AdminCode.normalizeCode(item.adminCode)
            if (norm.length != 9) continue
            val level = try {
                AdminCode.fromString(norm).getLevel()
            } catch (_: Exception) {
                item.level
            }
            if (index.isAlreadyRecorded(norm, level, item.dayKey)) continue
            index.record(norm, level, item.dayKey)
            kept.add(item.copy(adminCode = norm, level = level, alreadyExists = false))
        }
        return kept.sortedByDescending { it.visitDate }
    }
}
