package com.example.tracemap.presentation.settings

import android.app.Activity
import android.content.Context
import android.content.Intent
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CloudDownload
import androidx.compose.material.icons.filled.CloudUpload
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.SystemUpdate
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.hilt.navigation.compose.hiltViewModel
import com.example.tracemap.domain.model.Footprint
import com.example.tracemap.presentation.components.CheckingUpdateDialog
import com.example.tracemap.presentation.components.NoUpdateDialog
import com.example.tracemap.presentation.components.UpdateDialog
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.BufferedReader
import java.io.InputStreamReader
import java.text.SimpleDateFormat
import java.util.*

/**
 * 设置屏幕
 */
@Composable
fun SettingsScreen(
    viewModel: SettingsViewModel = hiltViewModel()
) {
    val state by viewModel.state.collectAsState()
    val context = LocalContext.current

    // 文件选择器用于导入
    val importLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.StartActivityForResult()
    ) { result ->
        if (result.resultCode == Activity.RESULT_OK) {
            result.data?.data?.let { uri ->
                viewModel.handleIntent(SettingsIntent.ImportData(uri, context.contentResolver))
            }
        }
    }

    // 文件创建器用于导出
    val exportLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument("application/json")
    ) { uri ->
        uri?.let {
            viewModel.handleIntent(SettingsIntent.ExportData(it, context.contentResolver))
        }
    }

    // 处理下载更新 Intent
    LaunchedEffect(state.downloadIntent) {
        state.downloadIntent?.let { intent ->
            context.startActivity(intent)
            // 清除 intent 避免重复启动
            viewModel.handleIntent(SettingsIntent.DismissUpdateDialog)
        }
    }

    LaunchedEffect(Unit) {
        viewModel.handleIntent(SettingsIntent.LoadStatistics)
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(16.dp)
            .verticalScroll(rememberScrollState())
    ) {
        Text(
            text = "设置",
            fontSize = 28.sp,
            fontWeight = FontWeight.Bold,
            modifier = Modifier.padding(bottom = 24.dp)
        )

        // 统计信息
        StatisticsSection(
            statistics = state.statistics,
            modifier = Modifier.fillMaxWidth()
        )

        Spacer(modifier = Modifier.height(24.dp))

        // 数据管理
        DataManagementSection(
            onExportJson = {
                val timestamp = SimpleDateFormat("yyyyMMdd_HHmmss", Locale.getDefault()).format(Date())
                exportLauncher.launch("trace_map_backup_$timestamp.json")
            },
            onImportJson = {
                val intent = Intent(Intent.ACTION_OPEN_DOCUMENT).apply {
                    addCategory(Intent.CATEGORY_OPENABLE)
                    type = "application/json"
                }
                importLauncher.launch(intent)
            },
            onExportCsv = {
                viewModel.handleIntent(SettingsIntent.ExportCsv(context))
            },
            onDeleteAll = { viewModel.handleIntent(SettingsIntent.ClearAllData) },
            modifier = Modifier.fillMaxWidth()
        )

        Spacer(modifier = Modifier.height(24.dp))

        // 关于
        AboutSection(
            currentVersion = state.currentVersion,
            onCheckUpdate = { viewModel.handleIntent(SettingsIntent.CheckUpdate) },
            modifier = Modifier.fillMaxWidth()
        )
    }

    // 显示消息
    state.message?.let { message ->
        LaunchedEffect(message) {
            // 显示 Toast 或 Snackbar
            viewModel.handleIntent(SettingsIntent.ClearMessage)
        }
    }

    // 确认对话框
    if (state.showClearConfirm) {
        AlertDialog(
            onDismissRequest = { viewModel.handleIntent(SettingsIntent.DismissClearConfirm) },
            title = { Text("确认删除") },
            text = { Text("确定要删除所有足迹数据吗？此操作不可恢复。") },
            confirmButton = {
                TextButton(
                    onClick = { viewModel.handleIntent(SettingsIntent.ConfirmClearAll) },
                    colors = ButtonDefaults.textButtonColors(
                        contentColor = MaterialTheme.colorScheme.error
                    )
                ) {
                    Text("删除", fontSize = 18.sp)
                }
            },
            dismissButton = {
                TextButton(onClick = { viewModel.handleIntent(SettingsIntent.DismissClearConfirm) }) {
                    Text("取消", fontSize = 18.sp)
                }
            }
        )
    }

    // 检查更新中对话框
    if (state.isCheckingUpdate) {
        CheckingUpdateDialog(
            onDismiss = { viewModel.handleIntent(SettingsIntent.DismissUpdateDialog) }
        )
    }

    // 有新版本对话框
    state.latestRelease?.let { release ->
        UpdateDialog(
            release = release,
            currentVersion = state.currentVersion,
            onDismiss = { viewModel.handleIntent(SettingsIntent.DismissUpdateDialog) },
            onDownload = { viewModel.handleIntent(SettingsIntent.DownloadUpdate(release)) }
        )
    }

    // 无更新对话框（仅在检查完成后显示）
    state.updateError?.let { error ->
        NoUpdateDialog(
            currentVersion = state.currentVersion,
            onDismiss = { viewModel.handleIntent(SettingsIntent.DismissUpdateDialog) }
        )
    }
}

