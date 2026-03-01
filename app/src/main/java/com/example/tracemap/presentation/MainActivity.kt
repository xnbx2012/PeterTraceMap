package com.example.tracemap.presentation

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.List
import androidx.compose.material.icons.filled.Map
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.Icon
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import com.example.tracemap.presentation.components.ErrorDialog
import com.example.tracemap.presentation.components.ErrorDialogState
import com.example.tracemap.presentation.map.MapViewModel
import com.example.tracemap.presentation.navigation.AppNavHost
import com.example.tracemap.presentation.navigation.Route
import com.example.tracemap.presentation.theme.TraceMapTheme
import com.example.tracemap.util.ErrorLogger
import dagger.hilt.android.AndroidEntryPoint
import androidx.hilt.navigation.compose.hiltViewModel
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch

/**
 * 主 Activity
 * 添加全局错误处理
 */
@AndroidEntryPoint
class MainActivity : ComponentActivity() {

    private val errorDialogState = ErrorDialogState()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        setContent {
            TraceMapTheme {
                AppContent(
                    errorDialogState = errorDialogState,
                    onError = { message, details ->
                        errorDialogState.showError(
                            message = message,
                            title = "发生错误",
                            details = details
                        )
                    }
                )
            }
        }
    }
}

/**
 * 应用内容
 */
@Composable
fun AppContent(
    errorDialogState: ErrorDialogState,
    onError: (String, String?) -> Unit
) {
    val context = LocalContext.current
    val navController = rememberNavController()
    val mapViewModel: MapViewModel = hiltViewModel()

    // 监听 ViewModel 错误
    val mapState by mapViewModel.state.collectAsStateWithLifecycle()

    // 显示地图状态的错误
    LaunchedEffect(mapState.error) {
        mapState.error?.let { error ->
            onError(error, "地图数据加载失败")
            // 记录到日志文件
            CoroutineScope(Dispatchers.IO).launch {
                ErrorLogger.logInfo(context, "Map Error: $error")
            }
        }
    }

    // 显示错误对话框
    ErrorDialog(errorDialogState)

    Scaffold(
        bottomBar = {
            BottomNavBar(
                navController = navController,
                onError = onError
            )
        }
    ) { paddingValues ->
        Box(modifier = Modifier.padding(paddingValues)) {
            AppNavHost(
                navController = navController,
                mapViewModel = mapViewModel,
                onError = onError
            )
        }
    }
}

/**
 * 底部导航栏
 */
@Composable
fun BottomNavBar(
    navController: androidx.navigation.NavController,
    onError: (String, String?) -> Unit
) {
    val navBackStackEntry by navController.currentBackStackEntryAsState()
    val currentRoute = navBackStackEntry?.destination?.route

    NavigationBar {
        NavigationBarItem(
            selected = currentRoute == Route.MAP,
            onClick = {
                navController.navigate(Route.MAP) {
                    popUpTo(Route.MAP) { saveState = true }
                    launchSingleTop = true
                    restoreState = true
                }
            },
            icon = { Icon(Icons.Default.Map, contentDescription = null) },
            label = { Text("地图", fontSize = 16.sp) }
        )
        NavigationBarItem(
            selected = currentRoute == Route.LIST,
            onClick = {
                navController.navigate(Route.LIST) {
                    popUpTo(Route.MAP) { saveState = true }
                    launchSingleTop = true
                    restoreState = true
                }
            },
            icon = { Icon(Icons.AutoMirrored.Filled.List, contentDescription = null) },
            label = { Text("列表", fontSize = 16.sp) }
        )
        NavigationBarItem(
            selected = currentRoute == Route.SETTINGS,
            onClick = {
                navController.navigate(Route.SETTINGS) {
                    popUpTo(Route.MAP) { saveState = true }
                    launchSingleTop = true
                    restoreState = true
                }
            },
            icon = { Icon(Icons.Default.Settings, contentDescription = null) },
            label = { Text("设置", fontSize = 16.sp) }
        )
    }
}
