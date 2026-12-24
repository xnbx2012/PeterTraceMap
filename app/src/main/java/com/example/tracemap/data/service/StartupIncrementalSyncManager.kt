package com.example.tracemap.data.service

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.content.ContextCompat
import com.example.tracemap.data.preferences.UserPreferencesRepository
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import javax.inject.Inject
import javax.inject.Singleton

/**
 * 每次打开 App 自动执行静默增量扫描（仅扫已授权来源，绝不弹窗骚扰）：
 * - 自动增量识别新增的照片/短视频、出行/欢迎短信、日历行程
 * - 所有来源汇总后通过统一去重器过滤，已记录过的绝不重复写入
 */
@Singleton
class StartupIncrementalSyncManager @Inject constructor(
    @ApplicationContext private val context: Context,
    private val prefs: UserPreferencesRepository,
    private val photoExifScanner: PhotoExifScanner,
    private val travelRecordScanner: TravelRecordScanner
) {
    private val mutex = Mutex()
    private val _syncEvents = MutableSharedFlow<String>(extraBufferCapacity = 2)
    val syncEvents: SharedFlow<String> = _syncEvents.asSharedFlow()

    @Volatile
    private var lastRunAtMillis: Long = 0L

    private fun isGranted(permission: String): Boolean {
        return ContextCompat.checkSelfPermission(context, permission) == PackageManager.PERMISSION_GRANTED
    }

    suspend fun runIncrementalSyncIfAllowed() = withContext(Dispatchers.IO) {
        if (!prefs.autoSyncOnLaunchEnabled.value) return@withContext
        val now = System.currentTimeMillis()
        if (now - lastRunAtMillis < COOLDOWN_MS) return@withContext

        if (!mutex.tryLock()) return@withContext
        try {
            lastRunAtMillis = now

            val canImages = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                isGranted(Manifest.permission.READ_MEDIA_IMAGES)
            } else {
                isGranted(Manifest.permission.READ_EXTERNAL_STORAGE)
            }
            val canVideos = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                isGranted(Manifest.permission.READ_MEDIA_VIDEO)
            } else {
                isGranted(Manifest.permission.READ_EXTERNAL_STORAGE)
            }
            val canSms = isGranted(Manifest.permission.READ_SMS)
            val canCalendar = isGranted(Manifest.permission.READ_CALENDAR)

            if (!canImages && !canVideos && !canSms && !canCalendar) return@withContext

            val candidates = ArrayList<DiscoveredFootprint>()
            var anyScanned = false

            if (canImages || canVideos) {
                anyScanned = true
                val (items, ts) = photoExifScanner.scanAlbumIncrementalOnce(
                    includeImages = canImages,
                    includeVideos = canVideos,
                    sinceAddedSec = prefs.lastAlbumScanSec
                )
                candidates.addAll(items)
                if (ts > 0L) prefs.setLastAlbumScanSec(ts)
            }

            if (canSms) {
                anyScanned = true
                val (items, ts) = travelRecordScanner.scanSmsIncrementalOnce(
                    sinceMillis = prefs.lastSmsScanMillis
                )
                candidates.addAll(items)
                if (ts > 0L) prefs.setLastSmsScanMillis(ts)
            }

            if (canCalendar) {
                anyScanned = true
                val (items, ts) = travelRecordScanner.scanCalendarIncrementalOnce(
                    sinceMillis = prefs.lastCalendarScanMillis
                )
                candidates.addAll(items)
                if (ts > 0L) prefs.setLastCalendarScanMillis(ts)
            }

            if (!anyScanned) return@withContext

            val addedCount = if (candidates.isNotEmpty()) {
                photoExifScanner.importDiscovered(candidates)
            } else 0

            val timeStr = SimpleDateFormat("MM-dd HH:mm", Locale.CHINA).format(Date(now))
            val summary = if (addedCount > 0) {
                "上次同步 $timeStr · 新增 $addedCount 条足迹"
            } else {
                "上次同步 $timeStr · 暂无新增"
            }
            prefs.setLastAutoSyncSummary(summary)

            if (addedCount > 0) {
                val sample = candidates.firstOrNull()?.shortName.orEmpty()
                val msg = if (sample.isNotBlank()) {
                    "已自动为您新增 $addedCount 条足迹（如 $sample）"
                } else {
                    "已自动为您新增 $addedCount 条足迹"
                }
                _syncEvents.tryEmit(msg)
            }
        } catch (_: Exception) {
            // Silent background sync; never crash or annoy user on launch
        } finally {
            mutex.unlock()
        }
    }

    companion object {
        private const val COOLDOWN_MS = 60_000L // 1 minute cooldown across rapid resumes
    }
}
