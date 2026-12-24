package com.example.tracemap.data.service

import android.content.Context
import android.net.Uri
import android.provider.CalendarContract
import com.example.tracemap.domain.repository.FootprintRepository
import com.example.tracemap.domain.repository.MapRepository
import com.example.tracemap.domain.service.FootprintDeduplicator
import com.example.tracemap.domain.service.TravelTextExtractor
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

/**
 * 离线增量扫描出行记录（完全本地解析，绝不上传隐私）：
 * 1. 出行与运营商欢迎短信（12306、航班、酒店、景区、移动/联通/电信漫游欢迎语）
 * 2. 系统日历行程（华为/小米/OPPO/vivo 等自动同步的火车、机票、酒店日程）
 */
@Singleton
class TravelRecordScanner @Inject constructor(
    @ApplicationContext private val context: Context,
    private val mapRepository: MapRepository,
    private val footprintRepository: FootprintRepository
) {
    private val dayFormatter = SimpleDateFormat("yyyy-MM-dd", Locale.CHINA)

    private suspend fun buildIndexAndExisting(): Pair<TravelTextExtractor.PlaceIndex, FootprintDeduplicator.ExistingIndex> {
        val items = mapRepository.getPlaceSearchItems()
        val index = TravelTextExtractor.PlaceIndex(items)
        val existingIndex = FootprintDeduplicator.buildIndex(footprintRepository.getAllFootprintsOnce())
        return index to existingIndex
    }

    fun scanSms(sinceMillis: Long = 0L): Flow<ExifScanEvent> = flow {
        try {
            val (index, existingIndex) = buildIndexAndExisting()
            val smsUri = Uri.parse("content://sms/inbox")
            val isIncremental = sinceMillis > 0L
            val safeSince = (sinceMillis - 120_000L).coerceAtLeast(0L)
            val selection = if (isIncremental) "date >= ?" else null
            val selectionArgs = if (isIncremental) arrayOf(safeSince.toString()) else null
            val scanStartMs = System.currentTimeMillis()

            val cursor = context.contentResolver.query(
                smsUri,
                arrayOf("body", "date"),
                selection,
                selectionArgs,
                "date DESC"
            )

            if (cursor == null) {
                emit(ExifScanEvent.Failed("无法读取短信收件箱，请确认已开启短信权限"))
                return@flow
            }

            val discoveredMap = LinkedHashMap<String, DiscoveredFootprint>()
            var total = 0
            var scanned = 0
            var matched = 0
            var latestPlace = ""

            cursor.use { c ->
                total = c.count
                if (total == 0) {
                    val msg = if (isIncremental) "上次扫描后没有新增短信" else "短信收件箱为空"
                    emit(ExifScanEvent.Completed(0, 0, emptyList(), msg, maxMediaTimestamp = scanStartMs))
                    return@flow
                }
                val bodyCol = c.getColumnIndexOrThrow("body")
                val dateCol = c.getColumnIndexOrThrow("date")

                while (c.moveToNext()) {
                    coroutineContext.ensureActive()
                    scanned++

                    val body = c.getString(bodyCol) ?: continue
                    val receivedMillis = c.getLong(dateCol)

                    val hits = TravelTextExtractor.extractFromSms(body, receivedMillis, index)
                    if (hits.isNotEmpty()) {
                        for (hit in hits) {
                            val dayKey = synchronized(dayFormatter) { dayFormatter.format(Date(hit.travelDateMillis)) }
                            val key = "${hit.place.adminCode}|$dayKey"
                            if (!discoveredMap.containsKey(key)) {
                                matched++
                                latestPlace = hit.place.shortName
                                val already = existingIndex.isAlreadyRecorded(hit.place.adminCode, hit.place.level, dayKey)
                                discoveredMap[key] = DiscoveredFootprint(
                                    adminCode = hit.place.adminCode,
                                    displayName = hit.place.displayFullPath,
                                    shortName = hit.place.shortName,
                                    level = hit.place.level,
                                    visitDate = hit.travelDateMillis,
                                    dayKey = dayKey,
                                    sourceTag = hit.sourceLabel,
                                    detailNote = "来自${hit.sourceLabel}自动识别",
                                    alreadyExists = already
                                )
                            }
                        }
                    }

                    if (scanned == 1 || scanned % 40 == 0 || scanned == total) {
                        emit(
                            ExifScanEvent.Progress(
                                scanned = scanned,
                                total = total,
                                matchedItems = matched,
                                uniquePlaces = discoveredMap.size,
                                latestPlace = latestPlace,
                                stageLabel = if (isIncremental) "正在检查新增短信…" else "正在本地分析短信…"
                            )
                        )
                    }
                }
            }

            val discovered = discoveredMap.values
                .sortedWith(compareBy<DiscoveredFootprint> { it.alreadyExists }.thenByDescending { it.visitDate })
            val newCount = discovered.count { !it.alreadyExists }
            val hint = (if (isIncremental) "增量检查 " else "共检查 ") +
                "$total 条短信，发现 $newCount 条新足迹"

            emit(
                ExifScanEvent.Completed(
                    totalScanned = total,
                    matchedItems = matched,
                    discovered = discovered,
                    summaryHint = hint,
                    maxMediaTimestamp = scanStartMs
                )
            )
        } catch (e: kotlinx.coroutines.CancellationException) {
            throw e
        } catch (e: SecurityException) {
            emit(ExifScanEvent.Failed("没有读取短信的权限，请在系统设置中允许后再试"))
        } catch (e: Exception) {
            emit(ExifScanEvent.Failed(e.message ?: "扫描短信时发生错误"))
        }
    }.flowOn(Dispatchers.IO)

    fun scanCalendar(sinceMillis: Long = 0L): Flow<ExifScanEvent> = flow {
        try {
            val (index, existingIndex) = buildIndexAndExisting()
            val scanStartMs = System.currentTimeMillis()
            val upperBoundMs = scanStartMs + 12 * 3600_000L // Never record far-future trips yet
            val isIncremental = sinceMillis > 0L
            val safeSince = (sinceMillis - 7 * 86_400_000L).coerceAtLeast(0L)

            val selection = if (isIncremental) {
                "${CalendarContract.Events.DTSTART} >= ? AND ${CalendarContract.Events.DTSTART} <= ?"
            } else {
                "${CalendarContract.Events.DTSTART} <= ?"
            }
            val selectionArgs = if (isIncremental) {
                arrayOf(safeSince.toString(), upperBoundMs.toString())
            } else {
                arrayOf(upperBoundMs.toString())
            }

            val cursor = context.contentResolver.query(
                CalendarContract.Events.CONTENT_URI,
                arrayOf(
                    CalendarContract.Events.TITLE,
                    CalendarContract.Events.EVENT_LOCATION,
                    CalendarContract.Events.DTSTART
                ),
                selection,
                selectionArgs,
                "${CalendarContract.Events.DTSTART} DESC"
            )

            if (cursor == null) {
                emit(ExifScanEvent.Failed("无法读取系统日历，请确认已开启日历权限"))
                return@flow
            }

            val discoveredMap = LinkedHashMap<String, DiscoveredFootprint>()
            var total = 0
            var scanned = 0
            var matched = 0
            var latestPlace = ""

            cursor.use { c ->
                total = c.count
                if (total == 0) {
                    val msg = if (isIncremental) "上次扫描后没有新增日历行程" else "日历中没有找到已发生的日程"
                    emit(ExifScanEvent.Completed(0, 0, emptyList(), msg, maxMediaTimestamp = scanStartMs))
                    return@flow
                }
                val titleCol = c.getColumnIndexOrThrow(CalendarContract.Events.TITLE)
                val locCol = c.getColumnIndexOrThrow(CalendarContract.Events.EVENT_LOCATION)
                val startCol = c.getColumnIndexOrThrow(CalendarContract.Events.DTSTART)

                while (c.moveToNext()) {
                    coroutineContext.ensureActive()
                    scanned++

                    val title = c.getString(titleCol).orEmpty()
                    val location = c.getString(locCol).orEmpty()
                    val startMillis = c.getLong(startCol)
                    if (startMillis <= 0L) continue

                    val hits = TravelTextExtractor.extractFromCalendar(title, location, startMillis, index)
                    for (hit in hits) {
                        val dayKey = synchronized(dayFormatter) { dayFormatter.format(Date(hit.travelDateMillis)) }
                        val key = "${hit.place.adminCode}|$dayKey"
                        if (!discoveredMap.containsKey(key)) {
                            matched++
                            latestPlace = hit.place.shortName
                            val safeTitle = title.take(24)
                            val already = existingIndex.isAlreadyRecorded(hit.place.adminCode, hit.place.level, dayKey)
                            discoveredMap[key] = DiscoveredFootprint(
                                adminCode = hit.place.adminCode,
                                displayName = hit.place.displayFullPath,
                                shortName = hit.place.shortName,
                                level = hit.place.level,
                                visitDate = hit.travelDateMillis,
                                dayKey = dayKey,
                                sourceTag = "系统日历",
                                detailNote = if (safeTitle.isNotBlank()) "来自日历：$safeTitle" else "来自系统日历行程",
                                alreadyExists = already
                            )
                        }
                    }

                    if (scanned == 1 || scanned % 20 == 0 || scanned == total) {
                        emit(
                            ExifScanEvent.Progress(
                                scanned = scanned,
                                total = total,
                                matchedItems = matched,
                                uniquePlaces = discoveredMap.size,
                                latestPlace = latestPlace,
                                stageLabel = if (isIncremental) "正在检查新增行程…" else "正在整理日历行程…"
                            )
                        )
                    }
                }
            }

            val discovered = discoveredMap.values
                .sortedWith(compareBy<DiscoveredFootprint> { it.alreadyExists }.thenByDescending { it.visitDate })
            val newCount = discovered.count { !it.alreadyExists }
            val hint = (if (isIncremental) "增量检查 " else "共检查 ") +
                "$total 条日程，发现 $newCount 条新足迹"

            emit(
                ExifScanEvent.Completed(
                    totalScanned = total,
                    matchedItems = matched,
                    discovered = discovered,
                    summaryHint = hint,
                    maxMediaTimestamp = scanStartMs
                )
            )
        } catch (e: kotlinx.coroutines.CancellationException) {
            throw e
        } catch (e: SecurityException) {
            emit(ExifScanEvent.Failed("没有读取日历的权限，请在系统设置中允许后再试"))
        } catch (e: Exception) {
            emit(ExifScanEvent.Failed(e.message ?: "扫描日历时发生错误"))
        }
    }.flowOn(Dispatchers.IO)

    suspend fun scanSmsIncrementalOnce(sinceMillis: Long): Pair<List<DiscoveredFootprint>, Long> =
        withContext(Dispatchers.IO) {
            var result = emptyList<DiscoveredFootprint>()
            var ts = System.currentTimeMillis()
            scanSms(sinceMillis).collect { ev ->
                if (ev is ExifScanEvent.Completed) {
                    result = ev.discovered.filter { !it.alreadyExists }
                    if (ev.maxMediaTimestamp > 0L) ts = ev.maxMediaTimestamp
                }
            }
            result to ts
        }

    suspend fun scanCalendarIncrementalOnce(sinceMillis: Long): Pair<List<DiscoveredFootprint>, Long> =
        withContext(Dispatchers.IO) {
            var result = emptyList<DiscoveredFootprint>()
            var ts = System.currentTimeMillis()
            scanCalendar(sinceMillis).collect { ev ->
                if (ev is ExifScanEvent.Completed) {
                    result = ev.discovered.filter { !it.alreadyExists }
                    if (ev.maxMediaTimestamp > 0L) ts = ev.maxMediaTimestamp
                }
            }
            result to ts
        }
}
