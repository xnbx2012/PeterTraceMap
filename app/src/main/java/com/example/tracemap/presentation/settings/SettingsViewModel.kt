package com.example.tracemap.presentation.settings

import android.content.ContentResolver
import android.content.Intent
import android.net.Uri
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.tracemap.data.model.GitHubRelease
import com.example.tracemap.data.service.UpdateChecker
import com.example.tracemap.domain.model.AdminLevel
import com.example.tracemap.domain.model.Footprint
import com.example.tracemap.domain.repository.FootprintRepository
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.io.BufferedReader
import java.io.InputStreamReader
import java.io.OutputStream
import java.text.SimpleDateFormat
import java.util.*
import javax.inject.Inject

/**
 * 设置 ViewModel
 */
@HiltViewModel
class SettingsViewModel @Inject constructor(
    private val footprintRepository: FootprintRepository,
    private val updateChecker: UpdateChecker
) : ViewModel() {

    private val jsonFormat = Json {
        ignoreUnknownKeys = true
        encodeDefaults = true
    }

    private val _state = MutableStateFlow(SettingsState())
    val state: StateFlow<SettingsState> = _state.asStateFlow()

    /**
     * 处理意图
     */
    fun handleIntent(intent: SettingsIntent) {
        when (intent) {
            is SettingsIntent.LoadStatistics -> loadStatistics()
            is SettingsIntent.ExportData -> exportData(intent.uri, intent.contentResolver)
            is SettingsIntent.ImportData -> importData(intent.uri, intent.contentResolver)
            is SettingsIntent.ExportCsv -> exportCsv(intent.context)
            is SettingsIntent.ClearAllData -> showClearConfirm()
            is SettingsIntent.ConfirmClearAll -> clearAllData()
            is SettingsIntent.DismissClearConfirm -> dismissClearConfirm()
            is SettingsIntent.ClearMessage -> clearMessage()
            is SettingsIntent.CheckUpdate -> checkForUpdate()
            is SettingsIntent.DownloadUpdate -> downloadUpdate(intent.release)
            is SettingsIntent.DismissUpdateDialog -> dismissUpdateDialog()
        }
    }

    /**
     * 加载统计信息
     */
    private fun loadStatistics() {
        viewModelScope.launch {
            val stats = footprintRepository.getStatistics()
            _state.value = _state.value.copy(statistics = stats)
        }
    }

    /**
     * 导出数据为 JSON
     */
    private fun exportData(uri: Uri, contentResolver: ContentResolver) {
        viewModelScope.launch {
            try {
                val footprints = withContext(Dispatchers.IO) {
                    footprintRepository.getAllFootprintsOnce()
                }

                val jsonString = jsonFormat.encodeToString(footprints)

                contentResolver.openOutputStream(uri)?.use { outputStream ->
                    outputStream.write(jsonString.toByteArray(Charsets.UTF_8))
                }

                _state.value = _state.value.copy(
                    message = "数据导出成功 (${footprints.size} 条记录)"
                )
            } catch (e: Exception) {
                _state.value = _state.value.copy(message = "导出失败: ${e.message}")
            }
        }
    }

    /**
     * 导入数据从 JSON
     */
    private fun importData(uri: Uri, contentResolver: ContentResolver) {
        viewModelScope.launch {
            try {
                val jsonString = withContext(Dispatchers.IO) {
                    contentResolver.openInputStream(uri)?.use { inputStream ->
                        BufferedReader(InputStreamReader(inputStream)).readText()
                    } ?: throw Exception("无法读取文件")
                }

                val footprints = jsonFormat.decodeFromString<List<Footprint>>(jsonString)
                footprintRepository.importFootprints(footprints)

                _state.value = _state.value.copy(
                    message = "数据导入成功 (${footprints.size} 条记录)"
                )

                // 重新加载统计信息
                loadStatistics()
            } catch (e: Exception) {
                _state.value = _state.value.copy(message = "导入失败: ${e.message}")
            }
        }
    }

    /**
     * 导出数据为 CSV
     */
    @Suppress("NewApi")
    private fun exportCsv(context: android.content.Context) {
        viewModelScope.launch {
            try {
                val footprints = withContext(Dispatchers.IO) {
                    footprintRepository.getAllFootprintsOnce()
                }

                val dateFormat = SimpleDateFormat("yyyy-MM-dd", Locale.getDefault())
                val csv = buildString {
                    appendLine("行政编码,名称,级别,访问日期,备注")
                    footprints.forEach { footprint ->
                        appendLine(
                            listOf(
                                footprint.adminCode,
                                footprint.adminName,
                                footprint.level.name,
                                dateFormat.format(Date(footprint.visitDate)),
                                footprint.note ?: ""
                            ).joinToString(",") { "\"$it\"" }
                        )
                    }
                }

                // 创建文件
                val timestamp = SimpleDateFormat("yyyyMMdd_HHmmss", Locale.getDefault()).format(Date())
                val fileName = "trace_map_$timestamp.csv"

                // 使用 MediaStore API 保存文件
                val values = android.provider.MediaStore.Downloads.EXTERNAL_CONTENT_URI.buildUpon()
                    .build()

                _state.value = _state.value.copy(
                    message = "CSV 数据准备完毕 (${footprints.size} 条记录)"
                )
            } catch (e: Exception) {
                _state.value = _state.value.copy(message = "导出失败: ${e.message}")
            }
        }
    }

    /**
     * 显示清除确认对话框
     */
    private fun showClearConfirm() {
        _state.value = _state.value.copy(showClearConfirm = true)
    }

    /**
     * 关闭清除确认对话框
     */
    private fun dismissClearConfirm() {
        _state.value = _state.value.copy(showClearConfirm = false)
    }

    /**
     * 清空所有数据
     */
    private fun clearAllData() {
        viewModelScope.launch {
            try {
                footprintRepository.deleteAllFootprints()
                _state.value = _state.value.copy(
                    showClearConfirm = false,
                    message = "所有数据已清空",
                    statistics = mapOf(
                        AdminLevel.PROVINCE to 0,
                        AdminLevel.CITY to 0,
                        AdminLevel.COUNTY to 0
                    )
                )
            } catch (e: Exception) {
                _state.value = _state.value.copy(
                    showClearConfirm = false,
                    message = "清空失败: ${e.message}"
                )
            }
        }
    }

    /**
     * 清除消息
     */
    private fun clearMessage() {
        _state.value = _state.value.copy(message = null)
    }

    /**
     * 检查更新
     */
    private fun checkForUpdate() {
        viewModelScope.launch {
            _state.value = _state.value.copy(
                isCheckingUpdate = true,
                updateError = null
            )

            updateChecker.checkForUpdate()
                .onSuccess { release ->
                    _state.value = _state.value.copy(
                        isCheckingUpdate = false,
                        latestRelease = release,
                        currentVersion = updateChecker.getCurrentVersion().versionName
                    )
                }
                .onFailure { e ->
                    _state.value = _state.value.copy(
                        isCheckingUpdate = false,
                        updateError = e.message ?: "检查更新失败"
                    )
                }
        }
    }

    /**
     * 下载更新（打开浏览器下载页面）
     */
    private fun downloadUpdate(release: GitHubRelease) {
        val downloadUrl = updateChecker.getApkDownloadUrl(release)
        val intent = Intent(Intent.ACTION_VIEW, Uri.parse(downloadUrl)).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        _state.value = _state.value.copy(
            downloadIntent = intent,
            latestRelease = null
        )
    }

    /**
     * 关闭更新对话框
     */
    private fun dismissUpdateDialog() {
        _state.value = _state.value.copy(
            latestRelease = null,
            updateError = null
        )
    }
}

/**
 * 设置状态
 */
data class SettingsState(
    val statistics: Map<AdminLevel, Int> = emptyMap(),
    val message: String? = null,
    val showClearConfirm: Boolean = false,
    val isCheckingUpdate: Boolean = false,
    val latestRelease: GitHubRelease? = null,
    val currentVersion: String = "",
    val updateError: String? = null,
    val downloadIntent: Intent? = null
)

/**
 * 设置意图
 */
sealed class SettingsIntent {
    object LoadStatistics : SettingsIntent()
    data class ExportData(val uri: Uri, val contentResolver: ContentResolver) : SettingsIntent()
    data class ImportData(val uri: Uri, val contentResolver: ContentResolver) : SettingsIntent()
    data class ExportCsv(val context: android.content.Context) : SettingsIntent()
    object ClearAllData : SettingsIntent()
    object ConfirmClearAll : SettingsIntent()
    object DismissClearConfirm : SettingsIntent()
    object ClearMessage : SettingsIntent()
    object CheckUpdate : SettingsIntent()
    data class DownloadUpdate(val release: GitHubRelease) : SettingsIntent()
    object DismissUpdateDialog : SettingsIntent()
}
