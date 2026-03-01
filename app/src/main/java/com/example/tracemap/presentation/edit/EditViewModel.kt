package com.example.tracemap.presentation.edit

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.tracemap.domain.model.AdminLevel
import com.example.tracemap.domain.model.Footprint
import com.example.tracemap.domain.repository.FootprintRepository
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import javax.inject.Inject

/**
 * 编辑 ViewModel
 */
@HiltViewModel
class EditViewModel @Inject constructor(
    private val footprintRepository: FootprintRepository
) : ViewModel() {

    private val _state = MutableStateFlow(EditState())
    val state: StateFlow<EditState> = _state.asStateFlow()

    /**
     * 添加足迹
     */
    fun addFootprint(footprint: Footprint) {
        viewModelScope.launch {
            _state.value = _state.value.copy(isLoading = true)
            try {
                footprintRepository.insertFootprint(footprint)
                _state.value = _state.value.copy(isLoading = false, isSuccess = true)
            } catch (e: Exception) {
                _state.value = _state.value.copy(
                    isLoading = false,
                    error = e.message
                )
            }
        }
    }

    /**
     * 更新足迹
     */
    fun updateFootprint(footprint: Footprint) {
        viewModelScope.launch {
            _state.value = _state.value.copy(isLoading = true)
            try {
                footprintRepository.updateFootprint(footprint)
                _state.value = _state.value.copy(isLoading = false, isSuccess = true)
            } catch (e: Exception) {
                _state.value = _state.value.copy(
                    isLoading = false,
                    error = e.message
                )
            }
        }
    }

    /**
     * 删除足迹
     */
    fun deleteFootprint(footprint: Footprint) {
        viewModelScope.launch {
            _state.value = _state.value.copy(isLoading = true)
            try {
                footprintRepository.deleteFootprint(footprint)
                _state.value = _state.value.copy(isLoading = false, isDeleted = true)
            } catch (e: Exception) {
                _state.value = _state.value.copy(
                    isLoading = false,
                    error = e.message
                )
            }
        }
    }

    /**
     * 重置状态
     */
    fun resetState() {
        _state.value = EditState()
    }
}

/**
 * 编辑状态
 */
data class EditState(
    val isLoading: Boolean = false,
    val isSuccess: Boolean = false,
    val isDeleted: Boolean = false,
    val error: String? = null
)
