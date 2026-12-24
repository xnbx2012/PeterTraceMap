package com.example.tracemap.presentation.settings

import android.content.ContentResolver
import android.content.Intent
import android.net.Uri
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.tracemap.data.model.GitHubRelease
import com.example.tracemap.data.preferences.ThemeMode
import com.example.tracemap.data.preferences.UserPreferencesRepository
import com.example.tracemap.data.service.AutoCheckInManager
import com.example.tracemap.data.service.DiscoveredFootprint
import com.example.tracemap.data.service.ExifScanEvent
import com.example.tracemap.data.service.PhotoExifScanner
import com.example.tracemap.data.service.TravelRecordScanner
import com.example.tracemap.data.service.UpdateChecker
import com.example.tracemap.domain.model.AdminLevel
import com.example.tracemap.domain.model.Footprint
import com.example.tracemap.domain.repository.FootprintRepository
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.Flow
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

enum class ScanSource(val title: String) {
    ALBUM("相册照片和视频"),
    SMS("出行与欢迎短信"),
    CALENDAR("系统日历行程")
}

sealed class UpdateCheckState {
    object Idle : UpdateCheckState()
    object Checking : UpdateCheckState()
    data class Available(val release: GitHubRelease) : UpdateCheckState()
    object UpToDate : UpdateCheckState()
    data class Error(val message: String) : UpdateCheckState()
}

sealed class ScanImportState {
    object Idle : ScanImportState()
    data class Scanning(
        val source: ScanSource,
        val scanned: Int,
        val total: Int,
        val matchedItems: Int,
        val uniquePlaces: Int,
        val latestPlace: String,
        val stageLabel: String
    ) : ScanImportState()
    data class Preview(
        val source: ScanSource,
        val summaryHint: String,
        val items: List<DiscoveredFootprint>,
        val selectedKeys: Set<String>
    ) : ScanImportState()
    object Importing : ScanImportState()
    data class Error(val source: ScanSource, val message: String) : ScanImportState()
}

