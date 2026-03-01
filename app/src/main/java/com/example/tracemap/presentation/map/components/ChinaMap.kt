package com.example.tracemap.presentation.map.components

import android.widget.Toast
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.hilt.navigation.compose.hiltViewModel
import com.example.tracemap.domain.model.AdminLevel
import com.example.tracemap.presentation.map.MapIntent
import com.example.tracemap.presentation.map.MapViewModel
import com.example.tracemap.presentation.map.renderer.MapRenderer
import kotlinx.coroutines.flow.collectLatest

/**
 * 中国地图组件
 */
@Composable
fun ChinaMap(
    viewModel: MapViewModel = hiltViewModel(),
    onAddFootprint: (adminCode: String, name: String) -> Unit = { _, _ -> }
) {
    val state by viewModel.state.collectAsState()
    val context = LocalContext.current

    var renderer by remember { mutableStateOf<MapRenderer?>(null) }

    // 缩放手势状态
    var scale by remember { mutableFloatStateOf(1f) }
    var offset by remember { mutableStateOf(Offset.Zero) }

    // 处理效果
    LaunchedEffect(Unit) {
        viewModel.effect.collectLatest { effect ->
            when (effect) {
                is com.example.tracemap.presentation.map.MapEffect.ShowAddFootprintDialog -> {
                    onAddFootprint(effect.adminCode, effect.name)
                }
                is com.example.tracemap.presentation.map.MapEffect.ShowError -> {
                    Toast.makeText(context, effect.message, Toast.LENGTH_LONG).show()
                }
            }
        }
    }

    // 同步 ViewModel 状态到手势状态
    LaunchedEffect(state.transform) {
        scale = state.transform.scale
        offset = Offset(state.transform.offsetX, state.transform.offsetY)
    }

    Box(
        modifier = Modifier.fillMaxSize()
    ) {
        when {
            state.isLoading -> {
                CircularProgressIndicator(
                    modifier = Modifier.align(Alignment.Center)
                )
            }
            state.error != null -> {
                Text(
                    text = "加载失败: ${state.error}",
                    color = MaterialTheme.colorScheme.error,
                    modifier = Modifier.align(Alignment.Center)
                )
            }
            else -> {
                Canvas(
                    modifier = Modifier
                        .fillMaxSize()
                        .pointerInput(state.features) {
                            // 单击手势 - 使用state.features作为key确保features变化时重新创建手势检测器
                            detectTapGestures { tapOffset ->
                                renderer?.let { r ->
                                    // 查找点击位置的特性
                                    for (feature in state.features) {
                                        if (r.isPointInFeature(
                                                tapOffset.x,
                                                tapOffset.y,
                                                feature,
                                                state.transform.scale,
                                                state.transform.offsetX,
                                                state.transform.offsetY
                                            )
                                        ) {
                                            viewModel.handleIntent(
                                                com.example.tracemap.presentation.map.MapIntent.SelectFeature(feature.adminCode)
                                            )
                                            return@detectTapGestures
                                        }
                                    }
                                    // 点击空白区域，取消选择
                                    viewModel.handleIntent(
                                        com.example.tracemap.presentation.map.MapIntent.SelectFeature("")
                                    )
                                }
                            }
                        }
                        .pointerInput(Unit) {
                            // 缩放和平移手势（双指捏合缩放和拖动）
                            detectTransformGestures { _, pan, zoom, _ ->
                                // 应用缩放
                                scale = (scale * zoom).coerceIn(0.5f, 20f)
                                // 应用平移
                                offset = Offset(
                                    x = offset.x + pan.x,
                                    y = offset.y + pan.y
                                )
                                viewModel.handleIntent(
                                    com.example.tracemap.presentation.map.MapIntent.Transform(
                                        com.example.tracemap.domain.model.MapTransform(
                                            scale = scale,
                                            offsetX = offset.x,
                                            offsetY = offset.y
                                        )
                                    )
                                )
                            }
                        }
                ) {
                    val canvasWidth = size.width
                    val canvasHeight = size.height

                    // 初始化渲染器
                    if (renderer == null) {
                        renderer = MapRenderer(canvasWidth, canvasHeight)
                    }

                    // 渲染地图
                    renderer?.let { r ->
                        r.render(
                            drawContext.canvas.nativeCanvas ?: return@Canvas,
                            state.features,
                            state.transform,
                            state.selectedFeature
                        )
                    }
                }
            }
        }

        // 添加足迹 FAB - 右上角
        FloatingActionButton(
            onClick = {
                // 默认打开省级选择
                onAddFootprint("000000", "中国")
            },
            modifier = Modifier
                .align(Alignment.TopEnd)
                .padding(16.dp)
                .size(56.dp)
        ) {
            Icon(
                imageVector = Icons.Default.Add,
                contentDescription = "添加足迹",
                tint = Color.White
            )
        }

        // 显示当前级别
        LevelIndicator(
            level = state.level,
            onLevelChange = { newLevel ->
                viewModel.handleIntent(
                    com.example.tracemap.presentation.map.MapIntent.LoadData(
                        newLevel
                    )
                )
            },
            modifier = Modifier.align(Alignment.TopStart)
        )

        // 缩放控制
        ZoomControls(
            onZoomIn = { viewModel.handleIntent(com.example.tracemap.presentation.map.MapIntent.ZoomIn) },
            onZoomOut = { viewModel.handleIntent(com.example.tracemap.presentation.map.MapIntent.ZoomOut) },
            onReset = { viewModel.handleIntent(com.example.tracemap.presentation.map.MapIntent.ResetView) },
            modifier = Modifier.align(Alignment.BottomEnd)
        )

        // 返回按钮
        if (state.level != AdminLevel.PROVINCE) {
            FloatingActionButton(
                onClick = { viewModel.handleIntent(com.example.tracemap.presentation.map.MapIntent.NavigateUp) },
                modifier = Modifier
                    .align(Alignment.BottomStart)
                    .padding(16.dp)
                    .size(48.dp)
            ) {
                Text("◀", fontSize = 20.sp)
            }
        }

        // Tooltip - 显示在选中区域的上方
        state.selectedFeature?.let { feature ->
            renderer?.let { r ->
                val bounds = r.getFeatureScreenBounds(
                    feature,
                    state.transform.scale,
                    state.transform.offsetX,
                    state.transform.offsetY
                )
                // 计算tooltip位置：在选中区域上方居中
                val density = LocalDensity.current
                androidx.compose.foundation.layout.Box(
                    modifier = Modifier
                        .offset(
                            x = with(density) {
                                val centerX = bounds.centerX()
                                val offsetX = 80.dp.toPx()
                                (centerX - offsetX).toDp()
                            },
                            y = with(density) {
                                val topY = bounds.top
                                val offsetY = 80.dp.toPx()
                                (topY - offsetY).toDp()
                            }
                        )
                ) {
                    MapTooltip(
                        feature = feature,
                        footprintCount = state.selectedFootprintCount
                    )
                }
            }
        }
    }
}

