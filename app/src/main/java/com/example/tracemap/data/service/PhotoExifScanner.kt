package com.example.tracemap.data.service

import android.content.ContentUris
import android.content.Context
import android.media.MediaMetadataRetriever
import android.net.Uri
import android.os.Build
import android.provider.MediaStore
import androidx.exifinterface.media.ExifInterface
import com.example.tracemap.domain.model.AdminLevel
import com.example.tracemap.domain.model.Footprint
import com.example.tracemap.domain.repository.FootprintRepository
import com.example.tracemap.domain.repository.MapRepository
import com.example.tracemap.domain.service.FootprintDeduplicator
import com.example.tracemap.domain.service.Iso6709Parser
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.withContext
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
    val level: AdminLevel = AdminLevel.COUNTY,
    val visitDate: Long,
    val dayKey: String,
    val photoCount: Int = 0,
    val videoCount: Int = 0,
    val sourceTag: String = "相册",
    val detailNote: String = "",
    val alreadyExists: Boolean = false
) {
    val uniqueKey: String
        get() = "$adminCode|$dayKey"
}

sealed class ExifScanEvent {
    data class Progress(
        val scanned: Int,
        val total: Int,
        val matchedItems: Int,
        val uniquePlaces: Int,
        val latestPlace: String,
        val stageLabel: String = "正在扫描…"
    ) : ExifScanEvent()

    data class Completed(
        val totalScanned: Int,
        val matchedItems: Int,
        val discovered: List<DiscoveredFootprint>,
        val summaryHint: String = "",
        val maxMediaTimestamp: Long = 0L
    ) : ExifScanEvent()

    data class Failed(val message: String) : ExifScanEvent()
}

/**
 * 相册离线增量扫描服务（照片 EXIF + 短视频 ISO 6709 位置元数据）：
 * - 支持传入 sinceAddedSec 只扫描上次之后新增的照片/视频
 * - 使用 FootprintDeduplicator 统一去重，绝不重复导入同一天同一地点
 */
