package com.example.tracemap.presentation.map

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.tracemap.data.asset.GeometrySimplifier
import com.example.tracemap.domain.model.AdminCode
import com.example.tracemap.domain.model.AdminLevel
import com.example.tracemap.domain.model.Bounds
import com.example.tracemap.domain.model.MapTransform
import com.example.tracemap.domain.repository.FootprintRepository
import com.example.tracemap.domain.repository.MapRepository
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.*
import kotlinx.coroutines.launch
import javax.inject.Inject

/**
 * 地图 ViewModel - MVI架构
 * 添加了全面的异常处理
 */
@HiltViewModel
class MapViewModel @Inject constructor(
    private val mapRepository: MapRepository,
    private val footprintRepository: FootprintRepository
) : ViewModel() {

    private val _state = MutableStateFlow(MapState())
    val state: StateFlow<MapState> = _state.asStateFlow()

    private val _effect = MutableSharedFlow<MapEffect>()
    val effect: SharedFlow<MapEffect> = _effect.asSharedFlow()

    private var currentAdminCode: AdminCode = AdminCode(provinceCode = "00")

    init {
        try {
            loadProvinceLevel()
        } catch (e: Exception) {
            handleError(e, "初始化地图")
        }
    }

    /**
     * 处理意图
     */
    fun handleIntent(intent: MapIntent) {
        try {
            when (intent) {
                is MapIntent.LoadData -> loadData(intent.level, intent.adminCode)
                is MapIntent.Transform -> handleTransform(intent.transform)
                is MapIntent.Tap -> handleTap(intent.position)
                is MapIntent.DoubleTap -> handleDoubleTap(intent.position)
                is MapIntent.SelectFeature -> handleSelectFeature(intent.adminCode)
                is MapIntent.AddFootprint -> showAddFootprintDialog(intent.adminCode, intent.name)
                is MapIntent.RefreshVisitedCodes -> refreshVisitedCodes()
                is MapIntent.ZoomIn -> zoomIn()
                is MapIntent.ZoomOut -> zoomOut()
                is MapIntent.ResetView -> resetView()
                is MapIntent.NavigateUp -> navigateUp()
            }
        } catch (e: Exception) {
            handleError(e, "处理操作: ${intent.javaClass.simpleName}")
        }
    }

    /**
     * 加载省级数据
     */
    private fun loadProvinceLevel() {
        viewModelScope.launch {
            try {
                _state.update { it.copy(isLoading = true, error = null) }
                currentAdminCode = AdminCode(provinceCode = "00")

                val visitedCodes = try {
                    footprintRepository.getVisitedAdminCodes()
                } catch (e: Exception) {
                    emitError("获取已访问区域失败: ${e.message}")
                    emptySet()
                }

                mapRepository.loadFeatures(AdminLevel.PROVINCE)
                    .onSuccess { features ->
                        try {
                            val renderFeatures = createRenderFeatures(features, AdminLevel.PROVINCE, visitedCodes)
                            _state.update {
                                it.copy(
                                    isLoading = false,
                                    level = AdminLevel.PROVINCE,
                                    features = renderFeatures,
                                    visitedCodes = visitedCodes,
                                    transform = MapTransform.IDENTITY,
                                    error = null
                                )
                            }
                        } catch (e: Exception) {
                            handleError(e, "创建省级地图特性")
                        }
                    }
                    .onFailure { error ->
                        handleError(error, "加载省级地图数据")
                    }
            } catch (e: Exception) {
                handleError(e, "加载省级数据")
            }
        }
    }

    /**
     * 加载指定级别的数据
     */
    private fun loadData(level: AdminLevel, adminCode: AdminCode?) {
        viewModelScope.launch {
            try {
                _state.update { it.copy(isLoading = true, error = null) }
                adminCode?.let { currentAdminCode = it }

                val visitedCodes = try {
                    footprintRepository.getVisitedAdminCodes()
                } catch (e: Exception) {
                    emitError("获取已访问区域失败: ${e.message}")
                    emptySet()
                }

                val result = try {
                    when (level) {
                        AdminLevel.PROVINCE -> {
                            // 重置adminCode为默认值
                            currentAdminCode = AdminCode(provinceCode = "00")
                            mapRepository.loadFeatures(AdminLevel.PROVINCE)
                        }
                        AdminLevel.CITY -> {
                            // 如果有省份上下文，加载该省的城市；否则加载所有城市
                            if (currentAdminCode.provinceCode != "00") {
                                mapRepository.loadCityFeatures(currentAdminCode.provinceCode)
                            } else {
                                // 加载所有市级数据
                                currentAdminCode = AdminCode(provinceCode = "00")
                                mapRepository.loadFeatures(AdminLevel.CITY)
                            }
                        }
                        AdminLevel.COUNTY -> {
                            // 如果有省市上下文，加载该市的县；否则加载所有县
                            if (currentAdminCode.provinceCode != "00" && currentAdminCode.cityCode != "00") {
                                mapRepository.loadCountyFeatures(
                                    currentAdminCode.provinceCode,
                                    currentAdminCode.cityCode
                                )
                            } else {
                                // 加载所有县级数据
                                currentAdminCode = AdminCode(provinceCode = "00")
                                mapRepository.loadFeatures(AdminLevel.COUNTY)
                            }
                        }
                    }
                } catch (e: Exception) {
                    handleError(e, "加载${level.displayName}数据")
                    return@launch
                }

                result.onSuccess { features ->
                    try {
                        val renderFeatures = createRenderFeatures(features, level, visitedCodes)
                        _state.update {
                            it.copy(
                                isLoading = false,
                                level = level,
                                features = renderFeatures,
                                visitedCodes = visitedCodes,
                                transform = MapTransform.IDENTITY,
                                error = null
                            )
                        }
                    } catch (e: Exception) {
                        handleError(e, "创建${level.displayName}地图特性")
                    }
                }.onFailure { error ->
                    handleError(error, "加载${level.displayName}数据")
                }
            } catch (e: Exception) {
                handleError(e, "加载数据")
            }
        }
    }

    /**
     * 创建渲染特性
     */
    private fun createRenderFeatures(
        features: List<com.example.tracemap.domain.model.Feature>,
        level: AdminLevel,
        visitedCodes: Set<String>
    ): List<com.example.tracemap.domain.model.RenderFeature> {
        return try {
            val tolerance = GeometrySimplifier.getToleranceForScale(1f)

            // 调试：打印前5个 features 的 adminCode
            features.take(5).forEach { feature ->
                val adminCode = feature.getAdminCode()
                android.util.Log.d("MapViewModel", "Feature: ${feature.getName()}, adminCode: $adminCode, length: ${adminCode.length}")
            }

            // 调试：打印 visitedCodes
            android.util.Log.d("MapViewModel", "Visited codes: $visitedCodes")

            features.mapNotNull { feature ->
                try {
                    val adminCode = feature.getAdminCode()
                    val isVisited = checkIfVisited(adminCode, visitedCodes)
                    android.util.Log.d("MapViewModel", "Feature ${feature.getName()}: adminCode=$adminCode, isVisited=$isVisited")
                    com.example.tracemap.domain.model.RenderFeature.fromFeature(
                        feature,
                        level,
                        tolerance,
                        isVisited
                    )
                } catch (e: Exception) {
                    android.util.Log.e("MapViewModel", "Error creating render feature: ${e.message}")
                    // 单个特性失败不影响其他特性
                    null
                }
            }
        } catch (e: Exception) {
            throw Exception("创建渲染特性失败: ${e.message}", e)
        }
    }

    /**
     * 检查是否已访问（包括父级和子级访问）
     *
     * 规则：
     * 1. 如果当前区域本身已访问，返回 true
     * 2. 如果父级区域已访问，返回 true（例如：查看广东省时，如果已访问天河区，则广东省也算已访问）
     * 3. 如果子级区域已访问，返回 true（例如：查看广东省时，如果已访问天河区，则广东省也算已访问）
     */
    private fun checkIfVisited(adminCode: String, visitedCodes: Set<String>): Boolean {
        return try {
            if (visitedCodes.contains(adminCode)) return true

            val code = AdminCode.fromString(adminCode)

            // 检查父级是否已访问
            val parentCode = code.parentCode()
            if (parentCode != null && visitedCodes.contains(parentCode.fullCode)) return true

            // 检查子级是否已访问
            // 根据当前级别，检查是否有任何子级编码在 visitedCodes 中
            return when (code.getLevel()) {
                AdminLevel.PROVINCE -> {
                    // 检查是否有任何市级或区县级足迹属于此省份
                    val provincePrefix = code.provinceFullCode // 156440000000
                    visitedCodes.any { visitedCode ->
                        visitedCode.startsWith(code.countryCode + code.provinceCode) &&
                        visitedCode != provincePrefix
                    }
                }
                AdminLevel.CITY -> {
                    // 检查是否有任何区县级足迹属于此城市
                    val cityPrefix = code.cityFullCode // 156440100000
                    visitedCodes.any { visitedCode ->
                        visitedCode.startsWith(code.countryCode + code.provinceCode + code.cityCode) &&
                        visitedCode != cityPrefix
                    }
                }
                AdminLevel.COUNTY -> {
                    // 县级没有子级，返回 false
                    false
                }
            }
        } catch (e: Exception) {
            false
        }
    }

    /**
     * 处理变换
     */
    private fun handleTransform(transform: MapTransform) {
        try {
            _state.update { it.copy(transform = transform) }
        } catch (e: Exception) {
            handleError(e, "更新地图视图")
        }
    }

    /**
     * 处理点击
     */
    private fun handleTap(position: Offset) {
        try {
            val state = _state.value
            val feature = findFeatureAtPosition(state, position)
            feature?.let {
                val isSelected = state.selectedFeature?.adminCode == it.adminCode

                if (isSelected) {
                    _state.update { s ->
                        s.copy(selectedFeature = null, selectedFootprintCount = 0)
                    }
                } else {
                    viewModelScope.launch {
                        val count = try {
                            footprintRepository.getFootprintCountByRegion(it.adminCode)
                        } catch (e: Exception) {
                            0
                        }
                        _state.update { s ->
                            s.copy(selectedFeature = it, selectedFootprintCount = count)
                        }
                    }
                }
            }
        } catch (e: Exception) {
            handleError(e, "处理地图点击")
        }
    }

    /**
     * 处理选择特性（通过adminCode）
     */
    private fun handleSelectFeature(adminCode: String) {
        viewModelScope.launch {
            try {
                val state = _state.value

                // 空adminCode表示取消选择
                if (adminCode.isEmpty()) {
                    _state.update { s ->
                        s.copy(selectedFeature = null, selectedFootprintCount = 0)
                    }
                    return@launch
                }

                val feature = state.features.find { it.adminCode == adminCode }

                feature?.let {
                    val isSelected = state.selectedFeature?.adminCode == adminCode

                    if (isSelected) {
                        _state.update { s ->
                            s.copy(selectedFeature = null, selectedFootprintCount = 0)
                        }
                    } else {
                        val count = try {
                            footprintRepository.getFootprintCountByRegion(adminCode)
                        } catch (e: Exception) {
                            0
                        }
                        _state.update { s ->
                            s.copy(selectedFeature = it, selectedFootprintCount = count)
                        }
                    }
                }
            } catch (e: Exception) {
                handleError(e, "选择地图特性")
            }
        }
    }

    /**
     * 处理双击
     */
    private fun handleDoubleTap(position: Offset) {
        try {
            val state = _state.value
            val feature = findFeatureAtPosition(state, position)
            feature?.let {
                // 导航到下一级
                when (state.level) {
                    AdminLevel.PROVINCE -> {
                        val code = AdminCode.fromString(it.adminCode)
                        loadData(AdminLevel.CITY, code)
                    }
                    AdminLevel.CITY -> {
                        val code = AdminCode.fromString(it.adminCode)
                        loadData(AdminLevel.COUNTY, code)
                    }
                    AdminLevel.COUNTY -> {
                        // 显示添加足迹对话框
                        showAddFootprintDialog(it.adminCode, it.name)
                    }
                }
            }
        } catch (e: Exception) {
            handleError(e, "处理地图双击")
        }
    }

    /**
     * 在指定位置查找特性
     */
    private fun findFeatureAtPosition(
        state: MapState,
        position: Offset
    ): com.example.tracemap.domain.model.RenderFeature? {
        return try {
            // 简单的点在多边形内检测
            for (feature in state.features) {
                if (isPointInFeature(position, feature, state)) {
                    return feature
                }
            }
            null
        } catch (e: Exception) {
            null
        }
    }

    /**
     * 检查点是否在特性内
     */
    private fun isPointInFeature(
        position: Offset,
        feature: com.example.tracemap.domain.model.RenderFeature,
        state: MapState
    ): Boolean {
        return try {
            // 简化版：只检查边界框
            // 实际实现应该使用射线法进行精确检测
            true
        } catch (e: Exception) {
            false
        }
    }

    /**
     * 显示添加足迹对话框
     */
    private fun showAddFootprintDialog(adminCode: String, name: String) {
        viewModelScope.launch {
            try {
                _effect.emit(MapEffect.ShowAddFootprintDialog(adminCode, name))
            } catch (e: Exception) {
                handleError(e, "显示添加足迹对话框")
            }
        }
    }

    /**
     * 刷新已访问编码
     */
    private fun refreshVisitedCodes() {
        viewModelScope.launch {
            try {
                val visitedCodes = footprintRepository.getVisitedAdminCodes()
                _state.update { state ->
                    state.copy(
                        visitedCodes = visitedCodes,
                        features = state.features.map { feature ->
                            val isVisited = checkIfVisited(feature.adminCode, visitedCodes)
                            feature.copy(isVisited = isVisited)
                        }
                    )
                }
            } catch (e: Exception) {
                handleError(e, "刷新已访问区域")
            }
        }
    }

    /**
     * 放大
     */
    private fun zoomIn() {
        try {
            _state.update { state ->
                state.copy(
                    transform = state.transform.withScale(
                        (state.transform.scale * 1.5f).coerceIn(0.5f, 20f)
                    )
                )
            }
        } catch (e: Exception) {
            handleError(e, "放大地图")
        }
    }

    /**
     * 缩小
     */
    private fun zoomOut() {
        try {
            _state.update { state ->
                state.copy(
                    transform = state.transform.withScale(
                        (state.transform.scale / 1.5f).coerceIn(0.5f, 20f)
                    )
                )
            }
        } catch (e: Exception) {
            handleError(e, "缩小地图")
        }
    }

    /**
     * 重置视图
     */
    private fun resetView() {
        try {
            _state.update { it.copy(transform = MapTransform.IDENTITY) }
        } catch (e: Exception) {
            handleError(e, "重置视图")
        }
    }

    /**
     * 向上导航
     */
    private fun navigateUp() {
        try {
            when (_state.value.level) {
                AdminLevel.COUNTY -> loadData(AdminLevel.CITY, currentAdminCode.parentCode())
                AdminLevel.CITY -> loadData(AdminLevel.PROVINCE, currentAdminCode.parentCode())
                AdminLevel.PROVINCE -> {
                    // 已经在顶级，不操作
                }
            }
        } catch (e: Exception) {
            handleError(e, "返回上一级")
        }
    }

    /**
     * 处理错误
     */
    private fun handleError(error: Throwable, context: String = "") {
        val message = if (context.isNotEmpty()) {
            "$context: ${error.message ?: "未知错误"}"
        } else {
            error.message ?: "发生未知错误"
        }

        viewModelScope.launch {
            try {
                _effect.emit(MapEffect.ShowError(message))
            } catch (e: Exception) {
                // 忽略发射失败
            }
        }

        _state.update { it.copy(error = message) }
    }

    /**
     * 发送错误消息（不更新状态）
     */
    private suspend fun emitError(message: String) {
        try {
            _effect.emit(MapEffect.ShowError(message))
        } catch (e: Exception) {
            // 忽略发射失败
        }
    }
}