/**
 * 级别指示器
 */
@Composable
fun LevelIndicator(
    level: AdminLevel,
    onLevelChange: (AdminLevel) -> Unit,
    modifier: Modifier = Modifier
) {
    androidx.compose.material3.Card(
        modifier = modifier.padding(16.dp)
    ) {
        Surface(
            color = MaterialTheme.colorScheme.surface
        ) {
            Row(
                modifier = Modifier.padding(8.dp),
                horizontalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                AdminLevel.entries.forEach { lvl ->
                    androidx.compose.material3.FilterChip(
                        selected = level == lvl,
                        onClick = { onLevelChange(lvl) },
                        label = {
                            Text(
                                text = lvl.displayName,
                                fontSize = 14.sp
                            )
                        },
                        modifier = Modifier.padding(end = 0.dp)
                    )
                }
            }
        }
    }
}

/**
 * 缩放控制
 */
@Composable
fun ZoomControls(
    onZoomIn: () -> Unit,
    onZoomOut: () -> Unit,
    onReset: () -> Unit,
    modifier: Modifier = Modifier
) {
    androidx.compose.material3.Card(
        modifier = modifier.padding(16.dp)
    ) {
        Column(
            modifier = Modifier.padding(4.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            ZoomButton(onClick = onZoomIn, text = "+")
            ZoomButton(onClick = onZoomOut, text = "-")
            ZoomButton(onClick = onReset, text = "⟲")
        }
    }
}

@Composable
fun ZoomButton(
    onClick: () -> Unit,
    text: String
) {
    IconButton(
        onClick = onClick,
        modifier = Modifier.size(40.dp)
    ) {
        Text(text, fontSize = 20.sp)
    }
}
