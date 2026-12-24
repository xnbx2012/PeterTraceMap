package com.example.tracemap.data.service

import android.content.ContentUris
import android.content.Context
import android.net.Uri
import android.os.Build
import android.provider.MediaStore
import androidx.exifinterface.media.ExifInterface
import com.example.tracemap.domain.model.AdminCode
import com.example.tracemap.domain.model.AdminLevel
import com.example.tracemap.domain.model.Footprint
import com.example.tracemap.domain.repository.FootprintRepository
import com.example.tracemap.domain.repository.MapRepository
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOn
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import javax.inject.Inject
import javax.inject.Singleton
import kotlin.coroutines.coroutineContext

data class DiscoveredFootprint(
    val adminCode: String,
    val displayName: String,
    val shortName: String,
    val visitDate: Long,
    val dayKey: String,
    val photoCount: Int,
    val alreadyExists: Boolean
)

sealed class ExifScanEvent {
    data class Progress(
        val scanned: Int,
        val total: Int,
        val matchedPhotos: Int,
        val uniquePlaces: Int,
        val latestPlace: String
    ) : ExifScanEvent()

    data class Completed(
        val totalPhotos: Int,
        val matchedPhotos: Int,
        val discovered: List<DiscoveredFootprint>
    ) : ExifScanEvent()

    data class Failed(val message: String) : ExifScanEvent()
}

/**
 * 相册 EXIF 自动扫描服务：
 * - 完全离线匹配（基于空间网格索引反查 2891 个区县）
 * - 自动按“地点 + 日期”合并去重，并识别已存在的足迹记录
 */