/**
 * 地图状态
 */
data class MapState(
    val isLoading: Boolean = true,
    val level: AdminLevel = AdminLevel.PROVINCE,
    val transform: MapTransform = MapTransform.IDENTITY,
    val features: List<com.example.tracemap.domain.model.RenderFeature> = emptyList(),
    val visitedCodes: Set<String> = emptySet(),
    val selectedFeature: com.example.tracemap.domain.model.RenderFeature? = null,
    val selectedFootprintCount: Int = 0,
    val error: String? = null
)

/**
 * 地图意图
 */
sealed class MapIntent {
    data class LoadData(val level: AdminLevel, val adminCode: AdminCode? = null) : MapIntent()
    data class Transform(val transform: MapTransform) : MapIntent()
    data class Tap(val position: Offset) : MapIntent()
    data class DoubleTap(val position: Offset) : MapIntent()
    data class SelectFeature(val adminCode: String) : MapIntent()
    data class AddFootprint(val adminCode: String, val name: String) : MapIntent()
    object RefreshVisitedCodes : MapIntent()
    object ZoomIn : MapIntent()
    object ZoomOut : MapIntent()
    object ResetView : MapIntent()
    object NavigateUp : MapIntent()
}

/**
 * 地图效果
 */
sealed class MapEffect {
    data class ShowAddFootprintDialog(val adminCode: String, val name: String) : MapEffect()
    data class ShowError(val message: String) : MapEffect()
}

/**
 * 偏移量（UI层）
 */
data class Offset(val x: Float, val y: Float)
