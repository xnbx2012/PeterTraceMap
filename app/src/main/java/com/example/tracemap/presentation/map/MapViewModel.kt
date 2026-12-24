package com.example.tracemap.presentation.map

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.tracemap.data.preferences.MapColorMode
import com.example.tracemap.data.preferences.UserPreferencesRepository
import com.example.tracemap.domain.model.AdminLevel
import com.example.tracemap.domain.model.Footprint
import com.example.tracemap.domain.model.MapFeatureData
import com.example.tracemap.domain.model.OverallStats
import com.example.tracemap.domain.model.PlaceSearchItem
import com.example.tracemap.domain.model.RegionHeatInfo
import com.example.tracemap.domain.repository.FootprintRepository
import com.example.tracemap.domain.repository.MapRepository
import com.example.tracemap.domain.service.ChoroplethCalculator
import com.example.tracemap.domain.service.RegionMeta
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import javax.inject.Inject

/**
 * 地图 ViewModel：
 * - 不保存高频缩放/平移坐标（由 MapViewportController 在 draw 阶段直驱，零重组）
 * - 实时监听足迹数据库、标注开关、着色模式变化，自动刷新热力图
 * - 切换省/市/县级别时绝不重置缩放和显示范围，也绝不显示黑屏/整页菊花
 */
