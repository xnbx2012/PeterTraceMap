package com.example.tracemap.presentation.list

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.tracemap.domain.model.AdminCode
import com.example.tracemap.domain.model.AdminLevel
import com.example.tracemap.domain.model.Footprint
import com.example.tracemap.domain.repository.FootprintRepository
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.launch
import javax.inject.Inject

/**
 * 响应式足迹列表 ViewModel（实时联动统计，搜索无延迟无竞态）
 */
@HiltViewModel
class ListViewModel @Inject constructor(
    private val footprintRepository: FootprintRepository
) : ViewModel() {

    private val _searchQuery = MutableStateFlow("")
    private val _state = MutableStateFlow(ListState())
    val state: StateFlow<ListState> = _state.asStateFlow()

    init {
        viewModelScope.launch {
            combine(
                footprintRepository.getAllFootprints(),
                _searchQuery
            ) { allFootprints, query ->
                val stats = computeStats(allFootprints)
                val filtered = if (query.isBlank()) {
                    allFootprints
                } else {
                    allFootprints.filter {
                        it.adminName.contains(query, ignoreCase = true) ||
                            (it.note?.contains(query, ignoreCase = true) == true)
                    }
                }
                ListState(
                    isLoading = false,
                    searchQuery = query,
                    footprints = filtered,
                    totalCount = allFootprints.size,
                    statistics = stats
                )
            }.collect { next ->
                _state.value = next
            }
        }
    }

    fun onSearchQueryChange(query: String) {
        _searchQuery.value = query
    }

    fun deleteFootprint(footprint: Footprint) {
        viewModelScope.launch {
            footprintRepository.deleteFootprint(footprint)
        }
    }

    private fun computeStats(footprints: List<Footprint>): Map<AdminLevel, Int> {
        val provs = HashSet<String>()
        val cities = HashSet<String>()
        val counties = HashSet<String>()

        for (fp in footprints) {
            try {
                val ac = AdminCode.fromString(fp.adminCode)
                when (ac.getLevel()) {
                    AdminLevel.COUNTY -> {
                        counties.add(ac.fullCode)
                        cities.add(ac.cityFullCode)
                        provs.add(ac.provinceFullCode)
                    }
                    AdminLevel.CITY -> {
                        cities.add(ac.cityFullCode)
                        provs.add(ac.provinceFullCode)
                    }
                    AdminLevel.PROVINCE -> {
                        provs.add(ac.provinceFullCode)
                    }
                }
            } catch (_: Exception) {
                // ignore malformed legacy row
            }
        }

        return mapOf(
            AdminLevel.PROVINCE to provs.size,
            AdminLevel.CITY to cities.size,
            AdminLevel.COUNTY to counties.size
        )
    }
}

data class ListState(
    val isLoading: Boolean = true,
    val searchQuery: String = "",
    val footprints: List<Footprint> = emptyList(),
    val totalCount: Int = 0,
    val statistics: Map<AdminLevel, Int> = emptyMap()
)