@Singleton
class PhotoExifScanner @Inject constructor(
    @ApplicationContext private val context: Context,
    private val mapRepository: MapRepository,
    private val footprintRepository: FootprintRepository
) {
    private val dayFormatter = SimpleDateFormat("yyyy-MM-dd", Locale.CHINA)
    private val exifDateFormatter = SimpleDateFormat("yyyy:MM:dd HH:mm:ss", Locale.CHINA)
    private val videoDateFormats = listOf(
        SimpleDateFormat("yyyyMMdd'T'HHmmss.SSS'Z'", Locale.US),
        SimpleDateFormat("yyyyMMdd'T'HHmmss'Z'", Locale.US),
        SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss'Z'", Locale.US),
        SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.CHINA)
    )

    private data class Bucket(
        val adminCode: String,
        val displayName: String,
        val shortName: String,
        val dayKey: String,
        var earliestDate: Long,
        var photoCount: Int = 0,
        var videoCount: Int = 0
    )

    fun scanAlbumMedia(
        includeImages: Boolean,
        includeVideos: Boolean,
        sinceAddedSec: Long = 0L
    ): Flow<ExifScanEvent> = flow {
        try {
            mapRepository.preloadAllLevels()

            val existingList = footprintRepository.getAllFootprintsOnce()
            val existingIndex = FootprintDeduplicator.buildIndex(existingList)

            val buckets = LinkedHashMap<String, Bucket>()
            var scanned = 0
            var matched = 0
            var latestPlace = ""

            val isIncremental = sinceAddedSec > 0L
            val safeSinceSec = (sinceAddedSec - 120L).coerceAtLeast(0L)
            val selection = if (isIncremental) "${MediaStore.MediaColumns.DATE_ADDED} >= ?" else null
            val selectionArgs = if (isIncremental) arrayOf(safeSinceSec.toString()) else null

            val imageCursor = if (includeImages) {
                context.contentResolver.query(
                    MediaStore.Images.Media.EXTERNAL_CONTENT_URI,
                    arrayOf(
                        MediaStore.Images.Media._ID,
                        MediaStore.Images.Media.DATE_TAKEN,
                        MediaStore.Images.Media.DATE_ADDED,
                        MediaStore.Images.Media.MIME_TYPE
                    ),
                    selection,
                    selectionArgs,
                    "${MediaStore.Images.Media.DATE_ADDED} DESC"
                )
            } else null

            val videoCursor = if (includeVideos) {
                context.contentResolver.query(
                    MediaStore.Video.Media.EXTERNAL_CONTENT_URI,
                    arrayOf(
                        MediaStore.Video.Media._ID,
                        MediaStore.Video.Media.DATE_TAKEN,
                        MediaStore.Video.Media.DATE_ADDED
                    ),
                    selection,
                    selectionArgs,
                    "${MediaStore.Video.Media.DATE_ADDED} DESC"
                )
            } else null

            val totalImages = imageCursor?.count ?: 0
            val totalVideos = videoCursor?.count ?: 0
            val grandTotal = totalImages + totalVideos
            val scanStartSec = System.currentTimeMillis() / 1000L

            if (grandTotal == 0) {
                imageCursor?.close()
                videoCursor?.close()
                val msg = if (isIncremental) "上次扫描后没有新增的照片或视频" else "相册里没有找到可扫描的照片或视频"
                emit(ExifScanEvent.Completed(0, 0, emptyList(), msg, maxMediaTimestamp = scanStartSec))
                return@flow
            }

            // 1. Scan Photos
            imageCursor?.use { c ->
                val idCol = c.getColumnIndexOrThrow(MediaStore.Images.Media._ID)
                val dateTakenCol = c.getColumnIndexOrThrow(MediaStore.Images.Media.DATE_TAKEN)
                val dateAddedCol = c.getColumnIndexOrThrow(MediaStore.Images.Media.DATE_ADDED)
                val mimeCol = c.getColumnIndexOrThrow(MediaStore.Images.Media.MIME_TYPE)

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
                    val mediaUri = ContentUris.withAppendedId(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, id)
                    val queryUri = requireOriginalIfPossible(mediaUri)

                    val coordsAndDate = readExifLocationAndDate(queryUri, mediaUri)
                    if (coordsAndDate != null) {
                        val (lat, lon, exifTime) = coordsAndDate
                        val county = mapRepository.findCountyByLatLon(lat, lon)
                        if (county != null) {
                            matched++
                            val visitTime = pickTimestamp(exifTime, c.getLong(dateTakenCol), c.getLong(dateAddedCol) * 1000L)
                            val dayKey = synchronized(dayFormatter) { dayFormatter.format(Date(visitTime)) }
                            val key = "${county.adminCode}|$dayKey"
                            val existing = buckets[key]
                            if (existing != null) {
                                existing.photoCount++
                                if (visitTime < existing.earliestDate) existing.earliestDate = visitTime
                            } else {
                                val fullPath = mapRepository.getDisplayPathForCode(county.adminCode) ?: county.name
                                buckets[key] = Bucket(county.adminCode, fullPath, county.name, dayKey, visitTime, photoCount = 1)
                                latestPlace = county.name
                            }
                        }
                    }

                    if (scanned == 1 || scanned % 10 == 0 || scanned == grandTotal) {
                        emit(
                            ExifScanEvent.Progress(
                                scanned = scanned,
                                total = grandTotal,
                                matchedItems = matched,
                                uniquePlaces = buckets.size,
                                latestPlace = latestPlace,
                                stageLabel = if (isIncremental) "正在检查新增照片…" else "正在检查照片…"
                            )
                        )
                    }
                }
            }

            // 2. Scan Videos
            videoCursor?.use { c ->
                val idCol = c.getColumnIndexOrThrow(MediaStore.Video.Media._ID)
                val dateTakenCol = c.getColumnIndexOrThrow(MediaStore.Video.Media.DATE_TAKEN)
                val dateAddedCol = c.getColumnIndexOrThrow(MediaStore.Video.Media.DATE_ADDED)

                while (c.moveToNext()) {
                    coroutineContext.ensureActive()
                    scanned++

                    val id = c.getLong(idCol)
                    val mediaUri = ContentUris.withAppendedId(MediaStore.Video.Media.EXTERNAL_CONTENT_URI, id)
                    val queryUri = requireOriginalIfPossible(mediaUri)

                    val coordsAndDate = readVideoLocationAndDate(queryUri, mediaUri)
                    if (coordsAndDate != null) {
                        val (lat, lon, videoTime) = coordsAndDate
                        val county = mapRepository.findCountyByLatLon(lat, lon)
                        if (county != null) {
                            matched++
                            val visitTime = pickTimestamp(videoTime, c.getLong(dateTakenCol), c.getLong(dateAddedCol) * 1000L)
                            val dayKey = synchronized(dayFormatter) { dayFormatter.format(Date(visitTime)) }
                            val key = "${county.adminCode}|$dayKey"
                            val existing = buckets[key]
                            if (existing != null) {
                                existing.videoCount++
                                if (visitTime < existing.earliestDate) existing.earliestDate = visitTime
                            } else {
                                val fullPath = mapRepository.getDisplayPathForCode(county.adminCode) ?: county.name
                                buckets[key] = Bucket(county.adminCode, fullPath, county.name, dayKey, visitTime, videoCount = 1)
                                latestPlace = county.name
                            }
                        }
                    }

                    if (scanned % 5 == 0 || scanned == grandTotal) {
                        emit(
                            ExifScanEvent.Progress(
                                scanned = scanned,
                                total = grandTotal,
                                matchedItems = matched,
                                uniquePlaces = buckets.size,
                                latestPlace = latestPlace,
                                stageLabel = if (isIncremental) "正在检查新增短视频…" else "正在检查短视频…"
                            )
                        )
                    }
                }
            }

            val discovered = buckets.values
                .sortedByDescending { it.earliestDate }
                .map { b ->
                    val parts = mutableListOf<String>()
                    if (b.photoCount > 0) parts.add("${b.photoCount}张照片")
                    if (b.videoCount > 0) parts.add("${b.videoCount}段视频")
                    val mediaSummary = parts.joinToString(" · ")
                    DiscoveredFootprint(
                        adminCode = b.adminCode,
                        displayName = b.displayName,
                        shortName = b.shortName,
                        level = AdminLevel.COUNTY,
                        visitDate = b.earliestDate,
                        dayKey = b.dayKey,
                        photoCount = b.photoCount,
                        videoCount = b.videoCount,
                        sourceTag = "相册",
                        detailNote = if (mediaSummary.isNotEmpty()) "来自相册自动识别（$mediaSummary）" else "来自相册自动识别",
                        alreadyExists = existingIndex.isAlreadyRecorded(b.adminCode, AdminLevel.COUNTY, b.dayKey)
                    )
                }
                .sortedBy { it.alreadyExists }

            val newCount = discovered.count { !it.alreadyExists }
            val hint = buildString {
                append(if (isIncremental) "增量检查 " else "共检查 ")
                if (totalImages > 0) append("${totalImages} 张照片")
                if (totalImages > 0 && totalVideos > 0) append("和 ")
                if (totalVideos > 0) append("${totalVideos} 段视频")
                append("，发现 $newCount 条新足迹")
            }

            emit(
                ExifScanEvent.Completed(
                    totalScanned = grandTotal,
                    matchedItems = matched,
                    discovered = discovered,
                    summaryHint = hint,
                    maxMediaTimestamp = scanStartSec
                )
            )
        } catch (e: kotlinx.coroutines.CancellationException) {
            throw e
        } catch (e: Exception) {
            emit(ExifScanEvent.Failed(e.message ?: "扫描相册时发生错误"))
        }
    }.flowOn(Dispatchers.IO)

    /** 供启动后台自动增量同步调用：返回尚未记录的新增足迹。 */
    suspend fun scanAlbumIncrementalOnce(
        includeImages: Boolean,
        includeVideos: Boolean,
        sinceAddedSec: Long
    ): Pair<List<DiscoveredFootprint>, Long> = withContext(Dispatchers.IO) {
        var result = emptyList<DiscoveredFootprint>()
        var ts = System.currentTimeMillis() / 1000L
        scanAlbumMedia(includeImages, includeVideos, sinceAddedSec).collect { ev ->
            if (ev is ExifScanEvent.Completed) {
                result = ev.discovered.filter { !it.alreadyExists }
                if (ev.maxMediaTimestamp > 0L) ts = ev.maxMediaTimestamp
            }
        }
        result to ts
    }

    private fun requireOriginalIfPossible(uri: Uri): Uri {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            try {
                MediaStore.setRequireOriginal(uri)
            } catch (_: Exception) {
                uri
            }
        } else {
            uri
        }
    }

    private fun pickTimestamp(metaTime: Long, mediaTaken: Long, mediaAdded: Long): Long {
        return when {
            metaTime > 0L -> metaTime
            mediaTaken > 0L -> mediaTaken
            mediaAdded > 0L -> mediaAdded
            else -> System.currentTimeMillis()
        }
    }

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

    private fun readVideoLocationAndDate(primaryUri: Uri, fallbackUri: Uri): Triple<Double, Double, Long>? {
        fun tryRead(uri: Uri): Triple<Double, Double, Long>? {
            val retriever = MediaMetadataRetriever()
            return try {
                retriever.setDataSource(context, uri)
                val locStr = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_LOCATION)
                val latLon = Iso6709Parser.parse(locStr) ?: return null
                val dateStr = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DATE)
                val ts = parseVideoDate(dateStr)
                Triple(latLon.first, latLon.second, ts)
            } catch (_: Exception) {
                null
            } finally {
                try {
                    retriever.release()
                } catch (_: Exception) {
                }
            }
        }

        return tryRead(primaryUri) ?: if (primaryUri != fallbackUri) tryRead(fallbackUri) else null
    }

    private fun parseVideoDate(raw: String?): Long {
        if (raw.isNullOrBlank()) return 0L
        val cleaned = raw.trim()
        for (fmt in videoDateFormats) {
            try {
                val parsed = synchronized(fmt) { fmt.parse(cleaned)?.time }
                if (parsed != null && parsed > 0L) return parsed
            } catch (_: Exception) {
            }
        }
        return 0L
    }

    /** 写入前强制再走一遍统一去重器，保证绝不重复入库。 */
    suspend fun importDiscovered(items: List<DiscoveredFootprint>): Int = withContext(Dispatchers.IO) {
        val existing = footprintRepository.getAllFootprintsOnce()
        val genuinelyNew = FootprintDeduplicator.filterNew(items, existing)
        val toInsert = genuinelyNew.map { d ->
            Footprint(
                adminCode = d.adminCode,
                adminName = d.displayName,
                level = d.level,
                visitDate = d.visitDate,
                note = d.detailNote.ifBlank { "来自${d.sourceTag}自动识别" }
            )
        }
        if (toInsert.isNotEmpty()) {
            footprintRepository.importFootprints(toInsert)
        }
        toInsert.size
    }
}
