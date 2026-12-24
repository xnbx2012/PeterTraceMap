package com.example.tracemap.presentation.settings

import android.Manifest
import android.app.Activity
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.BrightnessAuto
import androidx.compose.material.icons.rounded.CalendarMonth
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.material.icons.rounded.CloudDownload
import androidx.compose.material.icons.rounded.CloudUpload
import androidx.compose.material.icons.rounded.DarkMode
import androidx.compose.material.icons.rounded.DeleteForever
import androidx.compose.material.icons.rounded.LightMode
import androidx.compose.material.icons.rounded.MyLocation
import androidx.compose.material.icons.rounded.PhotoLibrary
import androidx.compose.material.icons.rounded.Sms
import androidx.compose.material.icons.rounded.SystemUpdate
import androidx.compose.material.icons.rounded.TableChart
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.core.content.ContextCompat
import androidx.hilt.navigation.compose.hiltViewModel
import com.example.tracemap.data.preferences.ThemeMode
import com.example.tracemap.domain.model.AdminLevel
import com.example.tracemap.presentation.components.CheckingUpdateDialog
import com.example.tracemap.presentation.components.NoUpdateDialog
import com.example.tracemap.presentation.components.PermissionPromptKind
import com.example.tracemap.presentation.components.PermissionRationaleDialog
import com.example.tracemap.presentation.components.UpdateDialog
import com.example.tracemap.presentation.components.UpdateErrorDialog
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * 现代化适老化设置页（v2.1）：
 * - 每申请一项权限前，先弹窗用简短口语告诉用户用途
 * - 自动寻找足迹：相册（照片+短视频）/ 出行与欢迎短信 / 系统日历行程
 * - 跨城自动打卡：低耗电网络定位后台记录
 * - 外观切换 / 备份恢复 / 导出表格 / 检查更新
 */