/**
 * 统计信息区域
 */
@Composable
fun StatisticsSection(
    statistics: Map<com.example.tracemap.domain.model.AdminLevel, Int>,
    modifier: Modifier = Modifier
) {
    Card(modifier = modifier) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp)
        ) {
            Text(
                text = "统计信息",
                fontSize = 20.sp,
                fontWeight = FontWeight.Bold
            )

            Spacer(modifier = Modifier.height(16.dp))

            StatisticRow(
                label = "已访问省份",
                count = statistics[com.example.tracemap.domain.model.AdminLevel.PROVINCE] ?: 0
            )
            StatisticRow(
                label = "已访问城市",
                count = statistics[com.example.tracemap.domain.model.AdminLevel.CITY] ?: 0
            )
            StatisticRow(
                label = "已访问区县",
                count = statistics[com.example.tracemap.domain.model.AdminLevel.COUNTY] ?: 0
            )
        }
    }
}

@Composable
fun StatisticRow(label: String, count: Int) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 8.dp),
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Text(text = label, fontSize = 18.sp)
        Text(
            text = count.toString(),
            fontSize = 18.sp,
            fontWeight = FontWeight.Bold,
            color = MaterialTheme.colorScheme.primary
        )
    }
}

/**
 * 数据管理区域
 */
@Composable
fun DataManagementSection(
    onExportJson: () -> Unit,
    onImportJson: () -> Unit,
    onExportCsv: () -> Unit,
    onDeleteAll: () -> Unit,
    modifier: Modifier = Modifier
) {
    Card(modifier = modifier) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp)
        ) {
            Text(
                text = "数据管理",
                fontSize = 20.sp,
                fontWeight = FontWeight.Bold,
                modifier = Modifier.padding(bottom = 16.dp)
            )

            SettingsButton(
                icon = Icons.Default.CloudUpload,
                text = "导出数据 (JSON)",
                onClick = onExportJson
            )

            SettingsButton(
                icon = Icons.Default.CloudDownload,
                text = "导入数据 (JSON)",
                onClick = onImportJson
            )

            SettingsButton(
                icon = Icons.Default.CloudUpload,
                text = "导出数据 (CSV)",
                onClick = onExportCsv
            )

            Spacer(modifier = Modifier.height(8.dp))

            Divider()

            Spacer(modifier = Modifier.height(8.dp))

            Button(
                onClick = onDeleteAll,
                colors = ButtonDefaults.buttonColors(
                    containerColor = MaterialTheme.colorScheme.error
                ),
                modifier = Modifier.fillMaxWidth()
            ) {
                Text("清空所有数据", fontSize = 18.sp)
            }
        }
    }
}

@Composable
fun SettingsButton(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    text: String,
    onClick: () -> Unit
) {
    OutlinedButton(
        onClick = onClick,
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 4.dp)
    ) {
        Icon(imageVector = icon, contentDescription = null)
        Spacer(modifier = Modifier.width(8.dp))
        Text(text, fontSize = 18.sp)
    }
}

/**
 * 关于区域
 */
@Composable
fun AboutSection(
    currentVersion: String,
    onCheckUpdate: () -> Unit,
    modifier: Modifier = Modifier
) {
    Card(modifier = modifier) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp)
        ) {
            Text(
                text = "关于",
                fontSize = 20.sp,
                fontWeight = FontWeight.Bold
            )

            Spacer(modifier = Modifier.height(16.dp))

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column {
                    Text(
                        text = "足迹地图",
                        fontSize = 18.sp,
                        fontWeight = FontWeight.Medium
                    )
                    Spacer(modifier = Modifier.height(4.dp))
                    Text(
                        text = "当前版本: $currentVersion",
                        fontSize = 14.sp,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }

            Spacer(modifier = Modifier.height(16.dp))

            Text(
                text = "记录和展示您到访过的中国城市",
                fontSize = 16.sp,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )

            Spacer(modifier = Modifier.height(16.dp))

            // 检查更新按钮
            FilledTonalButton(
                onClick = onCheckUpdate,
                modifier = Modifier.fillMaxWidth()
            ) {
                Icon(
                    imageVector = Icons.Default.SystemUpdate,
                    contentDescription = null,
                    modifier = Modifier.size(20.dp)
                )
                Spacer(modifier = Modifier.width(8.dp))
                Text("检查更新", fontSize = 16.sp)
            }
        }
    }
}
