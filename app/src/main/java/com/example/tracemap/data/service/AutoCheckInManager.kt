package com.example.tracemap.data.service

import android.Manifest
import android.annotation.SuppressLint
import android.app.NotificationChannel
import android.app.NotificationManager
import android.content.Context
import android.content.pm.PackageManager
import android.location.Location
import android.location.LocationManager
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import com.example.tracemap.R
import com.example.tracemap.data.preferences.UserPreferencesRepository
import com.example.tracemap.domain.model.AdminCode
import com.example.tracemap.domain.model.AdminLevel
import com.example.tracemap.domain.model.Footprint
import com.example.tracemap.domain.repository.FootprintRepository
import com.example.tracemap.domain.repository.MapRepository
import com.example.tracemap.domain.service.FootprintDeduplicator
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.concurrent.TimeUnit
import javax.inject.Inject
import javax.inject.Singleton
import kotlin.coroutines.resume

sealed class AutoCheckInOutcome {
    data class Recorded(val placeName: String) : AutoCheckInOutcome()
    data class AlreadyHere(val placeName: String) : AutoCheckInOutcome()
    object NoPermission : AutoCheckInOutcome()
    object NoLocation : AutoCheckInOutcome()
    object Disabled : AutoCheckInOutcome()
}

/**
 * 低功耗“跨城自动打卡”管理器：
 * - 仅使用基站 / Wi-Fi 粗略网络定位（ACCESS_COARSE_LOCATION），几乎不耗电
 * - 每 4 小时后台自动检查一次（进入新县/区自动记录并发送温和通知）
 */