@Composable
fun SettingsScreen(
    onShowMessage: (String) -> Unit,
    viewModel: SettingsViewModel = hiltViewModel()
) {
    val state by viewModel.state.collectAsState()
    val context = LocalContext.current

    // Currently shown friendly conversational permission dialog
    var pendingRationale by remember { mutableStateOf<PermissionPromptKind?>(null) }

    fun isGranted(permission: String): Boolean {
        return ContextCompat.checkSelfPermission(context, permission) == PackageManager.PERMISSION_GRANTED
    }

    LaunchedEffect(state.message) {
        state.message?.let { msg ->
            onShowMessage(msg)
            viewModel.clearMessage()
        }
    }

    LaunchedEffect(state.downloadIntent) {
        state.downloadIntent?.let { intent ->
            context.startActivity(intent)
            viewModel.consumeDownloadIntent()
        }
    }

    // ---- Step-by-step launchers (every single one preceded by PermissionRationaleDialog) ----

    // 1. Album (Photos + Videos)
    val albumPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestMultiplePermissions()
    ) { grants ->
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            val imgOk = grants[Manifest.permission.READ_MEDIA_IMAGES] == true || isGranted(Manifest.permission.READ_MEDIA_IMAGES)
            val vidOk = grants[Manifest.permission.READ_MEDIA_VIDEO] == true || isGranted(Manifest.permission.READ_MEDIA_VIDEO)
            if (imgOk || vidOk) {
                viewModel.startAlbumScan(includeImages = imgOk, includeVideos = vidOk)
            } else {
                onShowMessage("没有允许读取相册，暂时没法扫描照片和视频哦")
            }
        } else {
            val ok = grants[Manifest.permission.READ_EXTERNAL_STORAGE] == true || isGranted(Manifest.permission.READ_EXTERNAL_STORAGE)
            if (ok) {
                viewModel.startAlbumScan(includeImages = true, includeVideos = true)
            } else {
                onShowMessage("没有允许读取相册，暂时没法扫描照片和视频哦")
            }
        }
    }

    // 2. SMS
    val smsPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { granted ->
        if (granted) {
            viewModel.startSmsScan()
        } else {
            onShowMessage("没有允许读取短信，暂时没法帮您找出行短信哦")
        }
    }

    // 3. Calendar
    val calendarPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { granted ->
        if (granted) {
            viewModel.startCalendarScan()
        } else {
            onShowMessage("没有允许读取日历，暂时没法整理日历行程哦")
        }
    }

    // 4. Auto check-in chain: COARSE_LOCATION -> BACKGROUND_LOCATION -> POST_NOTIFICATIONS
    val notificationPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { _ ->
        viewModel.enableAutoCheckIn()
    }

    fun continueToNotificationOrEnable() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
            !isGranted(Manifest.permission.POST_NOTIFICATIONS)
        ) {
            pendingRationale = PermissionPromptKind.NOTIFICATIONS
        } else {
            viewModel.enableAutoCheckIn()
        }
    }

    val backgroundLocationLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { granted ->
        if (!granted) {
            onShowMessage("没选“始终允许”也可以用，会在您打开 App 时自动帮您打卡")
        }
        continueToNotificationOrEnable()
    }

    fun continueToBackgroundOrNext() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q &&
            !isGranted(Manifest.permission.ACCESS_BACKGROUND_LOCATION)
        ) {
            pendingRationale = PermissionPromptKind.LOCATION_BACKGROUND
        } else {
            continueToNotificationOrEnable()
        }
    }

    val coarseLocationLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { granted ->
        if (granted) {
            continueToBackgroundOrNext()
        } else {
            onShowMessage("没有允许获取大概位置，没法开启自动打卡哦")
        }
    }

    // ---- Trigger helpers ----

    fun requestAlbumScan() {
        val needed = buildList {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                add(Manifest.permission.READ_MEDIA_IMAGES)
                add(Manifest.permission.READ_MEDIA_VIDEO)
            } else {
                add(Manifest.permission.READ_EXTERNAL_STORAGE)
            }
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                add(Manifest.permission.ACCESS_MEDIA_LOCATION)
            }
        }
        val allGranted = needed.all { isGranted(it) }
        if (allGranted) {
            viewModel.startAlbumScan(includeImages = true, includeVideos = true)
        } else {
            pendingRationale = PermissionPromptKind.ALBUM_MEDIA
        }
    }

    fun requestSmsScan() {
        if (isGranted(Manifest.permission.READ_SMS)) {
            viewModel.startSmsScan()
        } else {
            pendingRationale = PermissionPromptKind.SMS
        }
    }

    fun requestCalendarScan() {
        if (isGranted(Manifest.permission.READ_CALENDAR)) {
            viewModel.startCalendarScan()
        } else {
            pendingRationale = PermissionPromptKind.CALENDAR
        }
    }

    fun requestEnableAutoCheckIn() {
        if (!isGranted(Manifest.permission.ACCESS_COARSE_LOCATION)) {
            pendingRationale = PermissionPromptKind.LOCATION_COARSE
        } else {
            continueToBackgroundOrNext()
        }
    }

    // Backup / Restore / CSV launchers
    val exportJsonLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument("application/json")
    ) { uri ->
        uri?.let { viewModel.exportJson(it, context.contentResolver) }
    }

    val importJsonLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.StartActivityForResult()
    ) { result ->
        if (result.resultCode == Activity.RESULT_OK) {
            result.data?.data?.let { viewModel.importJson(it, context.contentResolver) }
        }
    }

    val exportCsvLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument("text/csv")
    ) { uri ->
        uri?.let { viewModel.exportCsv(it, context.contentResolver) }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .statusBarsPadding()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 16.dp)
            .padding(top = 14.dp, bottom = 28.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        Text(
            text = "设置",
            style = MaterialTheme.typography.displaySmall,
            color = MaterialTheme.colorScheme.onBackground
        )

        // Hero Card: Automatic footprint discovery (Album Photos+Videos / SMS / Calendar)
        SettingsCard(title = "自动寻找我去过的地方") {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(bottom = 8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "打开应用自动增量更新",
                        style = MaterialTheme.typography.titleSmall.copy(fontSize = 16.sp, fontWeight = FontWeight.SemiBold),
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    Text(
                        text = if (state.lastAutoSyncSummary.isNotBlank()) {
                            state.lastAutoSyncSummary
                        } else {
                            "自动扫描新增照片、短信和日历，已记录的不重复"
                        },
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                Spacer(modifier = Modifier.width(8.dp))
                Switch(
                    checked = state.autoSyncOnLaunchEnabled,
                    onCheckedChange = { viewModel.setAutoSyncOnLaunchEnabled(it) }
                )
            }
            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
            Spacer(modifier = Modifier.height(6.dp))
            Text(
                text = "手动扫描也为增量模式，全部在手机本地离线完成，绝不重复记录。",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(bottom = 6.dp)
            )
            SettingsActionRow(
                icon = Icons.Rounded.PhotoLibrary,
                title = "扫描相册（照片和视频）",
                subtitle = "读取新增拍摄地点，找回照片和短视频足迹",
                onClick = { requestAlbumScan() }
            )
            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
            SettingsActionRow(
                icon = Icons.Rounded.Sms,
                title = "扫描出行和欢迎短信",
                subtitle = "识别新增的移动/联通/电信欢迎语、车票和酒店",
                onClick = { requestSmsScan() }
            )
            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
            SettingsActionRow(
                icon = Icons.Rounded.CalendarMonth,
                title = "扫描系统日历行程",
                subtitle = "识别手机日历里的新增车票和航班",
                onClick = { requestCalendarScan() }
            )
            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 6.dp),
                horizontalArrangement = Arrangement.End
            ) {
                TextButton(onClick = { viewModel.resetScanCheckpoints() }) {
                    Text("重置增量记录（全量重扫）", style = MaterialTheme.typography.labelMedium)
                }
            }
        }

        // Low-power background auto check-in card
        Surface(
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(22.dp),
            color = if (state.autoCheckInEnabled) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surface,
            border = BorderStroke(
                1.dp,
                if (state.autoCheckInEnabled) MaterialTheme.colorScheme.primary.copy(alpha = 0.35f)
                else MaterialTheme.colorScheme.outlineVariant
            )
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 16.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Box(
                    modifier = Modifier
                        .size(44.dp)
                        .clip(CircleShape)
                        .background(
                            if (state.autoCheckInEnabled) MaterialTheme.colorScheme.primary
                            else MaterialTheme.colorScheme.primary.copy(alpha = 0.12f)
                        ),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        Icons.Rounded.MyLocation,
                        contentDescription = null,
                        tint = if (state.autoCheckInEnabled) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(24.dp)
                    )
                }
                Spacer(modifier = Modifier.width(12.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "跨城自动打卡",
                        style = MaterialTheme.typography.titleMedium,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    Text(
                        text = when {
                            state.autoCheckInEnabled && state.lastAutoCheckInPlace.isNotBlank() ->
                                "已开启 · 上次打卡：${state.lastAutoCheckInPlace}"
                            state.autoCheckInEnabled ->
                                "已开启 · 到了新区县自动点亮地图（很省电）"
                            else ->
                                "开启后，以后去新地方不用手动记"
                        },
                        style = MaterialTheme.typography.bodySmall,
                        color = if (state.autoCheckInEnabled) {
                            MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.85f)
                        } else {
                            MaterialTheme.colorScheme.onSurfaceVariant
                        }
                    )
                }
                Spacer(modifier = Modifier.width(8.dp))
                Switch(
                    checked = state.autoCheckInEnabled,
                    onCheckedChange = { wantOn ->
                        if (wantOn) {
                            requestEnableAutoCheckIn()
                        } else {
                            viewModel.disableAutoCheckIn()
                        }
                    }
                )
            }
        }

        // Theme Mode Switcher
        SettingsCard(title = "显示外观") {
            ThemeSelectorRow(
                selected = state.themeMode,
                onSelect = { viewModel.setThemeMode(it) }
            )
        }

        // Overview stats
        SettingsCard(title = "足迹概览") {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceEvenly
            ) {
                MiniStat("省份", state.statistics[AdminLevel.PROVINCE] ?: 0)
                MiniStat("城市", state.statistics[AdminLevel.CITY] ?: 0)
                MiniStat("区县", state.statistics[AdminLevel.COUNTY] ?: 0)
            }
        }

        // Data Management
        SettingsCard(title = "备份与整理") {
            SettingsActionRow(
                icon = Icons.Rounded.CloudUpload,
                title = "备份足迹",
                subtitle = "保存一份备份文件到手机",
                onClick = {
                    val ts = SimpleDateFormat("yyyyMMdd_HHmmss", Locale.CHINA).format(Date())
                    exportJsonLauncher.launch("足迹备份_$ts.json")
                }
            )
            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
            SettingsActionRow(
                icon = Icons.Rounded.CloudDownload,
                title = "恢复备份",
                subtitle = "从之前的备份文件还原足迹",
                onClick = {
                    val intent = Intent(Intent.ACTION_OPEN_DOCUMENT).apply {
                        addCategory(Intent.CATEGORY_OPENABLE)
                        type = "*/*"
                    }
                    importJsonLauncher.launch(intent)
                }
            )
            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
            SettingsActionRow(
                icon = Icons.Rounded.TableChart,
                title = "导出表格",
                subtitle = "生成可用表格软件打开的清单",
                onClick = {
                    val ts = SimpleDateFormat("yyyyMMdd", Locale.CHINA).format(Date())
                    exportCsvLauncher.launch("我的足迹_$ts.csv")
                }
            )
            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
            SettingsActionRow(
                icon = Icons.Rounded.DeleteForever,
                title = "清空全部足迹",
                subtitle = "删除所有已保存的记录",
                tint = MaterialTheme.colorScheme.error,
                onClick = { viewModel.showClearConfirm() }
            )
        }

        // About & Update
        SettingsCard(title = "关于与更新") {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(vertical = 4.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column {
                    Text(
                        text = "足迹地图",
                        style = MaterialTheme.typography.titleMedium,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    Text(
                        text = "当前版本 v${state.currentVersion}",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                OutlinedButton(
                    onClick = { viewModel.checkForUpdate() },
                    shape = RoundedCornerShape(12.dp)
                ) {
                    Icon(Icons.Rounded.SystemUpdate, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(modifier = Modifier.width(6.dp))
                    Text("检查更新", fontWeight = FontWeight.SemiBold)
                }
            }
        }
    }

    // Conversational pre-permission rationale dialog (shown before EVERY permission request)
    pendingRationale?.let { kind ->
        PermissionRationaleDialog(
            kind = kind,
            onDismiss = {
                pendingRationale = null
                if (kind == PermissionPromptKind.LOCATION_BACKGROUND || kind == PermissionPromptKind.NOTIFICATIONS) {
                    // User already granted coarse location; still allow foreground auto check-in
                    viewModel.enableAutoCheckIn()
                }
            },
            onConfirm = {
                pendingRationale = null
                when (kind) {
                    PermissionPromptKind.ALBUM_MEDIA -> {
                        val perms = buildList {
                            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                                add(Manifest.permission.READ_MEDIA_IMAGES)
                                add(Manifest.permission.READ_MEDIA_VIDEO)
                            } else {
                                add(Manifest.permission.READ_EXTERNAL_STORAGE)
                            }
                            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                                add(Manifest.permission.ACCESS_MEDIA_LOCATION)
                            }
                        }
                        albumPermissionLauncher.launch(perms.toTypedArray())
                    }
                    PermissionPromptKind.SMS -> {
                        smsPermissionLauncher.launch(Manifest.permission.READ_SMS)
                    }
                    PermissionPromptKind.CALENDAR -> {
                        calendarPermissionLauncher.launch(Manifest.permission.READ_CALENDAR)
                    }
                    PermissionPromptKind.LOCATION_COARSE -> {
                        coarseLocationLauncher.launch(Manifest.permission.ACCESS_COARSE_LOCATION)
                    }
                    PermissionPromptKind.LOCATION_BACKGROUND -> {
                        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                            backgroundLocationLauncher.launch(Manifest.permission.ACCESS_BACKGROUND_LOCATION)
                        } else {
                            continueToNotificationOrEnable()
                        }
                    }
                    PermissionPromptKind.NOTIFICATIONS -> {
                        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                            notificationPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                        } else {
                            viewModel.enableAutoCheckIn()
                        }
                    }
                }
            }
        )
    }

    // Clear confirm dialog
    if (state.showClearConfirm) {
        AlertDialog(
            onDismissRequest = { viewModel.dismissClearConfirm() },
            title = { Text("确定清空全部足迹？", style = MaterialTheme.typography.titleLarge) },
            text = { Text("清空后无法恢复，建议先备份一份。", style = MaterialTheme.typography.bodyLarge) },
            confirmButton = {
                Button(
                    onClick = { viewModel.confirmClearAll() },
                    colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.error)
                ) {
                    Text("确定清空", fontSize = 16.sp)
                }
            },
            dismissButton = {
                TextButton(onClick = { viewModel.dismissClearConfirm() }) {
                    Text("取消", fontSize = 16.sp)
                }
            }
        )
    }

    // Update dialogs
    when (val u = state.updateState) {
        is UpdateCheckState.Idle -> Unit
        is UpdateCheckState.Checking -> CheckingUpdateDialog(onDismiss = { viewModel.dismissUpdateDialog() })
        is UpdateCheckState.Available -> UpdateDialog(
            release = u.release,
            currentVersion = state.currentVersion,
            onDismiss = { viewModel.dismissUpdateDialog() },
            onDownload = { viewModel.downloadUpdate(u.release) }
        )
        is UpdateCheckState.UpToDate -> NoUpdateDialog(
            currentVersion = state.currentVersion,
            onDismiss = { viewModel.dismissUpdateDialog() }
        )
        is UpdateCheckState.Error -> UpdateErrorDialog(
            message = u.message,
            onDismiss = { viewModel.dismissUpdateDialog() }
        )
    }

    // Scan progress & preview dialogs (shared across Album, SMS, Calendar)
    when (val ss = state.scanState) {
        is ScanImportState.Idle -> Unit
        is ScanImportState.Scanning -> {
            Dialog(
                onDismissRequest = { viewModel.cancelScan() },
                properties = DialogProperties(dismissOnClickOutside = false)
            ) {
                Surface(
                    shape = MaterialTheme.shapes.large,
                    color = MaterialTheme.colorScheme.surface,
                    tonalElevation = 6.dp
                ) {
                    Column(
                        modifier = Modifier
                            .padding(24.dp)
                            .fillMaxWidth()
                    ) {
                        Text("正在扫描${ss.source.title}…", style = MaterialTheme.typography.headlineSmall)
                        Spacer(modifier = Modifier.height(12.dp))
                        val progress = if (ss.total > 0) ss.scanned.toFloat() / ss.total.toFloat() else 0f
                        LinearProgressIndicator(
                            progress = { progress },
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(8.dp)
                                .clip(RoundedCornerShape(4.dp)),
                            strokeCap = StrokeCap.Round
                        )
                        Spacer(modifier = Modifier.height(10.dp))
                        Text(
                            text = if (ss.total > 0) "${ss.stageLabel}（${ss.scanned} / ${ss.total}）" else ss.stageLabel,
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Text(
                            text = "已找到 ${ss.uniquePlaces} 个足迹地点",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.primary
                        )
                        if (ss.latestPlace.isNotBlank()) {
                            Text(
                                text = "刚刚识别：${ss.latestPlace}",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        Spacer(modifier = Modifier.height(16.dp))
                        OutlinedButton(
                            onClick = { viewModel.cancelScan() },
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Text("取消扫描")
                        }
                    }
                }
            }
        }
        is ScanImportState.Preview -> {
            val selectedNewCount = ss.items.count { !it.alreadyExists && it.uniqueKey in ss.selectedKeys }
            Dialog(onDismissRequest = { viewModel.cancelScan() }) {
                Surface(
                    shape = MaterialTheme.shapes.large,
                    color = MaterialTheme.colorScheme.surface,
                    tonalElevation = 6.dp
                ) {
                    Column(
                        modifier = Modifier
                            .padding(20.dp)
                            .fillMaxWidth()
                    ) {
                        Text(
                            text = "${ss.source.title} · 识别完成",
                            style = MaterialTheme.typography.headlineSmall
                        )
                        Spacer(modifier = Modifier.height(6.dp))
                        if (ss.summaryHint.isNotBlank()) {
                            Text(
                                text = ss.summaryHint,
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        Spacer(modifier = Modifier.height(12.dp))
                        if (ss.items.isEmpty()) {
                            Text(
                                text = "这次没有找到新的国内足迹记录。",
                                style = MaterialTheme.typography.bodyMedium,
                                modifier = Modifier.padding(vertical = 12.dp)
                            )
                        } else {
                            LazyColumn(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .heightIn(max = 300.dp),
                                verticalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                items(ss.items, key = { it.uniqueKey }) { item ->
                                    val checked = !item.alreadyExists && item.uniqueKey in ss.selectedKeys
                                    Surface(
                                        shape = RoundedCornerShape(12.dp),
                                        color = MaterialTheme.colorScheme.surfaceContainerLow,
                                        modifier = Modifier.clickable(enabled = !item.alreadyExists) {
                                            viewModel.togglePreviewSelection(item.uniqueKey)
                                        }
                                    ) {
                                        Row(
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .padding(horizontal = 8.dp, vertical = 8.dp),
                                            verticalAlignment = Alignment.CenterVertically
                                        ) {
                                            if (!item.alreadyExists) {
                                                Checkbox(
                                                    checked = checked,
                                                    onCheckedChange = {
                                                        viewModel.togglePreviewSelection(item.uniqueKey)
                                                    }
                                                )
                                            } else {
                                                Spacer(modifier = Modifier.width(12.dp))
                                            }
                                            Column(modifier = Modifier.weight(1f)) {
                                                Text(
                                                    text = item.displayName,
                                                    style = MaterialTheme.typography.bodyMedium,
                                                    fontWeight = FontWeight.SemiBold,
                                                    maxLines = 1,
                                                    overflow = TextOverflow.Ellipsis
                                                )
                                                Text(
                                                    text = buildString {
                                                        append(item.dayKey)
                                                        append(" · ")
                                                        append(item.sourceTag)
                                                        if (item.photoCount > 0) append(" · ${item.photoCount}张图")
                                                        if (item.videoCount > 0) append(" · ${item.videoCount}段视频")
                                                    },
                                                    style = MaterialTheme.typography.bodySmall,
                                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                                    maxLines = 1,
                                                    overflow = TextOverflow.Ellipsis
                                                )
                                            }
                                            if (item.alreadyExists) {
                                                Text(
                                                    text = "已记录",
                                                    style = MaterialTheme.typography.labelSmall,
                                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                                    modifier = Modifier.padding(end = 8.dp)
                                                )
                                            }
                                        }
                                    }
                                }
                            }
                        }
                        Spacer(modifier = Modifier.height(16.dp))
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            OutlinedButton(
                                onClick = { viewModel.cancelScan() },
                                modifier = Modifier.weight(1f)
                            ) {
                                Text("关闭")
                            }
                            if (selectedNewCount > 0) {
                                Button(
                                    onClick = { viewModel.confirmSelectedImport() },
                                    modifier = Modifier.weight(1f)
                                ) {
                                    Text("导入 $selectedNewCount 条")
                                }
                            }
                        }
                    }
                }
            }
        }
        is ScanImportState.Importing -> {
            Dialog(
                onDismissRequest = {},
                properties = DialogProperties(dismissOnBackPress = false, dismissOnClickOutside = false)
            ) {
                Surface(shape = MaterialTheme.shapes.large, color = MaterialTheme.colorScheme.surface) {
                    Row(
                        modifier = Modifier.padding(24.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        CircularProgressIndicator(modifier = Modifier.size(26.dp))
                        Spacer(modifier = Modifier.width(16.dp))
                        Text("正在写入足迹…", style = MaterialTheme.typography.bodyLarge)
                    }
                }
            }
        }
        is ScanImportState.Error -> {
            AlertDialog(
                onDismissRequest = { viewModel.cancelScan() },
                title = { Text("扫描遇到问题") },
                text = { Text(ss.message) },
                confirmButton = {
                    Button(onClick = { viewModel.cancelScan() }) {
                        Text("知道了")
                    }
                }
            )
        }
    }
}

@Composable
private fun SettingsCard(
    title: String,
    content: @Composable () -> Unit
) {
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(22.dp),
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
    ) {
        Column(modifier = Modifier.padding(16.dp)) {
            Text(
                text = title,
                style = MaterialTheme.typography.titleMedium,
                color = MaterialTheme.colorScheme.onSurface,
                modifier = Modifier.padding(bottom = 12.dp)
            )
            content()
        }
    }
}

@Composable
private fun ThemeSelectorRow(
    selected: ThemeMode,
    onSelect: (ThemeMode) -> Unit
) {
    val options = listOf(
        Triple(ThemeMode.SYSTEM, "跟随系统", Icons.Rounded.BrightnessAuto),
        Triple(ThemeMode.LIGHT, "白昼", Icons.Rounded.LightMode),
        Triple(ThemeMode.DARK, "暗黑", Icons.Rounded.DarkMode)
    )
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        options.forEach { (mode, label, icon) ->
            val isActive = mode == selected
            Surface(
                onClick = { onSelect(mode) },
                modifier = Modifier.weight(1f),
                shape = RoundedCornerShape(14.dp),
                color = if (isActive) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surfaceContainerLow,
                border = BorderStroke(
                    width = if (isActive) 1.5.dp else 1.dp,
                    color = if (isActive) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outlineVariant
                )
            ) {
                Column(
                    modifier = Modifier.padding(vertical = 12.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    Icon(
                        imageVector = icon,
                        contentDescription = label,
                        tint = if (isActive) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(22.dp)
                    )
                    Text(
                        text = label,
                        style = MaterialTheme.typography.labelMedium,
                        fontWeight = if (isActive) FontWeight.Bold else FontWeight.Medium,
                        color = if (isActive) MaterialTheme.colorScheme.onPrimaryContainer else MaterialTheme.colorScheme.onSurface
                    )
                }
            }
        }
    }
}

@Composable
private fun MiniStat(label: String, value: Int) {
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        Text(
            text = value.toString(),
            fontSize = 26.sp,
            fontWeight = FontWeight.Bold,
            color = MaterialTheme.colorScheme.primary
        )
        Text(
            text = label,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
    }
}

@Composable
private fun SettingsActionRow(
    icon: ImageVector,
    title: String,
    subtitle: String,
    tint: androidx.compose.ui.graphics.Color = MaterialTheme.colorScheme.primary,
    onClick: () -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .clickable(onClick = onClick)
            .padding(vertical = 12.dp, horizontal = 4.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(
            modifier = Modifier
                .size(40.dp)
                .clip(RoundedCornerShape(12.dp))
                .background(tint.copy(alpha = 0.12f)),
            contentAlignment = Alignment.Center
        ) {
            Icon(icon, contentDescription = null, tint = tint, modifier = Modifier.size(22.dp))
        }
        Spacer(modifier = Modifier.width(12.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = title,
                style = MaterialTheme.typography.titleSmall.copy(fontSize = 16.sp, fontWeight = FontWeight.SemiBold),
                color = if (tint == MaterialTheme.colorScheme.error) tint else MaterialTheme.colorScheme.onSurface
            )
            Text(
                text = subtitle,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
        Icon(
            Icons.Rounded.ChevronRight,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.6f)
        )
    }
}
