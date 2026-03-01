package com.example.tracemap.domain.model

import kotlinx.serialization.Serializable
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject

/**
 * GeoJSON FeatureCollection
 */
@Serializable
data class GeoJsonCollection(
    val type: String = "FeatureCollection",
    val features: List<Feature>
)

/**
 * GeoJSON Feature
 */
@Serializable
data class Feature(
    val type: String = "Feature",
    val properties: JsonObject,
    val geometry: Geometry
) {
    /**
     * 获取行政区划名称
     */
    fun getName(): String {
        return properties["name"]?.toString()?.replace("\"", "") ?: ""
    }

    /**
     * 获取行政区划编码
     * 返回格式: 156 + 2位省 + 2位市 + 2位县 = 12位
     */
    fun getAdminCode(): String {
        // 尝试多种可能的属性名
        val rawCode = properties["gb"]?.toString()  // 优先使用 gb 属性，格式如 "156410000"
            ?: properties["adcode"]?.toString()
            ?: properties["adminCode"]?.toString()
            ?: properties["code"]?.toString()
            ?: return ""

        val cleanedCode = rawCode.replace("\"", "")

        // 转换为12位标准格式: 156 + 2位省 + 2位市 + 2位县
        return when {
            cleanedCode.isEmpty() -> ""
            cleanedCode.length == 12 -> cleanedCode  // 已经是正确格式
            cleanedCode.length == 9 -> {
                // gb 格式: 156410000 (省级), 156441400 (市级), 156420704 (县级)
                // 需要解析并转换为标准12位格式
                val country = cleanedCode.substring(0, 3)  // 156
                val province = cleanedCode.substring(3, 5)  // 省级代码
                val city = if (cleanedCode.length >= 7) cleanedCode.substring(5, 7) else "00"  // 市级代码
                val county = if (cleanedCode.length >= 9) cleanedCode.substring(7, 9) else "00"  // 县级代码
                "$country$province$city$county"  // 重组为12位
            }
            cleanedCode.length == 6 -> {
                // 省级编码: 156410 -> 156410000000
                cleanedCode + "000000"
            }
            else -> cleanedCode
        }
    }
}

/**
 * GeoJSON Geometry
 */
@Serializable
data class Geometry(
    val type: String,
    val coordinates: JsonElement
) {
    /**
     * 判断是否为多边形类型
     */
    fun isPolygon(): Boolean = type == "Polygon"

    /**
     * 判断是否为多多边形类型
     */
    fun isMultiPolygon(): Boolean = type == "MultiPolygon"

    /**
     * 获取多边形坐标列表
     * 返回: List<List<List<List<Double>>>> 即 List<Polygon> 其中 Polygon = List<Ring> 其中 Ring = List<Coordinate> 其中 Coordinate = List<Double>
     */
    fun getPolygonCoordinates(): List<List<List<List<Double>>>> {
        return when {
            isMultiPolygon() -> {
                // MultiPolygon: [[[ [x,y], [x,y] ]], [[[ [x,y], [x,y] ]]]
                val multiPolygon = coordinates as JsonArray
                multiPolygon.map { polygon ->
                    val polygonArray = polygon as JsonArray
                    polygonArray.map { ring ->
                        val ringArray = ring as JsonArray
                        ringArray.map { coord ->
                            val coordArray = coord as JsonArray
                            listOf(
                                coordArray[0].toString().toDouble(),
                                coordArray[1].toString().toDouble()
                            )
                        }
                    }
                }
            }
            isPolygon() -> {
                // Polygon: [[[ [x,y], [x,y] ]]]
                val polygon = coordinates as JsonArray
                listOf(
                    polygon.map { ring ->
                        val ringArray = ring as JsonArray
                        ringArray.map { coord ->
                            val coordArray = coord as JsonArray
                            listOf(
                                coordArray[0].toString().toDouble(),
                                coordArray[1].toString().toDouble()
                            )
                        }
                    }
                )
            }
            else -> emptyList<List<List<List<Double>>>>()
        }
    }

    /**
     * 获取边界框
     */
    fun getBounds(): Bounds? {
        val coords = getPolygonCoordinates()
        if (coords.isEmpty()) return null

        var minLon = Double.MAX_VALUE
        var maxLon = Double.MIN_VALUE
        var minLat = Double.MAX_VALUE
        var maxLat = Double.MIN_VALUE

        for (polygon in coords) {
            for (ring in polygon) {
                // ring is List<List<Double>> where each element is [lon, lat]
                for (coord in ring) {
                    val lon = coord[0]
                    val lat = coord[1]
                    minLon = minOf(minLon, lon)
                    maxLon = maxOf(maxLon, lon)
                    minLat = minOf(minLat, lat)
                    maxLat = maxOf(maxLat, lat)
                }
            }
        }

        return Bounds(minLon, minLat, maxLon, maxLat)
    }
}

/**
 * 边界框
 */
data class Bounds(
    val minLon: Double,
    val minLat: Double,
    val maxLon: Double,
    val maxLat: Double
) {
    val center: Pair<Double, Double>
        get() = Pair((minLon + maxLon) / 2, (minLat + maxLat) / 2)

    val width: Double
        get() = maxLon - minLon

    val height: Double
        get() = maxLat - minLat
}
