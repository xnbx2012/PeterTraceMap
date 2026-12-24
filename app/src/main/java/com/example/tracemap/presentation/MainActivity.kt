package com.example.tracemap.presentation

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.FormatListBulleted
import androidx.compose.material.icons.rounded.Map
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.lifecycleScope
import com.example.tracemap.data.preferences.UserPreferencesRepository
import com.example.tracemap.data.service.AutoCheckInManager
import com.example.tracemap.data.service.StartupIncrementalSyncManager
import com.example.tracemap.domain.model.Footprint
import com.example.tracemap.domain.model.PlaceSearchItem
import com.example.tracemap.presentation.edit.AddFootprintSheet
import com.example.tracemap.presentation.edit.EditFootprintSheet
import com.example.tracemap.presentation.list.FootprintListScreen
import com.example.tracemap.presentation.map.MapViewModel
import com.example.tracemap.presentation.map.components.ChinaMap
import com.example.tracemap.presentation.settings.SettingsScreen
import com.example.tracemap.presentation.theme.TraceMapTheme
import com.example.tracemap.presentation.theme.resolveIsDarkTheme
import dagger.hilt.android.AndroidEntryPoint
import kotlinx.coroutines.launch
import javax.inject.Inject

@AndroidEntryPoint
class MainActivity : ComponentActivity() {

    @Inject
    lateinit var prefs: UserPreferencesRepository

    @Inject
    lateinit var autoCheckInManager: AutoCheckInManager

    @Inject
    lateinit var startupSyncManager: StartupIncrementalSyncManager