@HiltViewModel
class SettingsViewModel @Inject constructor(
    private val footprintRepository: FootprintRepository,
    private val updateChecker: UpdateChecker,
    private val prefs: UserPreferencesRepository,
    private val photoExifScanner: PhotoExifScanner,
    private val travelRecordScanner: TravelRecordScanner,
    private val autoCheckInManager: AutoCheckInManager
) : ViewModel() {

    private val jsonFormat = Json {
        ignoreUnknownKeys = true
        encodeDefaults = true
    }

    private val _state = MutableStateFlow(
        SettingsState(
            currentVersion = updateChecker.getCurrentVersion().versionName,
            themeMode = prefs.themeMode.value,
            autoCheckInEnabled = prefs.autoCheckInEnabled.value,
            lastAutoCheckInPlace = prefs.lastAutoCheckInPlace.value,
            autoSyncOnLaunchEnabled = prefs.autoSyncOnLaunchEnabled.value,
            lastAutoSyncSummary = prefs.lastAutoSyncSummary.value
        )
    )
    val state: StateFlow<SettingsState> = _state.asStateFlow()

    private var scanJob: Job? = null

    init {
        viewModelScope.launch {
            prefs.themeMode.collect { mode ->
                _state.update { it.copy(themeMode = mode) }
            }
        }
        viewModelScope.launch {
            prefs.autoCheckInEnabled.collect { enabled ->
                _state.update { it.copy(autoCheckInEnabled = enabled) }
            }
        }
        viewModelScope.launch {
            prefs.lastAutoCheckInPlace.collect { place ->
                _state.update { it.copy(lastAutoCheckInPlace = place) }
            }
        }
        viewModelScope.launch {
            prefs.autoSyncOnLaunchEnabled.collect { enabled ->
                _state.update { it.copy(autoSyncOnLaunchEnabled = enabled) }
            }
        }
        viewModelScope.launch {
            prefs.lastAutoSyncSummary.collect { summary ->
                _state.update { it.copy(lastAutoSyncSummary = summary) }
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

    fun enableAutoCheckIn() {
        autoCheckInManager.enableAutoCheckIn()
        _state.update { it.copy(message = "已开启跨城自动打卡，到达新地方会自动帮您记录") }
    }

    fun disableAutoCheckIn() {
        autoCheckInManager.disableAutoCheckIn()
        _state.update { it.copy(message = "已关闭跨城自动打卡") }
    }

    fun setAutoSyncOnLaunchEnabled(enabled: Boolean) {
        prefs.setAutoSyncOnLaunchEnabled(enabled)
        _state.update {
            it.copy(
                message = if (enabled) "已开启：每次打开应用自动增量更新足迹" else "已关闭自动增量更新"
            )
        }
    }

    fun resetScanCheckpoints() {
        prefs.resetAllScanCheckpoints()
        _state.update {
            it.copy(message = "已重置增量进度，下次扫描将重新检查全部记录（已记录的仍会自动跳过）")
        }
    }

    fun startAlbumScan(includeImages: Boolean, includeVideos: Boolean) {
        runScan(
            source = ScanSource.ALBUM,
            flow = photoExifScanner.scanAlbumMedia(
                includeImages = includeImages,
                includeVideos = includeVideos,
                sinceAddedSec = prefs.lastAlbumScanSec
            )
        )
    }

    fun startSmsScan() {
        runScan(
            source = ScanSource.SMS,
            flow = travelRecordScanner.scanSms(sinceMillis = prefs.lastSmsScanMillis)
        )
    }

    fun startCalendarScan() {
        runScan(
            source = ScanSource.CALENDAR,
            flow = travelRecordScanner.scanCalendar(sinceMillis = prefs.lastCalendarScanMillis)
        )
    }

    private fun runScan(source: ScanSource, flow: Flow<ExifScanEvent>) {
        scanJob?.cancel()
        scanJob = viewModelScope.launch {
            _state.update {
                it.copy(
                    scanState = ScanImportState.Scanning(
                        source = source,
                        scanned = 0,
                        total = 0,
                        matchedItems = 0,
                        uniquePlaces = 0,
                        latestPlace = "",
                        stageLabel = "正在准备扫描…"
                    )
                )
            }
            flow.collect { event ->
                when (event) {
                    is ExifScanEvent.Progress -> {
                        _state.update {
                            it.copy(
                                scanState = ScanImportState.Scanning(
                                    source = source,
                                    scanned = event.scanned,
                                    total = event.total,
                                    matchedItems = event.matchedItems,
                                    uniquePlaces = event.uniquePlaces,
                                    latestPlace = event.latestPlace,
                                    stageLabel = event.stageLabel
                                )
                            )
                        }
                    }
                    is ExifScanEvent.Completed -> {
                        if (event.maxMediaTimestamp > 0L) {
                            when (source) {
                                ScanSource.ALBUM -> prefs.setLastAlbumScanSec(event.maxMediaTimestamp)
                                ScanSource.SMS -> prefs.setLastSmsScanMillis(event.maxMediaTimestamp)
                                ScanSource.CALENDAR -> prefs.setLastCalendarScanMillis(event.maxMediaTimestamp)
                            }
                        }
                        val defaultSelected = event.discovered
                            .filter { !it.alreadyExists }
                            .map { it.uniqueKey }
                            .toSet()
                        val timeStr = SimpleDateFormat("MM-dd HH:mm", Locale.CHINA).format(Date())
                        prefs.setLastAutoSyncSummary("上次同步 $timeStr · 发现 ${defaultSelected.size} 条新增")
                        _state.update {
                            it.copy(
                                scanState = ScanImportState.Preview(
                                    source = source,
                                    summaryHint = event.summaryHint,
                                    items = event.discovered,
                                    selectedKeys = defaultSelected
                                )
                            )
                        }
                    }
                    is ExifScanEvent.Failed -> {
                        _state.update {
                            it.copy(scanState = ScanImportState.Error(source, event.message))
                        }
                    }
                }
            }
        }
    }

    fun togglePreviewSelection(uniqueKey: String) {
        _state.update { s ->
            val p = s.scanState as? ScanImportState.Preview ?: return@update s
            val next = if (uniqueKey in p.selectedKeys) {
                p.selectedKeys - uniqueKey
            } else {
                p.selectedKeys + uniqueKey
            }
            s.copy(scanState = p.copy(selectedKeys = next))
        }
    }

    fun cancelScan() {
        scanJob?.cancel()
        scanJob = null
        _state.update { it.copy(scanState = ScanImportState.Idle) }
    }

    fun confirmSelectedImport() {
        val preview = _state.value.scanState as? ScanImportState.Preview ?: return
        val chosen = preview.items.filter { !it.alreadyExists && it.uniqueKey in preview.selectedKeys }
        if (chosen.isEmpty()) {
            _state.update { it.copy(scanState = ScanImportState.Idle) }
            return
        }
        viewModelScope.launch {
            _state.update { it.copy(scanState = ScanImportState.Importing) }
            try {
                val added = photoExifScanner.importDiscovered(chosen)
                _state.update {
                    it.copy(
                        scanState = ScanImportState.Idle,
                        message = if (added > 0) "已成功导入 $added 条新足迹" else "所选地点都已经记录过啦"
                    )
                }
            } catch (e: Exception) {
                _state.update {
                    it.copy(
                        scanState = ScanImportState.Idle,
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
                prefs.resetAllScanCheckpoints()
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
    val autoCheckInEnabled: Boolean = false,
    val lastAutoCheckInPlace: String = "",
    val autoSyncOnLaunchEnabled: Boolean = true,
    val lastAutoSyncSummary: String = "",
    val currentVersion: String = "2.1",
    val message: String? = null,
    val showClearConfirm: Boolean = false,
    val updateState: UpdateCheckState = UpdateCheckState.Idle,
    val scanState: ScanImportState = ScanImportState.Idle,
    val downloadIntent: Intent? = null
)
