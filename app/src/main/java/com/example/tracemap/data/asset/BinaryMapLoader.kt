package com.example.tracemap.data.asset

import android.content.Context
import android.graphics.Path
import android.graphics.RectF
import com.example.tracemap.domain.model.AdminLevel
import com.example.tracemap.domain.model.MapFeatureData
import com.example.tracemap.presentation.map.renderer.MapProjection
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.nio.ByteBuffer
import java.nio.ByteOrder
import javax.inject.Inject
import javax.inject.Singleton

/**
 * 高速二进制地图加载器（读取预烘焙的 .tmap 文件）。
 * 省级 < 5ms，市级 < 15ms，县级 < 50ms，彻底消除 JSON 解析卡顿和短暂黑屏。
 */
@Singleton
class BinaryMapLoader @Inject constructor(
    @ApplicationContext private val context: Context
) {
    private fun fileNameFor(level: AdminLevel): String = when (level) {
        AdminLevel.PROVINCE -> "map_province.tmap"
        AdminLevel.CITY -> "map_city.tmap"
        AdminLevel.COUNTY -> "map_county.tmap"
    }

    suspend fun loadLevel(level: AdminLevel): List<MapFeatureData> = withContext(Dispatchers.IO) {
        val bytes = context.assets.open(fileNameFor(level)).use { it.readBytes() }
        val buf = ByteBuffer.wrap(bytes).order(ByteOrder.LITTLE_ENDIAN)

        // Verify header: "TMAP" + version + featureCount
        val magic = ByteArray(4)
        buf.get(magic)
        require(String(magic, Charsets.US_ASCII) == "TMAP") { "Invalid .tmap magic header" }
        val version = buf.int
        require(version == 1) { "Unsupported .tmap version: $version" }
        val featureCount = buf.int

        val result = ArrayList<MapFeatureData>(featureCount)
        val scratchPath = RectF()

        for (fIdx in 0 until featureCount) {
            val adminCode = readString(buf)
            val name = readString(buf)
            val shortName = readString(buf)
            val parentProvinceCode = readString(buf)
            val parentCityCode = readString(buf)
            val totalChildCounties = buf.int

            val minLon = buf.float
            val minLat = buf.float
            val maxLon = buf.float
            val maxLat = buf.float
            val labelLon = buf.float
            val labelLat = buf.float
            val areaWeight = buf.float

            val polygonCount = buf.int
            val worldPolygons = ArrayList<List<FloatArray>>(polygonCount)
            val geoPolygons = ArrayList<List<FloatArray>>(polygonCount)
            val path = Path()
            path.fillType = Path.FillType.EVEN_ODD

            var wMinX = Float.POSITIVE_INFINITY
            var wMinY = Float.POSITIVE_INFINITY
            var wMaxX = Float.NEGATIVE_INFINITY
            var wMaxY = Float.NEGATIVE_INFINITY

            for (pIdx in 0 until polygonCount) {
                val ringCount = buf.int
                val wRings = ArrayList<FloatArray>(ringCount)
                val gRings = ArrayList<FloatArray>(ringCount)

                for (rIdx in 0 until ringCount) {
                    val pointCount = buf.int
                    val geoArr = FloatArray(pointCount * 2)
                    val worldArr = FloatArray(pointCount * 2)

                    for (i in 0 until pointCount) {
                        val lon = buf.float
                        val lat = buf.float
                        val wx = MapProjection.lonToWorldX(lon.toDouble())
                        val wy = MapProjection.latToWorldY(lat.toDouble())
                        val idx2 = i * 2
                        geoArr[idx2] = lon
                        geoArr[idx2 + 1] = lat
                        worldArr[idx2] = wx
                        worldArr[idx2 + 1] = wy

                        if (wx < wMinX) wMinX = wx
                        if (wx > wMaxX) wMaxX = wx
                        if (wy < wMinY) wMinY = wy
                        if (wy > wMaxY) wMaxY = wy

                        if (i == 0) {
                            path.moveTo(wx, wy)
                        } else {
                            path.lineTo(wx, wy)
                        }
                    }
                    path.close()
                    wRings.add(worldArr)
                    gRings.add(geoArr)
                }
                worldPolygons.add(wRings)
                geoPolygons.add(gRings)
            }

            if (wMinX.isInfinite()) {
                path.computeBounds(scratchPath, true)
                wMinX = scratchPath.left
                wMinY = scratchPath.top
                wMaxX = scratchPath.right
                wMaxY = scratchPath.bottom
            }

            val labelWX = MapProjection.lonToWorldX(labelLon.toDouble())
            val labelWY = MapProjection.latToWorldY(labelLat.toDouble())

            result.add(
                MapFeatureData(
                    adminCode = adminCode,
                    name = name,
                    shortName = shortName,
                    level = level,
                    parentProvinceCode = parentProvinceCode,
                    parentCityCode = parentCityCode,
                    totalChildCounties = totalChildCounties,
                    minLon = minLon,
                    minLat = minLat,
                    maxLon = maxLon,
                    maxLat = maxLat,
                    labelWorldX = labelWX,
                    labelWorldY = labelWY,
                    areaWeight = areaWeight,
                    worldBounds = RectF(wMinX, wMinY, wMaxX, wMaxY),
                    worldPolygons = worldPolygons,
                    geoPolygons = geoPolygons,
                    worldPath = path
                )
            )
        }
        result
    }

    private fun readString(buf: ByteBuffer): String {
        val len = buf.short.toInt() and 0xFFFF
        if (len == 0) return ""
        val arr = ByteArray(len)
        buf.get(arr)
        return String(arr, Charsets.UTF_8)
    }
}
