package com.example.tracemap.presentation.list

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.tracemap.domain.model.AdminLevel
import com.example.tracemap.domain.model.Footprint
import com.example.tracemap.domain.repository.FootprintRepository
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.*
import kotlinx.coroutines.launch
import javax.inject.Inject

/**
 * 列表 ViewModel
 */
@HiltViewModel
class ListViewModel @Inject constructor(
    private val footprintRepository: FootprintRepository
) : ViewModel() {

    private val _state = MutableStateFlow(ListState())
    val state: StateFlow<ListState> = _state.asStateFlow()

    init {
        loadFootprints()
        loadStatistics()
    }

    /**
     * 处理意图
     */
    fun handleIntent(intent: ListIntent) {
        when (intent) {
            is ListIntent.Search -> searchFootprints(intent.query)
            is ListIntent.DeleteFootprint -> deleteFootprint(intent.footprint)
            is ListIntent.Refresh -> {
                loadFootprints()
                loadStatistics()
            }
        }
    }

    /**
     * 加载足迹
     */
    private fun loadFootprints() {
        viewModelScope.launch {
            footprintRepository.getAllFootprints().collect { footprints ->
                _state.update { it.copy(footprints = footprints, isLoading = false) }
            }
        }
    }

    /**
     * 加载统计信息
     */
    private fun loadStatistics() {
        viewModelScope.launch {
            val stats = footprintRepository.getStatistics()
            _state.update { it.copy(statistics = stats) }
        }
    }

    /**
     * 搜索足迹
     */
    private fun searchFootprints(query: String) {
        viewModelScope.launch {
            if (query.isBlank()) {
                val footprints = footprintRepository.getAllFootprintsOnce()
                _state.update { it.copy(footprints = footprints) }
            } else {
                footprintRepository.searchFootprints(query).firstOrNull()?.let { footprints ->
                    _state.update { it.copy(footprints = footprints) }
                }
            }
        }
    }

    /**
     * 删除足迹
     */
    private fun deleteFootprint(footprint: Footprint) {
        viewModelScope.launch {
            _state.update { it.copy(isLoading = true) }
            try {
                footprintRepository.deleteFootprint(footprint)
                loadStatistics()
            } catch (e: Exception) {
                _state.update { it.copy(error = e.message, isLoading = false) }
            }
        }
    }
}

/**
 * 列表状态
 */
data class ListState(
    val isLoading: Boolean = true,
    val footprints: List<Footprint> = emptyList(),
    val statistics: Map<AdminLevel, Int> = emptyMap(),
    val error: String? = null
)

/**
 * 列表意图
 */
sealed class ListIntent {
    data class Search(val query: String) : ListIntent()
    data class DeleteFootprint(val footprint: Footprint) : ListIntent()
    object Refresh : ListIntent()
}
