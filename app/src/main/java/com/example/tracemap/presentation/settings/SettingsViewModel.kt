package com.example.tracemap.presentation.settings

import android.content.ContentResolver
import android.content.Intent
import android.net.Uri
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.tracemap.data.model.GitHubRelease
import com.example.tracemap.data.preferences.ThemeMode
import com.example.tracemap.data.preferences.UserPreferencesRepository
import com.example.tracemap.data.service.DiscoveredFootprint
import com.example.tracemap.data.service.ExifScanEvent
import com.example.tracemap.data.service.PhotoExifScanner
import com.example.tracemap.data.service.UpdateChecker
import com.example.tracemap.domain.model.AdminLevel
import com.example.tracemap.domain.model.Footprint
import com.example.tracemap.domain.repository.FootprintRepository
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.io.BufferedReader
import java.io.InputStreamReader
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import javax.inject.Inject

sealed class UpdateCheckState {
    object Idle : UpdateCheckState()
    object Checking : UpdateCheckState()
    data class Available(val release: GitHubRelease) : UpdateCheckState()
    object UpToDate : UpdateCheckState()
    data class Error(val message: String) : UpdateCheckState()
}

sealed class ExifImportState {
    object Idle : ExifImportState()
    data class Scanning(
        val scanned: Int,
        val total: Int,
        val matchedPhotos: Int,
        val uniquePlaces: Int,
        val latestPlace: String
    ) : ExifImportState()
    data class Preview(
        val totalPhotos: Int,
        val matchedPhotos: Int,
        val items: List<DiscoveredFootprint>
    ) : ExifImportState()
    object Importing : ExifImportState()
    data class Error(val message: String) : ExifImportState()
}