@HiltViewModel
class MapViewModel @Inject constructor(
    private val mapRepository: MapRepository,
    private val footprintRepository: FootprintRepository,
    private val prefs: UserPreferencesRepository
) : ViewModel() {

    private val _state = MutableStateFlow(MapUiState())
    val state: StateFlow<MapUiState> = _state.asStateFlow()

    private var allLevelsLoaded = false
    private var provinceMetas: List<RegionMeta> = emptyList()
    private var cityMetas: List<RegionMeta> = emptyList()
    private var countyMetas: List<RegionMeta> = emptyList()

    private var latestFootprints: List<Footprint> = emptyList()

    init {
        loadMapsAndObserve()
    }

    private fun loadMapsAndObserve() {
        viewModelScope.launch {
            try {
                // 1) Load province first for instant first frame (~5ms)
                val provs = mapRepository.getFeatures(AdminLevel.PROVINCE)
                provinceMetas = provs.map { it.toMeta() }
                _state.update {
                    it.copy(
                        isInitializing = false,
                        provinceOverlays = provs,
                        currentFeatures = provs,
                        dataVersion = it.dataVersion + 1
                    )
                }

                // 2) Load city & county in parallel without blocking UI
                val cities = mapRepository.getFeatures(AdminLevel.CITY)
                val counties = mapRepository.getFeatures(AdminLevel.COUNTY)
                cityMetas = cities.map { it.toMeta() }
                countyMetas = counties.map { it.toMeta() }
                allLevelsLoaded = true

                // Recompute accurate county-level coverage & refresh current level if user already switched
                val currLevel = _state.value.level
                val currFeatures = when (currLevel) {
                    AdminLevel.PROVINCE -> provs
                    AdminLevel.CITY -> cities
                    AdminLevel.COUNTY -> counties
                }
                recomputeHeatAndApply(
                    footprints = latestFootprints,
                    colorMode = prefs.mapColorMode.value,
                    featuresOverride = currFeatures
                )

                // 3) Warm up search index & spatial hit-test grids in background
                launch(Dispatchers.Default) {
                    mapRepository.preloadAllLevels()
                }
            } catch (e: Exception) {
                _state.update {
                    it.copy(
                        isInitializing = false,
                        error = e.message ?: "地图数据加载失败"
                    )
                }
            }
        }

        viewModelScope.launch {
            combine(
                footprintRepository.getAllFootprints(),
                prefs.showMapLabels,
                prefs.mapColorMode
            ) { footprints, showLabels, colorMode ->
                Triple(footprints, showLabels, colorMode)
            }.collect { (footprints, showLabels, colorMode) ->
                latestFootprints = footprints
                _state.update { it.copy(showLabels = showLabels, colorMode = colorMode) }
                if (provinceMetas.isNotEmpty()) {
                    recomputeHeatAndApply(footprints, colorMode)
                }
            }
        }
    }

    private suspend fun recomputeHeatAndApply(
        footprints: List<Footprint>,
        colorMode: MapColorMode,
        featuresOverride: List<MapFeatureData>? = null
    ) {
        val calcResult = withContext(Dispatchers.Default) {
            ChoroplethCalculator.calculate(
                footprints = footprints,
                provinceMetas = provinceMetas,
                cityMetas = cityMetas,
                countyMetas = countyMetas,
                colorMode = colorMode
            )
        }
        _state.update { s ->
            val updatedSelected = s.selectedFeature?.let { sel ->
                sel
            }
            s.copy(
                currentFeatures = featuresOverride ?: s.currentFeatures,
                heatByCode = calcResult.heatByCode,
                overallStats = calcResult.overallStats,
                maxVisitCount = calcResult.maxVisitCount,
                selectedFeature = updatedSelected,
                selectedHeatInfo = updatedSelected?.let { calcResult.heatByCode[it.adminCode] },
                dataVersion = s.dataVersion + 1
            )
        }
    }

    fun switchLevel(level: AdminLevel) {
        if (_state.value.level == level) return
        viewModelScope.launch {
            val cached = mapRepository.getCachedFeatures(level)
            val features = cached ?: mapRepository.getFeatures(level)
            if (level == AdminLevel.CITY && cityMetas.isEmpty()) {
                cityMetas = features.map { it.toMeta() }
            }
            if (level == AdminLevel.COUNTY && countyMetas.isEmpty()) {
                countyMetas = features.map { it.toMeta() }
            }
            _state.update { s ->
                s.copy(
                    level = level,
                    currentFeatures = features,
                    selectedFeature = null,
                    selectedHeatInfo = null,
                    selectedDisplayPath = "",
                    dataVersion = s.dataVersion + 1
                )
            }
        }
    }

    fun toggleLabels() {
        prefs.setShowMapLabels(!prefs.showMapLabels.value)
    }

    fun toggleColorMode() {
        val next = if (prefs.mapColorMode.value == MapColorMode.COVERAGE) {
            MapColorMode.FREQUENCY
        } else {
            MapColorMode.COVERAGE
        }
        prefs.setMapColorMode(next)
    }

    fun onTapWorldPoint(worldX: Float, worldY: Float) {
        viewModelScope.launch {
            val level = _state.value.level
            val hit = mapRepository.findFeatureAtWorldPoint(level, worldX, worldY)
            if (hit == null || hit.adminCode == _state.value.selectedFeature?.adminCode) {
                clearSelection()
                return@launch
            }
            val displayPath = mapRepository.getDisplayPathForCode(hit.adminCode) ?: hit.name
            val heat = _state.value.heatByCode[hit.adminCode]
            _state.update {
                it.copy(
                    selectedFeature = hit,
                    selectedHeatInfo = heat,
                    selectedDisplayPath = displayPath
                )
            }
        }
    }

    fun clearSelection() {
        _state.update {
            it.copy(
                selectedFeature = null,
                selectedHeatInfo = null,
                selectedDisplayPath = ""
            )
        }
    }

    suspend fun getPlaceSearchItemForSelected(): PlaceSearchItem? {
        val sel = _state.value.selectedFeature ?: return null
        val items = mapRepository.getPlaceSearchItems()
        return items.firstOrNull { it.adminCode == sel.adminCode }
    }

    fun clearError() {
        _state.update { it.copy(error = null) }
    }

    private fun MapFeatureData.toMeta(): RegionMeta = RegionMeta(
        adminCode = adminCode,
        level = level,
        parentProvinceCode = parentProvinceCode,
        parentCityCode = parentCityCode,
        totalChildCounties = totalChildCounties
    )
}

data class MapUiState(
    val isInitializing: Boolean = true,
    val level: AdminLevel = AdminLevel.PROVINCE,
    val currentFeatures: List<MapFeatureData> = emptyList(),
    val provinceOverlays: List<MapFeatureData> = emptyList(),
    val heatByCode: Map<String, RegionHeatInfo> = emptyMap(),
    val overallStats: OverallStats = OverallStats(),
    val maxVisitCount: Int = 0,
    val showLabels: Boolean = true,
    val colorMode: MapColorMode = MapColorMode.COVERAGE,
    val selectedFeature: MapFeatureData? = null,
    val selectedHeatInfo: RegionHeatInfo? = null,
    val selectedDisplayPath: String = "",
    val dataVersion: Int = 0,
    val error: String? = null
)
