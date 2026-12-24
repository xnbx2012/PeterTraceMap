package com.example.tracemap.presentation.edit

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.tracemap.domain.model.Footprint
import com.example.tracemap.domain.model.PlaceSearchItem
import com.example.tracemap.domain.repository.FootprintRepository
import com.example.tracemap.domain.repository.MapRepository
import com.example.tracemap.domain.service.PlaceSearchEngine
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import javax.inject.Inject

/**
 * 添加/编辑足迹 ViewModel：
 * 内置全量省/市/县实时搜索自动补全（单框输入“桂林”自动填省市，输入“阳朔”自动填省市县）。
 */
@HiltViewModel
class EditViewModel @Inject constructor(
    private val footprintRepository: FootprintRepository,
    private val mapRepository: MapRepository
) : ViewModel() {

    private val _allPlaces = MutableStateFlow<List<PlaceSearchItem>>(emptyList())
    private val _popularPlaces = MutableStateFlow<List<PlaceSearchItem>>(emptyList())
    val popularPlaces: StateFlow<List<PlaceSearchItem>> = _popularPlaces.asStateFlow()

    init {
        viewModelScope.launch {
            val items = mapRepository.getPlaceSearchItems()
            _allPlaces.value = items
            _popularPlaces.value = PlaceSearchEngine.popularPlaces(items)
        }
    }

    suspend fun searchPlaces(query: String): List<PlaceSearchItem> {
        val items = _allPlaces.value.ifEmpty {
            mapRepository.getPlaceSearchItems().also {
                _allPlaces.value = it
                _popularPlaces.value = PlaceSearchEngine.popularPlaces(it)
            }
        }
        return withContext(Dispatchers.Default) {
            PlaceSearchEngine.search(items, query, limit = 30)
        }
    }

    suspend fun addFootprint(footprint: Footprint): Result<Long> = runCatching {
        footprintRepository.insertFootprint(footprint)
    }

    suspend fun updateFootprint(footprint: Footprint): Result<Unit> = runCatching {
        footprintRepository.updateFootprint(footprint)
    }

    suspend fun deleteFootprint(footprint: Footprint): Result<Unit> = runCatching {
        footprintRepository.deleteFootprint(footprint)
    }
}
