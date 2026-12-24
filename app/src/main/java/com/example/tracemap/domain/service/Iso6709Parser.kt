package com.example.tracemap.domain.service

/**
 * 解析 Android 视频元数据中的 ISO 6709 经纬度字符串。
 * 常见格式：
 * - "+25.2740+110.2990/"
 * - "+39.9042+116.4074+45.0/"
 * - "-33.8688+151.2093/"
 */
object Iso6709Parser {
    private val ISO_REGEX = Regex("^([+-]\\d+(?:\\.\\d+)?)([+-]\\d+(?:\\.\\d+)?)(?:[+-]\\d+(?:\\.\\d+)?)?/?$")

    fun parse(raw: String?): Pair<Double, Double>? {
        if (raw.isNullOrBlank()) return null
        val cleaned = raw.trim()
        val match = ISO_REGEX.matchEntire(cleaned) ?: return null
        val lat = match.groupValues[1].toDoubleOrNull() ?: return null
        val lon = match.groupValues[2].toDoubleOrNull() ?: return null
        if (lat < -90.0 || lat > 90.0 || lon < -180.0 || lon > 180.0) return null
        if (lat == 0.0 && lon == 0.0) return null
        return lat to lon
    }
}