    override fun onStart() {
        super.onStart()
        autoCheckInManager.triggerOpportunisticCheckIfNeeded()
        lifecycleScope.launch {
            startupSyncManager.runIncrementalSyncIfAllowed()
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()

        setContent {
            val themeMode by prefs.themeMode.collectAsState()
            val isDark = resolveIsDarkTheme(themeMode)

            TraceMapTheme(darkTheme = isDark) {
                AppShell(
                    isDark = isDark,
                    startupSyncManager = startupSyncManager
                )
            }
        }
    }
}

private data class TabDestination(
    val label: String,
    val icon: ImageVector
)

private val TAB_DESTINATIONS = listOf(
    TabDestination("地图", Icons.Rounded.Map),
    TabDestination("足迹", Icons.AutoMirrored.Rounded.FormatListBulleted),
    TabDestination("设置", Icons.Rounded.Settings)
)

/**
 * 主框架：
 * - 使用 HorizontalPager(beyondViewportPageCount = 2) 保持三个页面常驻内存，切换 0 延迟！
 * - 物理弹簧滑动过渡动画，彻底告别廉价淡入淡出！
 */
@Composable
private fun AppShell(
    isDark: Boolean,
    startupSyncManager: StartupIncrementalSyncManager
) {
    val pagerState = rememberPagerState(initialPage = 0, pageCount = { TAB_DESTINATIONS.size })
    val scope = rememberCoroutineScope()
    val snackbarHostState = remember { SnackbarHostState() }
    val mapViewModel: MapViewModel = hiltViewModel()

    var showAddSheet by remember { mutableStateOf(false) }
    var addInitialPlace by remember { mutableStateOf<PlaceSearchItem?>(null) }
    var editingFootprint by remember { mutableStateOf<Footprint?>(null) }

    fun showToast(msg: String) {
        scope.launch {
            snackbarHostState.currentSnackbarData?.dismiss()
            snackbarHostState.showSnackbar(msg)
        }
    }

    LaunchedEffect(Unit) {
        startupSyncManager.syncEvents.collect { msg ->
            showToast(msg)
        }
    }

    Scaffold(
        contentWindowInsets = WindowInsets(0, 0, 0, 0),
        snackbarHost = {
            SnackbarHost(hostState = snackbarHostState)
        },
        bottomBar = {
            ModernBottomBar(
                selectedIndex = pagerState.currentPage,
                onSelect = { index ->
                    if (index != pagerState.currentPage) {
                        scope.launch {
                            pagerState.animateScrollToPage(
                                page = index,
                                animationSpec = spring(
                                    dampingRatio = 0.88f,
                                    stiffness = 420f
                                )
                            )
                        }
                    }
                }
            )
        }
    ) { paddingValues ->
        HorizontalPager(
            state = pagerState,
            userScrollEnabled = false, // Avoid conflicting with map panning gestures
            beyondViewportPageCount = 2,
            modifier = Modifier
                .fillMaxSize()
                .padding(bottom = paddingValues.calculateBottomPadding())
        ) { page ->
            when (page) {
                0 -> ChinaMap(
                    isDark = isDark,
                    viewModel = mapViewModel,
                    onAddFootprintClick = { initial ->
                        addInitialPlace = initial
                        showAddSheet = true
                    }
                )
                1 -> FootprintListScreen(
                    onAddFootprint = {
                        addInitialPlace = null
                        showAddSheet = true
                    },
                    onEditFootprint = { fp ->
                        editingFootprint = fp
                    }
                )
                2 -> SettingsScreen(
                    onShowMessage = { showToast(it) }
                )
            }
        }
    }

    if (showAddSheet) {
        AddFootprintSheet(
            initialPlace = addInitialPlace,
            onDismiss = {
                showAddSheet = false
                addInitialPlace = null
            },
            onSaved = { msg ->
                showAddSheet = false
                addInitialPlace = null
                showToast(msg)
            }
        )
    }

    editingFootprint?.let { fp ->
        EditFootprintSheet(
            footprint = fp,
            onDismiss = { editingFootprint = null },
            onUpdated = { msg ->
                editingFootprint = null
                showToast(msg)
            },
            onDeleted = { msg ->
                editingFootprint = null
                showToast(msg)
            }
        )
    }
}

@Composable
private fun ModernBottomBar(
    selectedIndex: Int,
    onSelect: (Int) -> Unit
) {
    Surface(
        color = MaterialTheme.colorScheme.surface,
        tonalElevation = 2.dp
    ) {
        Column(modifier = Modifier.navigationBarsPadding()) {
            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(68.dp)
                    .padding(horizontal = 12.dp),
                horizontalArrangement = Arrangement.SpaceEvenly,
                verticalAlignment = Alignment.CenterVertically
            ) {
                TAB_DESTINATIONS.forEachIndexed { index, dest ->
                    val selected = index == selectedIndex
                    val pillWidth by animateDpAsState(
                        targetValue = if (selected) 64.dp else 0.dp,
                        animationSpec = spring(dampingRatio = 0.78f, stiffness = Spring.StiffnessMedium),
                        label = "navPillWidth"
                    )
                    val contentColor by animateColorAsState(
                        targetValue = if (selected) {
                            MaterialTheme.colorScheme.primary
                        } else {
                            MaterialTheme.colorScheme.onSurfaceVariant
                        },
                        label = "navContentColor"
                    )

                    Column(
                        modifier = Modifier
                            .weight(1f)
                            .clip(RoundedCornerShape(14.dp))
                            .clickable(
                                interactionSource = remember { MutableInteractionSource() },
                                indication = null
                            ) { onSelect(index) }
                            .padding(vertical = 6.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.Center
                    ) {
                        Box(
                            modifier = Modifier
                                .height(32.dp)
                                .width(64.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            if (pillWidth > 2.dp) {
                                Box(
                                    modifier = Modifier
                                        .width(pillWidth)
                                        .height(32.dp)
                                        .clip(RoundedCornerShape(16.dp))
                                        .background(MaterialTheme.colorScheme.primaryContainer)
                                )
                            }
                            Icon(
                                imageVector = dest.icon,
                                contentDescription = dest.label,
                                tint = contentColor,
                                modifier = Modifier.size(25.dp)
                            )
                        }
                        Text(
                            text = dest.label,
                            fontSize = 13.sp,
                            fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                            color = contentColor
                        )
                    }
                }
            }
        }
    }
}
