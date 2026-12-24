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

    companion object {
        private const val PREFS_NAME = "trace_map_prefs"
        private const val KEY_THEME_MODE = "theme_mode"
        private const val KEY_SHOW_LABELS = "show_map_labels"
        private const val KEY_MAP_COLOR_MODE = "map_color_mode"
    }
}