@Singleton
class AutoCheckInManager @Inject constructor(
    @ApplicationContext private val context: Context,
    private val mapRepository: MapRepository,
    private val footprintRepository: FootprintRepository,
    private val prefs: UserPreferencesRepository
) {
    private val dayFormatter = SimpleDateFormat("yyyy-MM-dd", Locale.CHINA)

    fun enableAutoCheckIn() {
        prefs.setAutoCheckInEnabled(true)
        val wm = WorkManager.getInstance(context)

        val periodic = PeriodicWorkRequestBuilder<AutoCheckInWorker>(4, TimeUnit.HOURS)
            .build()
        wm.enqueueUniquePeriodicWork(
            UNIQUE_WORK_NAME,
            ExistingPeriodicWorkPolicy.UPDATE,
            periodic
        )

        // Run an immediate one-shot check right after enabling
        val immediate = OneTimeWorkRequestBuilder<AutoCheckInWorker>().build()
        wm.enqueue(immediate)
    }

    fun disableAutoCheckIn() {
        prefs.setAutoCheckInEnabled(false)
        WorkManager.getInstance(context).cancelUniqueWork(UNIQUE_WORK_NAME)
    }

    fun triggerOpportunisticCheckIfNeeded() {
        if (!prefs.autoCheckInEnabled.value) return
        if (!hasCoarseLocationPermission()) return
        val now = System.currentTimeMillis()
        if (now - prefs.lastAutoCheckAttemptTime < OPPORTUNISTIC_COOLDOWN_MS) return
        val immediate = OneTimeWorkRequestBuilder<AutoCheckInWorker>().build()
        WorkManager.getInstance(context).enqueue(immediate)
    }

    fun hasCoarseLocationPermission(): Boolean {
        return ContextCompat.checkSelfPermission(
            context,
            Manifest.permission.ACCESS_COARSE_LOCATION
        ) == PackageManager.PERMISSION_GRANTED
    }

    suspend fun performCheckInNow(): AutoCheckInOutcome = withContext(Dispatchers.IO) {
        if (!prefs.autoCheckInEnabled.value) return@withContext AutoCheckInOutcome.Disabled
        if (!hasCoarseLocationPermission()) return@withContext AutoCheckInOutcome.NoPermission

        val now = System.currentTimeMillis()
        prefs.recordAutoCheckAttempt(now)

        val location = fetchLowPowerLocation() ?: return@withContext AutoCheckInOutcome.NoLocation
        mapRepository.preloadAllLevels()

        val county = mapRepository.findCountyByLatLon(location.latitude, location.longitude)
            ?: return@withContext AutoCheckInOutcome.NoLocation

        val fullPath = mapRepository.getDisplayPathForCode(county.adminCode) ?: county.name

        // Skip if we are still in the exact same county as the last check-in
        if (prefs.lastAutoCheckInCode == county.adminCode) {
            return@withContext AutoCheckInOutcome.AlreadyHere(county.name)
        }

        // Also skip if already recorded in Room DB today (via unified deduplicator)
        val todayKey = synchronized(dayFormatter) { dayFormatter.format(Date(now)) }
        val existingIndex = FootprintDeduplicator.buildIndex(footprintRepository.getAllFootprintsOnce())
        val existsToday = existingIndex.isAlreadyRecorded(county.adminCode, AdminLevel.COUNTY, todayKey)

        if (existsToday) {
            prefs.recordAutoCheckIn(county.adminCode, county.name, now)
            return@withContext AutoCheckInOutcome.AlreadyHere(county.name)
        }

        footprintRepository.insertFootprint(
            Footprint(
                adminCode = county.adminCode,
                adminName = fullPath,
                level = AdminLevel.COUNTY,
                visitDate = now,
                note = "跨城自动打卡"
            )
        )
        prefs.recordAutoCheckIn(county.adminCode, county.name, now)
        sendWelcomeNotification(county.name, fullPath)
        AutoCheckInOutcome.Recorded(fullPath)
    }

    @SuppressLint("MissingPermission")
    private suspend fun fetchLowPowerLocation(): Location? {
        if (!hasCoarseLocationPermission()) return null
        val lm = context.getSystemService(Context.LOCATION_SERVICE) as? LocationManager ?: return null

        // Try fresh network location on API 30+ (low-power Wi-Fi / cell tower, no GPS!)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            val isNetworkEnabled = try {
                lm.isProviderEnabled(LocationManager.NETWORK_PROVIDER)
            } catch (_: Exception) {
                false
            }
            if (isNetworkEnabled) {
                val fresh = withTimeoutOrNull(8_000L) {
                    suspendCancellableCoroutine<Location?> { cont ->
                        try {
                            lm.getCurrentLocation(
                                LocationManager.NETWORK_PROVIDER,
                                null,
                                ContextCompat.getMainExecutor(context)
                            ) { loc ->
                                if (cont.isActive) cont.resume(loc)
                            }
                        } catch (_: Exception) {
                            if (cont.isActive) cont.resume(null)
                        }
                    }
                }
                if (fresh != null) return fresh
            }
        }

        // Fallback to cached last known location (network -> passive)
        val candidates = listOf(
            LocationManager.NETWORK_PROVIDER,
            LocationManager.PASSIVE_PROVIDER
        ).mapNotNull { provider ->
            try {
                lm.getLastKnownLocation(provider)
            } catch (_: Exception) {
                null
            }
        }
        return candidates.maxByOrNull { it.time }
    }

    private fun sendWelcomeNotification(shortName: String, fullPath: String) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            val granted = ContextCompat.checkSelfPermission(
                context,
                Manifest.permission.POST_NOTIFICATIONS
            ) == PackageManager.PERMISSION_GRANTED
            if (!granted) return
        }

        val nm = context.getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager ?: return
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val channel = NotificationChannel(
                CHANNEL_ID,
                "跨城自动打卡提醒",
                NotificationManager.IMPORTANCE_LOW
            ).apply {
                description = "来到新的区县并自动记录足迹时发一条温和提醒"
            }
            nm.createNotificationChannel(channel)
        }

        val notification = NotificationCompat.Builder(context, CHANNEL_ID)
            .setSmallIcon(R.mipmap.ic_launcher)
            .setContentTitle("欢迎来到$shortName")
            .setContentText("已自动帮您点亮足迹：$fullPath")
            .setAutoCancel(true)
            .setPriority(NotificationCompat.PRIORITY_LOW)
            .build()

        try {
            NotificationManagerCompat.from(context).notify(NOTIFICATION_ID, notification)
        } catch (_: SecurityException) {
        }
    }

    companion object {
        private const val UNIQUE_WORK_NAME = "trace_map_auto_checkin"
        private const val CHANNEL_ID = "auto_checkin"
        private const val NOTIFICATION_ID = 2021
        private const val OPPORTUNISTIC_COOLDOWN_MS = 2 * 60 * 60 * 1000L // 2 hours
    }
}