@HiltViewModel
class SettingsViewModel @Inject constructor(
    private val footprintRepository: FootprintRepository,
    private val updateChecker: UpdateChecker,
    private val prefs: UserPreferencesRepository,
    private val photoExifScanner: PhotoExifScanner
) : ViewModel() {

    private val jsonFormat = Json {
        ignoreUnknownKeys = true
        encodeDefaults = true
    }

    private val _state = MutableStateFlow(
        SettingsState(
            currentVersion = updateChecker.getCurrentVersion().versionName,
            themeMode = prefs.themeMode.value
        )
    )
    val state: StateFlow<SettingsState> = _state.asStateFlow()

    private var exifScanJob: Job? = null

    init {
        viewModelScope.launch {
            prefs.themeMode.collect { mode ->
                _state.update { it.copy(themeMode = mode) }
            }
        }
        viewModelScope.launch {
            footprintRepository.getAllFootprints().collect {
                val stats = footprintRepository.getStatistics()
                _state.update { s -> s.copy(statistics = stats) }
            }
        }
    }

    fun setThemeMode(mode: ThemeMode) {
        prefs.setThemeMode(mode)
    }

    fun startExifScan() {
        exifScanJob?.cancel()
        exifScanJob = viewModelScope.launch {
            _state.update {
                it.copy(exifState = ExifImportState.Scanning(0, 0, 0, 0, ""))
            }
            photoExifScanner.scanAllPhotos().collect { event ->
                when (event) {
                    is ExifScanEvent.Progress -> {
                        _state.update {
                            it.copy(
                                exifState = ExifImportState.Scanning(
                                    scanned = event.scanned,
                                    total = event.total,
                                    matchedPhotos = event.matchedPhotos,
                                    uniquePlaces = event.uniquePlaces,
                                    latestPlace = event.latestPlace
                                )
                            )
                        }
                    }
                    is ExifScanEvent.Completed -> {
                        _state.update {
                            it.copy(
                                exifState = ExifImportState.Preview(
                                    totalPhotos = event.totalPhotos,
                                    matchedPhotos = event.matchedPhotos,
                                    items = event.discovered
                                )
                            )
                        }
                    }
                    is ExifScanEvent.Failed -> {
                        _state.update {
                            it.copy(exifState = ExifImportState.Error(event.message))
                        }
                    }
                }
            }
        }
    }

    fun cancelExifScan() {
        exifScanJob?.cancel()
        exifScanJob = null
        _state.update { it.copy(exifState = ExifImportState.Idle) }
    }

    fun confirmExifImport(items: List<DiscoveredFootprint>) {
        viewModelScope.launch {
            _state.update { it.copy(exifState = ExifImportState.Importing) }
            try {
                val added = photoExifScanner.importDiscovered(items)
                _state.update {
                    it.copy(
                        exifState = ExifImportState.Idle,
                        message = if (added > 0) "已自动导入 $added 条新足迹" else "所有识别出的地点都已记录过啦"
                    )
                }
            } catch (e: Exception) {
                _state.update {
                    it.copy(
                        exifState = ExifImportState.Idle,
                        message = "导入失败：${e.message}"
                    )
                }
            }
        }
    }

    fun exportJson(uri: Uri, contentResolver: ContentResolver) {
        viewModelScope.launch {
            try {
                val footprints = withContext(Dispatchers.IO) {
                    footprintRepository.getAllFootprintsOnce()
                }
                val jsonString = jsonFormat.encodeToString(footprints)
                withContext(Dispatchers.IO) {
                    contentResolver.openOutputStream(uri)?.use { out ->
                        out.write(jsonString.toByteArray(Charsets.UTF_8))
                    } ?: throw Exception("无法写入文件")
                }
                _state.update { it.copy(message = "备份成功（共 ${footprints.size} 条记录）") }
            } catch (e: Exception) {
                _state.update { it.copy(message = "备份失败：${e.message}") }
            }
        }
    }

    fun importJson(uri: Uri, contentResolver: ContentResolver) {
        viewModelScope.launch {
            try {
                val jsonString = withContext(Dispatchers.IO) {
                    contentResolver.openInputStream(uri)?.use { input ->
                        BufferedReader(InputStreamReader(input)).readText()
                    } ?: throw Exception("无法读取文件")
                }
                val footprints = jsonFormat.decodeFromString<List<Footprint>>(jsonString)
                footprintRepository.importFootprints(footprints)
                _state.update { it.copy(message = "恢复成功（共 ${footprints.size} 条记录）") }
            } catch (e: Exception) {
                _state.update { it.copy(message = "恢复失败：${e.message}") }
            }
        }
    }

    fun exportCsv(uri: Uri, contentResolver: ContentResolver) {
        viewModelScope.launch {
            try {
                val footprints = withContext(Dispatchers.IO) {
                    footprintRepository.getAllFootprintsOnce()
                }
                val dateFormat = SimpleDateFormat("yyyy-MM-dd", Locale.CHINA)
                val csv = buildString {
                    // Add UTF-8 BOM so Excel opens Chinese correctly
                    append('\uFEFF')
                    appendLine("地点,访问日期,备注")
                    for (fp in footprints) {
                        val safeName = fp.adminName.replace("\"", "\"\"")
                        val safeNote = (fp.note ?: "").replace("\"", "\"\"")
                        appendLine("\"$safeName\",\"${dateFormat.format(Date(fp.visitDate))}\",\"$safeNote\"")
                    }
                }
                withContext(Dispatchers.IO) {
                    contentResolver.openOutputStream(uri)?.use { out ->
                        out.write(csv.toByteArray(Charsets.UTF_8))
                    } ?: throw Exception("无法写入文件")
                }
                _state.update { it.copy(message = "表格导出成功（共 ${footprints.size} 条记录）") }
            } catch (e: Exception) {
                _state.update { it.copy(message = "导出失败：${e.message}") }
            }
        }
    }

    fun showClearConfirm() {
        _state.update { it.copy(showClearConfirm = true) }
    }

    fun dismissClearConfirm() {
        _state.update { it.copy(showClearConfirm = false) }
    }

    fun confirmClearAll() {
        viewModelScope.launch {
            try {
                footprintRepository.deleteAllFootprints()
                _state.update {
                    it.copy(showClearConfirm = false, message = "已清空全部足迹")
                }
            } catch (e: Exception) {
                _state.update {
                    it.copy(showClearConfirm = false, message = "清空失败：${e.message}")
                }
            }
        }
    }

    fun checkForUpdate() {
        viewModelScope.launch {
            _state.update { it.copy(updateState = UpdateCheckState.Checking) }
            val current = updateChecker.getCurrentVersion().versionName
            updateChecker.checkForUpdate()
                .onSuccess { release ->
                    _state.update {
                        it.copy(
                            currentVersion = current,
                            updateState = if (release != null) {
                                UpdateCheckState.Available(release)
                            } else {
                                UpdateCheckState.UpToDate
                            }
                        )
                    }
                }
                .onFailure { e ->
                    _state.update {
                        it.copy(
                            currentVersion = current,
                            updateState = UpdateCheckState.Error(e.message ?: "网络连接失败，请稍后重试")
                        )
                    }
                }
        }
    }

    fun downloadUpdate(release: GitHubRelease) {
        val url = updateChecker.getApkDownloadUrl(release)
        val intent = Intent(Intent.ACTION_VIEW, Uri.parse(url)).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        _state.update {
            it.copy(
                downloadIntent = intent,
                updateState = UpdateCheckState.Idle
            )
        }
    }

    fun consumeDownloadIntent() {
        _state.update { it.copy(downloadIntent = null) }
    }

    fun dismissUpdateDialog() {
        _state.update { it.copy(updateState = UpdateCheckState.Idle) }
    }

    fun clearMessage() {
        _state.update { it.copy(message = null) }
    }
}

data class SettingsState(
    val statistics: Map<AdminLevel, Int> = emptyMap(),
    val themeMode: ThemeMode = ThemeMode.SYSTEM,
    val currentVersion: String = "2.0",
    val message: String? = null,
    val showClearConfirm: Boolean = false,
    val updateState: UpdateCheckState = UpdateCheckState.Idle,
    val exifState: ExifImportState = ExifImportState.Idle,
    val downloadIntent: Intent? = null
)
