package com.example.tracemap.data.preferences

import android.content.Context
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import javax.inject.Inject
import javax.inject.Singleton

enum class ThemeMode(val key: String, val displayName: String) {
    SYSTEM("system", "跟随系统"),
    LIGHT("light", "白昼"),
    DARK("dark", "暗黑");

    companion object {
        fun fromKey(key: String?): ThemeMode =
            entries.firstOrNull { it.key == key } ?: SYSTEM
    }
}

enum class MapColorMode(val key: String, val displayName: String) {
    COVERAGE("coverage", "探索度"),
    FREQUENCY("frequency", "访问热度");

    companion object {
        fun fromKey(key: String?): MapColorMode =
            entries.firstOrNull { it.key == key } ?: COVERAGE
    }
}

@Singleton
class UserPreferencesRepository @Inject constructor(
    @ApplicationContext context: Context
) {
    private val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    private val _themeMode = MutableStateFlow(
        ThemeMode.fromKey(prefs.getString(KEY_THEME_MODE, ThemeMode.SYSTEM.key))
    )
    val themeMode: StateFlow<ThemeMode> = _themeMode.asStateFlow()

    private val _showMapLabels = MutableStateFlow(
        prefs.getBoolean(KEY_SHOW_LABELS, true)
    )
    val showMapLabels: StateFlow<Boolean> = _showMapLabels.asStateFlow()

    private val _mapColorMode = MutableStateFlow(
        MapColorMode.fromKey(prefs.getString(KEY_MAP_COLOR_MODE, MapColorMode.COVERAGE.key))
    )
    val mapColorMode: StateFlow<MapColorMode> = _mapColorMode.asStateFlow()

    private val _autoCheckInEnabled = MutableStateFlow(
        prefs.getBoolean(KEY_AUTO_CHECK_IN_ENABLED, false)
    )
    val autoCheckInEnabled: StateFlow<Boolean> = _autoCheckInEnabled.asStateFlow()

    private val _lastAutoCheckInPlace = MutableStateFlow(
        prefs.getString(KEY_LAST_AUTO_CHECK_IN_PLACE, "").orEmpty()
    )
    val lastAutoCheckInPlace: StateFlow<String> = _lastAutoCheckInPlace.asStateFlow()

    private val _autoSyncOnLaunchEnabled = MutableStateFlow(
        prefs.getBoolean(KEY_AUTO_SYNC_ON_LAUNCH, true)
    )
    val autoSyncOnLaunchEnabled: StateFlow<Boolean> = _autoSyncOnLaunchEnabled.asStateFlow()

    private val _lastAutoSyncSummary = MutableStateFlow(
        prefs.getString(KEY_LAST_AUTO_SYNC_SUMMARY, "").orEmpty()
    )
    val lastAutoSyncSummary: StateFlow<String> = _lastAutoSyncSummary.asStateFlow()

    val lastAutoCheckInCode: String?
        get() = prefs.getString(KEY_LAST_AUTO_CHECK_IN_CODE, null)

    val lastAutoCheckInTime: Long
        get() = prefs.getLong(KEY_LAST_AUTO_CHECK_IN_TIME, 0L)

    val lastAutoCheckAttemptTime: Long
        get() = prefs.getLong(KEY_LAST_AUTO_CHECK_ATTEMPT_TIME, 0L)

    val lastAlbumScanSec: Long
        get() = prefs.getLong(KEY_LAST_ALBUM_SCAN_SEC, 0L)

    val lastSmsScanMillis: Long
        get() = prefs.getLong(KEY_LAST_SMS_SCAN_MS, 0L)

    val lastCalendarScanMillis: Long
        get() = prefs.getLong(KEY_LAST_CALENDAR_SCAN_MS, 0L)

    fun setThemeMode(mode: ThemeMode) {
        if (_themeMode.value == mode) return
        prefs.edit().putString(KEY_THEME_MODE, mode.key).apply()
        _themeMode.value = mode
    }

    fun setShowMapLabels(show: Boolean) {
        if (_showMapLabels.value == show) return
        prefs.edit().putBoolean(KEY_SHOW_LABELS, show).apply()
        _showMapLabels.value = show
    }

    fun setMapColorMode(mode: MapColorMode) {
        if (_mapColorMode.value == mode) return
        prefs.edit().putString(KEY_MAP_COLOR_MODE, mode.key).apply()
        _mapColorMode.value = mode
    }

    fun setAutoCheckInEnabled(enabled: Boolean) {
        prefs.edit().putBoolean(KEY_AUTO_CHECK_IN_ENABLED, enabled).apply()
        _autoCheckInEnabled.value = enabled
    }

    fun recordAutoCheckAttempt(timestamp: Long) {
        prefs.edit().putLong(KEY_LAST_AUTO_CHECK_ATTEMPT_TIME, timestamp).apply()
    }

    fun recordAutoCheckIn(adminCode: String, placeName: String, timestamp: Long) {
        prefs.edit()
            .putString(KEY_LAST_AUTO_CHECK_IN_CODE, adminCode)
            .putString(KEY_LAST_AUTO_CHECK_IN_PLACE, placeName)
            .putLong(KEY_LAST_AUTO_CHECK_IN_TIME, timestamp)
            .putLong(KEY_LAST_AUTO_CHECK_ATTEMPT_TIME, timestamp)
            .apply()
        _lastAutoCheckInPlace.value = placeName
    }

    fun setAutoSyncOnLaunchEnabled(enabled: Boolean) {
        prefs.edit().putBoolean(KEY_AUTO_SYNC_ON_LAUNCH, enabled).apply()
        _autoSyncOnLaunchEnabled.value = enabled
    }

    fun setLastAlbumScanSec(sec: Long) {
        prefs.edit().putLong(KEY_LAST_ALBUM_SCAN_SEC, sec).apply()
    }

    fun setLastSmsScanMillis(ms: Long) {
        prefs.edit().putLong(KEY_LAST_SMS_SCAN_MS, ms).apply()
    }

    fun setLastCalendarScanMillis(ms: Long) {
        prefs.edit().putLong(KEY_LAST_CALENDAR_SCAN_MS, ms).apply()
    }

    fun setLastAutoSyncSummary(text: String) {
        prefs.edit().putString(KEY_LAST_AUTO_SYNC_SUMMARY, text).apply()
        _lastAutoSyncSummary.value = text
    }

    fun resetAllScanCheckpoints() {
        prefs.edit()
            .putLong(KEY_LAST_ALBUM_SCAN_SEC, 0L)
            .putLong(KEY_LAST_SMS_SCAN_MS, 0L)
            .putLong(KEY_LAST_CALENDAR_SCAN_MS, 0L)
            .putString(KEY_LAST_AUTO_SYNC_SUMMARY, "")
            .apply()
        _lastAutoSyncSummary.value = ""
    }

    companion object {
        private const val PREFS_NAME = "trace_map_prefs"
        private const val KEY_THEME_MODE = "theme_mode"
        private const val KEY_SHOW_LABELS = "show_map_labels"
        private const val KEY_MAP_COLOR_MODE = "map_color_mode"
        private const val KEY_AUTO_CHECK_IN_ENABLED = "auto_check_in_enabled"
        private const val KEY_LAST_AUTO_CHECK_IN_CODE = "last_auto_check_in_code"
        private const val KEY_LAST_AUTO_CHECK_IN_PLACE = "last_auto_check_in_place"
        private const val KEY_LAST_AUTO_CHECK_IN_TIME = "last_auto_check_in_time"
        private const val KEY_LAST_AUTO_CHECK_ATTEMPT_TIME = "last_auto_check_attempt_time"
        private const val KEY_AUTO_SYNC_ON_LAUNCH = "auto_sync_on_launch"
        private const val KEY_LAST_ALBUM_SCAN_SEC = "last_album_scan_sec"
        private const val KEY_LAST_SMS_SCAN_MS = "last_sms_scan_ms"
        private const val KEY_LAST_CALENDAR_SCAN_MS = "last_calendar_scan_ms"
        private const val KEY_LAST_AUTO_SYNC_SUMMARY = "last_auto_sync_summary"
    }
}