@Singleton
class PhotoExifScanner @Inject constructor(
    @ApplicationContext private val context: Context,
    private val mapRepository: MapRepository,
    private val footprintRepository: FootprintRepository
) {
    private val dayFormatter = SimpleDateFormat("yyyy-MM-dd", Locale.CHINA)
    private val exifDateFormatter = SimpleDateFormat("yyyy:MM:dd HH:mm:ss", Locale.CHINA)

    private data class Bucket(
        val adminCode: String,
        val displayName: String,
        val shortName: String,
        val dayKey: String,
        var earliestDate: Long,
        var count: Int
    )

    fun scanAllPhotos(): Flow<ExifScanEvent> = flow {
        try {
            // Ensure county geometry & search paths are ready
            mapRepository.preloadAllLevels()

            val existingKeys = footprintRepository.getAllFootprintsOnce()
                .map { fp ->
                    val norm = AdminCode.normalizeCode(fp.adminCode)
                    val day = synchronized(dayFormatter) { dayFormatter.format(Date(fp.visitDate)) }
                    "$norm|$day"
                }
                .toHashSet()

            val collection: Uri = MediaStore.Images.Media.EXTERNAL_CONTENT_URI
            val projection = arrayOf(
                MediaStore.Images.Media._ID,
                MediaStore.Images.Media.DATE_TAKEN,
                MediaStore.Images.Media.DATE_ADDED,
                MediaStore.Images.Media.MIME_TYPE
            )

            val cursor = context.contentResolver.query(
                collection,
                projection,
                null,
                null,
                "${MediaStore.Images.Media.DATE_ADDED} DESC"
            )

            if (cursor == null) {
                emit(ExifScanEvent.Failed("无法访问系统相册"))
                return@flow
            }

            val buckets = LinkedHashMap<String, Bucket>()
            var total = 0
            var scanned = 0
            var matchedPhotos = 0
            var latestPlace = ""

            cursor.use { c ->
                total = c.count
                val idCol = c.getColumnIndexOrThrow(MediaStore.Images.Media._ID)
                val dateTakenCol = c.getColumnIndexOrThrow(MediaStore.Images.Media.DATE_TAKEN)
                val dateAddedCol = c.getColumnIndexOrThrow(MediaStore.Images.Media.DATE_ADDED)
                val mimeCol = c.getColumnIndexOrThrow(MediaStore.Images.Media.MIME_TYPE)

                if (total == 0) {
                    emit(ExifScanEvent.Completed(0, 0, emptyList()))
                    return@flow
                }

                while (c.moveToNext()) {
                    coroutineContext.ensureActive()
                    scanned++

                    val mime = c.getString(mimeCol) ?: ""
                    if (mime.equals("image/gif", ignoreCase = true) ||
                        mime.equals("image/svg+xml", ignoreCase = true)
                    ) {
                        continue
                    }

                    val id = c.getLong(idCol)
                    val mediaUri = ContentUris.withAppendedId(collection, id)
                    val queryUri = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                        try {
                            MediaStore.setRequireOriginal(mediaUri)
                        } catch (_: Exception) {
                            mediaUri
                        }
                    } else {
                        mediaUri
                    }

                    val coordsAndDate = readExifLocationAndDate(queryUri, mediaUri)
                    if (coordsAndDate != null) {
                        val (lat, lon, exifTime) = coordsAndDate
                        val county = mapRepository.findCountyByLatLon(lat, lon)
                        if (county != null) {
                            matchedPhotos++
                            val mediaTaken = c.getLong(dateTakenCol)
                            val mediaAdded = c.getLong(dateAddedCol) * 1000L
                            val visitTime = when {
                                exifTime > 0L -> exifTime
                                mediaTaken > 0L -> mediaTaken
                                mediaAdded > 0L -> mediaAdded
                                else -> System.currentTimeMillis()
                            }

                            val dayKey = synchronized(dayFormatter) { dayFormatter.format(Date(visitTime)) }
                            val key = "${county.adminCode}|$dayKey"
                            val existingBucket = buckets[key]
                            if (existingBucket != null) {
                                existingBucket.count++
                                if (visitTime < existingBucket.earliestDate) {
                                    existingBucket.earliestDate = visitTime
                                }
                            } else {
                                val fullPath = mapRepository.getDisplayPathForCode(county.adminCode)
                                    ?: county.name
                                buckets[key] = Bucket(
                                    adminCode = county.adminCode,
                                    displayName = fullPath,
                                    shortName = county.name,
                                    dayKey = dayKey,
                                    earliestDate = visitTime,
                                    count = 1
                                )
                                latestPlace = county.name
                            }
                        }
                    }

                    if (scanned == 1 || scanned % 10 == 0 || scanned == total) {
                        emit(
                            ExifScanEvent.Progress(
                                scanned = scanned,
                                total = total,
                                matchedPhotos = matchedPhotos,
                                uniquePlaces = buckets.size,
                                latestPlace = latestPlace
                            )
                        )
                    }
                }
            }

            val discovered = buckets.values
                .sortedByDescending { it.earliestDate }
                .map { b ->
                    DiscoveredFootprint(
                        adminCode = b.adminCode,
                        displayName = b.displayName,
                        shortName = b.shortName,
                        visitDate = b.earliestDate,
                        dayKey = b.dayKey,
                        photoCount = b.count,
                        alreadyExists = existingKeys.contains("${b.adminCode}|${b.dayKey}")
                    )
                }

            emit(
                ExifScanEvent.Completed(
                    totalPhotos = total,
                    matchedPhotos = matchedPhotos,
                    discovered = discovered
                )
            )
        } catch (e: kotlinx.coroutines.CancellationException) {
            throw e
        } catch (e: Exception) {
            emit(ExifScanEvent.Failed(e.message ?: "扫描相册时发生错误"))
        }
    }.flowOn(Dispatchers.IO)

    private fun readExifLocationAndDate(primaryUri: Uri, fallbackUri: Uri): Triple<Double, Double, Long>? {
        fun tryRead(uri: Uri): Triple<Double, Double, Long>? {
            return try {
                context.contentResolver.openInputStream(uri)?.use { stream ->
                    val exif = ExifInterface(stream)
                    val latLng = exif.latLong ?: return null
                    val lat = latLng[0]
                    val lon = latLng[1]
                    if (lat == 0.0 && lon == 0.0) return null
                    val dateStr = exif.getAttribute(ExifInterface.TAG_DATETIME_ORIGINAL)
                        ?: exif.getAttribute(ExifInterface.TAG_DATETIME_DIGITIZED)
                        ?: exif.getAttribute(ExifInterface.TAG_DATETIME)
                    val ts = if (!dateStr.isNullOrBlank()) {
                        try {
                            synchronized(exifDateFormatter) {
                                exifDateFormatter.parse(dateStr)?.time ?: 0L
                            }
                        } catch (_: Exception) {
                            0L
                        }
                    } else 0L
                    Triple(lat, lon, ts)
                }
            } catch (_: Exception) {
                null
            }
        }

        return tryRead(primaryUri) ?: if (primaryUri != fallbackUri) tryRead(fallbackUri) else null
    }

    suspend fun importDiscovered(items: List<DiscoveredFootprint>): Int {
        val toInsert = items
            .filter { !it.alreadyExists }
            .map { d ->
                Footprint(
                    adminCode = d.adminCode,
                    adminName = d.displayName,
                    level = AdminLevel.COUNTY,
                    visitDate = d.visitDate,
                    note = "来自相册自动识别（${d.photoCount}张照片）"
                )
            }
        if (toInsert.isNotEmpty()) {
            footprintRepository.importFootprints(toInsert)
        }
        return toInsert.size
    }
}
