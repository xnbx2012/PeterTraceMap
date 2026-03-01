package com.example.tracemap.presentation.navigation

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.navigation.NavHostController
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import com.example.tracemap.domain.model.AdminLevel
import com.example.tracemap.domain.model.AdminCode
import com.example.tracemap.domain.model.Footprint
import com.example.tracemap.presentation.edit.AddFootprintDialog
import com.example.tracemap.presentation.edit.AddFootprintDialogNew
import com.example.tracemap.presentation.edit.EditFootprintDialog
import com.example.tracemap.presentation.edit.EditViewModel
import com.example.tracemap.presentation.list.FootprintListScreen
import com.example.tracemap.presentation.map.MapViewModel
import com.example.tracemap.presentation.map.components.ChinaMap
import com.example.tracemap.presentation.settings.SettingsScreen
import androidx.hilt.navigation.compose.hiltViewModel
import com.example.tracemap.util.ErrorLogger
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch

/**
 * 导航路由
 */
object Route {
    const val MAP = "map"
    const val LIST = "list"
    const val SETTINGS = "settings"
}

/**
 * 安全执行带错误处理的函数
 */
inline fun <T> safeExecute(
    onError: (String, String?) -> Unit,
    context: android.content.Context,
    actionName: String,
    crossinline block: () -> T
): T? {
    return try {
        block()
    } catch (e: Exception) {
        CoroutineScope(Dispatchers.IO).launch {
            ErrorLogger.logError(context, e, actionName)
        }
        onError("$actionName 失败", e.message)
        null
    }
}

/**
 * 导航图
 */
@Composable
fun AppNavHost(
    navController: NavHostController,
    mapViewModel: MapViewModel,
    onError: (String, String?) -> Unit = { _, _ -> }
) {
    val context = androidx.compose.ui.platform.LocalContext.current
    var showDialog by remember { mutableStateOf(false) }
    var showEditDialog by remember { mutableStateOf<Footprint?>(null) }
    val editViewModel: EditViewModel = hiltViewModel()

    NavHost(
        navController = navController,
        startDestination = Route.MAP
    ) {
        // 地图页面
        composable(Route.MAP) {
            ChinaMap(
                viewModel = mapViewModel,
                onAddFootprint = { adminCode, name ->
                    // 使用新的添加足迹对话框
                    showDialog = true
                }
            )
        }

        // 列表页面
        composable(Route.LIST) {
            FootprintListScreen(
                onEditFootprint = { footprint ->
                    showEditDialog = footprint
                }
            )
        }

        // 设置页面
        composable(Route.SETTINGS) {
            SettingsScreen()
        }
    }

    // 添加足迹对话框（新的多级选择版本）
    if (showDialog) {
        AddFootprintDialogNew(
            onDismiss = {
                showDialog = false
                // 刷新地图数据
                mapViewModel.handleIntent(
                    com.example.tracemap.presentation.map.MapIntent.RefreshVisitedCodes
                )
            }
        )
    }

    // 编辑足迹对话框
    showEditDialog?.let { footprint ->
        EditFootprintDialog(
            footprint = footprint,
            onDismiss = { showEditDialog = null },
            onSave = { updated ->
                CoroutineScope(Dispatchers.IO).launch {
                    safeExecute(
                        onError = { msg, details ->
                            CoroutineScope(Dispatchers.Main).launch {
                                onError(msg, details)
                            }
                        },
                        context = context,
                        actionName = "更新足迹"
                    ) {
                        editViewModel.updateFootprint(updated)
                        CoroutineScope(Dispatchers.Main).launch {
                            showEditDialog = null
                        }
                    }
                }
            }
        )
    }
}
