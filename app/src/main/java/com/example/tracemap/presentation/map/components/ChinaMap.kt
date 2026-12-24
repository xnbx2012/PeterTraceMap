package com.example.tracemap.presentation.map.components

import android.graphics.Matrix
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.calculateCentroid
import androidx.compose.foundation.gestures.calculatePan
import androidx.compose.foundation.gestures.calculateZoom
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.CenterFocusStrong
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.MyLocation
import androidx.compose.material.icons.rounded.Palette
import androidx.compose.material.icons.rounded.Remove
import androidx.compose.material.icons.rounded.TextFields
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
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
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChanged
import androidx.compose.ui.input.pointer.util.VelocityTracker
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalViewConfiguration
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.hilt.navigation.compose.hiltViewModel
import com.example.tracemap.data.preferences.MapColorMode
import com.example.tracemap.domain.model.AdminLevel
import com.example.tracemap.domain.model.MapFeatureData
import com.example.tracemap.domain.model.OverallStats
import com.example.tracemap.domain.model.PlaceSearchItem
import com.example.tracemap.domain.model.RegionHeatInfo
import com.example.tracemap.presentation.map.MapViewModel
import com.example.tracemap.presentation.map.renderer.MapBitmapSnapshot
import com.example.tracemap.presentation.map.renderer.MapPalette
import com.example.tracemap.presentation.map.renderer.MapRenderEngine
import com.example.tracemap.presentation.map.renderer.MapViewportController
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlin.math.hypot
import kotlin.math.roundToInt

/**
 * 现代化适老化中国足迹地图主界面：
 * - 双缓冲异步离屏位图渲染 -> 缩放/拖拽全程 60/120 FPS 丝滑流畅
 * - 严格基于双指中心点的照片级捏合缩放 + 惯性滑动
 * - 切换省/市/区县保持当前缩放与中心位置，零黑屏、零闪烁
 * - 市/县级别始终叠加清晰的省界轮廓
 * - 适配白昼/暗黑双套高级配色与热力图符号系统
 * - 独立地名文字显隐开关
 */
@Composable
fun ChinaMap(
    isDark: Boolean,
    viewModel: MapViewModel = hiltViewModel(),
    onAddFootprintClick: (PlaceSearchItem?) -> Unit
) {
    val state by viewModel.state.collectAsState()
    val palette = remember(isDark) { MapPalette.forDark(isDark) }
    val viewport = remember { MapViewportController() }
    val scope = rememberCoroutineScope()
    val density = LocalDensity.current.density
    val viewConfig = LocalViewConfiguration.current
    val drawMatrix = remember { Matrix() }

    // Double-buffered bitmap snapshot (swapped atomically -> zero black screen!)
    var activeSnapshot by remember { mutableStateOf<MapBitmapSnapshot?>(null) }

    // Trigger async offscreen re-render whenever data/level/theme/viewport settles
    LaunchedEffect(
        state.level,
        state.dataVersion,
        isDark,
        viewport.settledVersion,
        state.currentFeatures.size
    ) {
        val cw = viewport.canvasWidth
        val ch = viewport.canvasHeight
        if (cw <= 1f || ch <= 1f || state.currentFeatures.isEmpty()) return@LaunchedEffect

        val snap = activeSnapshot
        val vpState = viewport.snapshot()
        if (snap != null && snap.coversViewport(vpState, cw, ch, state.level, isDark, state.dataVersion)) {
            return@LaunchedEffect
        }

        val level = state.level
        val features = state.currentFeatures
        val provOverlays = state.provinceOverlays
        val heatMap = state.heatByCode
        val dataVersion = state.dataVersion

        val nextSnap = withContext(Dispatchers.Default) {
            MapRenderEngine.renderSnapshot(
                level = level,
                features = features,
                provinceOverlays = provOverlays,
                heatByCode = heatMap,
                palette = palette,
                viewport = vpState,
                canvasWidth = cw,
                canvasHeight = ch,
                dataVersion = dataVersion
            )
        }
        if (nextSnap != null) {
            activeSnapshot = nextSnap
        }
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color(palette.ocean))
    ) {
        // High-FPS Interactive Map Canvas
        Canvas(
            modifier = Modifier
                .fillMaxSize()
                .pointerInput(viewConfig) {
                    var lastTapTime = 0L
                    var lastTapX = 0f
                    var lastTapY = 0f

                    awaitEachGesture {
                        val down = awaitFirstDown(requireUnconsumed = false)
                        viewport.beginGesture()

                        val velocityTracker = VelocityTracker()
                        velocityTracker.addPosition(down.uptimeMillis, down.position)

                        var isTapCandidate = true
                        var usedMultiTouch = false
                        var totalMoved = 0f
                        val touchSlop = viewConfig.touchSlop

                        while (true) {
                            val event = awaitPointerEvent()
                            val pressed = event.changes.filter { it.pressed }
                            if (pressed.isEmpty()) {
                                break
                            }

                            if (pressed.size >= 2) {
                                usedMultiTouch = true
                                isTapCandidate = false
                                val zoom = event.calculateZoom()
                                val pan = event.calculatePan()
                                val centroid = event.calculateCentroid(useCurrent = true)
                                if (centroid.x.isFinite() && centroid.y.isFinite()) {
                                    viewport.applyPinchAndPan(
                                        centroidX = centroid.x,
                                        centroidY = centroid.y,
                                        panX = pan.x,
                                        panY = pan.y,
                                        zoomFactor = zoom
                                    )
                                }
                                event.changes.forEach { if (it.positionChanged()) it.consume() }
                            } else {
                                val change = pressed[0]
                                val pan = change.position - change.previousPosition
                                if (pan.x != 0f || pan.y != 0f) {
                                    totalMoved += hypot(pan.x, pan.y)
                                    if (totalMoved > touchSlop) {
                                        isTapCandidate = false
                                    }
                                    if (!isTapCandidate && !usedMultiTouch) {
                                        viewport.applyPinchAndPan(
                                            centroidX = change.position.x,
                                            centroidY = change.position.y,
                                            panX = pan.x,
                                            panY = pan.y,
                                            zoomFactor = 1f
                                        )
                                        velocityTracker.addPosition(change.uptimeMillis, change.position)
                                        change.consume()
                                    }
                                }
                            }
                        }

                        val now = System.currentTimeMillis()
                        if (isTapCandidate && !usedMultiTouch) {
                            val tx = down.position.x
                            val ty = down.position.y
                            val distFromLast = hypot(tx - lastTapX, ty - lastTapY)
                            if (now - lastTapTime < 280L && distFromLast < 48f * density) {
                                // Double-tap: photo-like smooth zoom around tapped point
                                lastTapTime = 0L
                                viewport.zoomAtPoint(scope, tx, ty, 2.2f)
                            } else {
                                lastTapTime = now
                                lastTapX = tx
                                lastTapY = ty
                                viewport.endGesture()
                                val (wx, wy) = viewport.screenToWorld(tx, ty)
                                viewModel.onTapWorldPoint(wx, wy)
                            }
                        } else if (!usedMultiTouch) {
                            val v = velocityTracker.calculateVelocity()
                            viewport.fling(scope, v.x, v.y)
                        } else {
                            viewport.endGesture()
                        }
                    }
                }
        ) {
            viewport.updateCanvasSize(size.width, size.height)
            val nativeCanvas = drawContext.canvas.nativeCanvas
            val vpState = viewport.snapshot()

            // Fill ocean background
            nativeCanvas.drawColor(palette.ocean)

            // Draw cached offscreen map via single GPU matrix transform (<0.5ms)
            val snap = activeSnapshot
            if (snap != null && !snap.bitmap.isRecycled) {
                MapRenderEngine.drawSnapshot(
                    canvas = nativeCanvas,
                    snapshot = snap,
                    currentViewport = vpState,
                    canvasWidth = size.width,
                    canvasHeight = size.height,
                    matrix = drawMatrix
                )
            }

            // Live crisp vector highlight for selected region
            state.selectedFeature?.let { sel ->
                MapRenderEngine.drawSelectedHighlight(
                    canvas = nativeCanvas,
                    feature = sel,
                    palette = palette,
                    viewport = vpState,
                    canvasWidth = size.width,
                    canvasHeight = size.height
                )
            }

            // Live crisp collision-avoiding labels overlay
            if (state.showLabels && state.currentFeatures.isNotEmpty()) {
                MapRenderEngine.drawLabels(
                    canvas = nativeCanvas,
                    level = state.level,
                    features = state.currentFeatures,
                    heatByCode = state.heatByCode,
                    palette = palette,
                    viewport = vpState,
                    canvasWidth = size.width,
                    canvasHeight = size.height,
                    density = density,
                    selectedCode = state.selectedFeature?.adminCode
                )
            }
        }

        // First-frame subtle loader (only while province binary loads ~5ms)
        if (state.isInitializing) {
            CircularProgressIndicator(
                modifier = Modifier.align(Alignment.Center),
                color = MaterialTheme.colorScheme.primary
            )
        }

        // Top Floating Control Bar (clean, elderly-friendly, zero GIS jargon)
        Column(
            modifier = Modifier
                .align(Alignment.TopCenter)
                .fillMaxWidth()
                .statusBarsPadding()
                .padding(horizontal = 14.dp, vertical = 10.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                // Smooth animated Segmented Level Switcher (省 | 市 | 区县)
                LevelSegmentedBar(
                    selected = state.level,
                    onSelect = { viewModel.switchLevel(it) }
                )

                // Quick icon pills: Labels Toggle + Heatmap Mode Toggle
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    MapMiniTogglePill(
                        active = state.showLabels,
                        icon = Icons.Rounded.TextFields,
                        label = "地名",
                        onClick = { viewModel.toggleLabels() }
                    )
                    MapMiniTogglePill(
                        active = state.colorMode == MapColorMode.FREQUENCY,
                        icon = Icons.Rounded.Palette,
                        label = if (state.colorMode == MapColorMode.COVERAGE) "探索" else "热度",
                        onClick = { viewModel.toggleColorMode() }
                    )
                }
            }

            // Compact summary capsule
            StatsSummaryCapsule(stats = state.overallStats)
        }

        // Bottom-left Heatmap Legend (hides smoothly when a region card is open)
        AnimatedVisibility(
            visible = state.selectedFeature == null,
            enter = fadeIn() + slideInVertically { it / 2 },
            exit = fadeOut() + slideOutVertically { it / 2 },
            modifier = Modifier
                .align(Alignment.BottomStart)
                .padding(start = 14.dp, bottom = 18.dp)
        ) {
            HeatmapLegend(
                palette = palette,
                colorMode = state.colorMode
            )
        }

        // Bottom-right Zoom Controls + Primary "记一笔" Button
        AnimatedVisibility(
            visible = state.selectedFeature == null,
            enter = fadeIn() + slideInVertically { it / 2 },
            exit = fadeOut() + slideOutVertically { it / 2 },
            modifier = Modifier
                .align(Alignment.BottomEnd)
                .padding(end = 14.dp, bottom = 18.dp)
        ) {
            Column(
                horizontalAlignment = Alignment.End,
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                ZoomControlPill(
                    onZoomIn = { viewport.zoomAtCenter(scope, 1.8f) },
                    onZoomOut = { viewport.zoomAtCenter(scope, 1f / 1.8f) },
                    onReset = { viewport.reset(scope) }
                )

                ExtendedFloatingActionButton(
                    onClick = { onAddFootprintClick(null) },
                    shape = RoundedCornerShape(18.dp),
                    containerColor = MaterialTheme.colorScheme.primary,
                    contentColor = MaterialTheme.colorScheme.onPrimary,
                    icon = { Icon(Icons.Rounded.Add, contentDescription = null, modifier = Modifier.size(24.dp)) },
                    text = {
                        Text(
                            text = "记一笔",
                            fontSize = 17.sp,
                            fontWeight = FontWeight.Bold
                        )
                    }
                )
            }
        }

        // Selected Region Slide-Up Info Card
        AnimatedVisibility(
            visible = state.selectedFeature != null,
            enter = fadeIn() + slideInVertically(
                animationSpec = spring(dampingRatio = 0.85f, stiffness = Spring.StiffnessMedium)
            ) { it },
            exit = fadeOut() + slideOutVertically { it },
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = 14.dp)
        ) {
            state.selectedFeature?.let { feature ->
                SelectedRegionCard(
                    feature = feature,
                    displayPath = state.selectedDisplayPath,
                    heat = state.selectedHeatInfo,
                    palette = palette,
                    onClose = { viewModel.clearSelection() },
                    onFocus = {
                        viewport.focusWorldBounds(
                            scope,
                            feature.worldBounds.left,
                            feature.worldBounds.top,
                            feature.worldBounds.right,
                            feature.worldBounds.bottom
                        )
                    },
                    onAddHere = {
                        scope.launch {
                            val item = viewModel.getPlaceSearchItemForSelected()
                            onAddFootprintClick(item)
                        }
                    }
                )
            }
        }
    }
}

@Composable
private fun LevelSegmentedBar(
    selected: AdminLevel,
    onSelect: (AdminLevel) -> Unit
) {
    val labels = listOf(
        AdminLevel.PROVINCE to "省",
        AdminLevel.CITY to "市",
        AdminLevel.COUNTY to "区县"
    )
    val selectedIndex = labels.indexOfFirst { it.first == selected }.coerceAtLeast(0)
    val itemWidth = 54.dp

    Surface(
        shape = RoundedCornerShape(16.dp),
        color = MaterialTheme.colorScheme.surface.copy(alpha = 0.94f),
        shadowElevation = 6.dp,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.7f))
    ) {
        BoxWithConstraints(
            modifier = Modifier
                .padding(4.dp)
                .width(itemWidth * labels.size)
                .height(38.dp)
        ) {
            val pillOffset by animateDpAsState(
                targetValue = itemWidth * selectedIndex,
                animationSpec = spring(dampingRatio = 0.82f, stiffness = Spring.StiffnessMedium),
                label = "levelPill"
            )

            // Animated active sliding pill
            Box(
                modifier = Modifier
                    .offset(x = pillOffset)
                    .width(itemWidth)
                    .fillMaxHeight()
                    .clip(RoundedCornerShape(12.dp))
                    .background(MaterialTheme.colorScheme.primary)
            )

            Row(modifier = Modifier.fillMaxSize()) {
                labels.forEach { (level, title) ->
                    val isActive = level == selected
                    Box(
                        modifier = Modifier
                            .width(itemWidth)
                            .fillMaxHeight()
                            .clip(RoundedCornerShape(12.dp))
                            .clickable { onSelect(level) },
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = title,
                            fontSize = 15.sp,
                            fontWeight = if (isActive) FontWeight.Bold else FontWeight.Medium,
                            color = if (isActive) {
                                MaterialTheme.colorScheme.onPrimary
                            } else {
                                MaterialTheme.colorScheme.onSurface
                            }
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun MapMiniTogglePill(
    active: Boolean,
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    label: String,
    onClick: () -> Unit
) {
    Surface(
        onClick = onClick,
        shape = RoundedCornerShape(16.dp),
        color = if (active) {
            MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.96f)
        } else {
            MaterialTheme.colorScheme.surface.copy(alpha = 0.92f)
        },
        shadowElevation = 5.dp,
        border = BorderStroke(
            1.dp,
            if (active) MaterialTheme.colorScheme.primary.copy(alpha = 0.45f)
            else MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.7f)
        )
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 11.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            Icon(
                imageVector = icon,
                contentDescription = label,
                modifier = Modifier.size(18.dp),
                tint = if (active) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant
            )
            Text(
                text = label,
                fontSize = 14.sp,
                fontWeight = FontWeight.SemiBold,
                color = if (active) MaterialTheme.colorScheme.onPrimaryContainer else MaterialTheme.colorScheme.onSurface
            )
        }
    }
}

@Composable
private fun StatsSummaryCapsule(stats: OverallStats) {
    Surface(
        shape = RoundedCornerShape(14.dp),
        color = MaterialTheme.colorScheme.surface.copy(alpha = 0.90f),
        shadowElevation = 3.dp,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f))
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 14.dp, vertical = 7.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Text(
                text = "已去 ${stats.visitedProvinces} 省 · ${stats.visitedCities} 城 · ${stats.visitedCounties} 区县",
                style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
                color = MaterialTheme.colorScheme.onSurface
            )
        }
    }
}

@Composable
private fun HeatmapLegend(
    palette: MapPalette,
    colorMode: MapColorMode
) {
    val gradientColors = listOf(
        Color(palette.tierColors[1]),
        Color(palette.tierColors[2]),
        Color(palette.tierColors[3]),
        Color(palette.tierColors[4]),
        Color(palette.tierColors[5])
    )
    Surface(
        shape = RoundedCornerShape(16.dp),
        color = MaterialTheme.colorScheme.surface.copy(alpha = 0.92f),
        shadowElevation = 5.dp,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.6f))
    ) {
        Column(
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 9.dp),
            verticalArrangement = Arrangement.spacedBy(5.dp)
        ) {
            Text(
                text = if (colorMode == MapColorMode.COVERAGE) "探索度（已访区县占比）" else "访问热度（次数）",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Box(
                    modifier = Modifier
                        .size(12.dp)
                        .clip(RoundedCornerShape(3.dp))
                        .background(Color(palette.unvisitedFill))
                        .shadow(0.dp)
                )
                Text("未去", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                Spacer(modifier = Modifier.width(4.dp))
                Text("少", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                Box(
                    modifier = Modifier
                        .width(68.dp)
                        .height(10.dp)
                        .clip(RoundedCornerShape(5.dp))
                        .background(Brush.horizontalGradient(gradientColors))
                )
                Text("多", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
    }
}

@Composable
private fun ZoomControlPill(
    onZoomIn: () -> Unit,
    onZoomOut: () -> Unit,
    onReset: () -> Unit
) {
    Surface(
        shape = RoundedCornerShape(18.dp),
        color = MaterialTheme.colorScheme.surface.copy(alpha = 0.94f),
        shadowElevation = 6.dp,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.6f))
    ) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            IconButton(onClick = onZoomIn, modifier = Modifier.size(46.dp)) {
                Icon(Icons.Rounded.Add, contentDescription = "放大", tint = MaterialTheme.colorScheme.onSurface)
            }
            HorizontalDivider(modifier = Modifier.width(28.dp), color = MaterialTheme.colorScheme.outlineVariant)
            IconButton(onClick = onZoomOut, modifier = Modifier.size(46.dp)) {
                Icon(Icons.Rounded.Remove, contentDescription = "缩小", tint = MaterialTheme.colorScheme.onSurface)
            }
            HorizontalDivider(modifier = Modifier.width(28.dp), color = MaterialTheme.colorScheme.outlineVariant)
            IconButton(onClick = onReset, modifier = Modifier.size(46.dp)) {
                Icon(
                    Icons.Rounded.MyLocation,
                    contentDescription = "回到全国",
                    modifier = Modifier.size(21.dp),
                    tint = MaterialTheme.colorScheme.primary
                )
            }
        }
    }
}

@Composable
private fun SelectedRegionCard(
    feature: MapFeatureData,
    displayPath: String,
    heat: RegionHeatInfo?,
    palette: MapPalette,
    onClose: () -> Unit,
    onFocus: () -> Unit,
    onAddHere: () -> Unit
) {
    val info = heat ?: RegionHeatInfo(adminCode = feature.adminCode, totalCountyCount = feature.totalChildCounties)
    val pct = (info.coverageRatio * 100f).roundToInt()

    Surface(
        shape = RoundedCornerShape(24.dp),
        color = MaterialTheme.colorScheme.surface,
        shadowElevation = 10.dp,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(18.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.Top
            ) {
                Box(
                    modifier = Modifier
                        .padding(top = 6.dp)
                        .size(14.dp)
                        .clip(CircleShape)
                        .background(Color(palette.fillForTier(info.heatTier)))
                )
                Spacer(modifier = Modifier.width(10.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = feature.name,
                        style = MaterialTheme.typography.headlineSmall,
                        color = MaterialTheme.colorScheme.onSurface,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    if (displayPath.isNotBlank() && displayPath != feature.name) {
                        Text(
                            text = displayPath,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
                IconButton(onClick = onClose, modifier = Modifier.size(36.dp)) {
                    Icon(Icons.Rounded.Close, contentDescription = "关闭")
                }
            }

            Spacer(modifier = Modifier.height(12.dp))

            // Coverage / visit stats
            if (feature.level != AdminLevel.COUNTY) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "已探索 ${info.visitedCountyCount} / ${info.totalCountyCount} 个区县",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Text(
                        text = if (info.visitCount > 0) "$pct% · 去过${info.visitCount}次" else "暂未打卡",
                        style = MaterialTheme.typography.labelMedium,
                        fontWeight = FontWeight.Bold,
                        color = if (info.isVisited) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                Spacer(modifier = Modifier.height(6.dp))
                LinearProgressIndicator(
                    progress = { info.coverageRatio },
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(8.dp)
                        .clip(RoundedCornerShape(4.dp)),
                    color = Color(palette.fillForTier(maxOf(2, info.heatTier))),
                    trackColor = MaterialTheme.colorScheme.surfaceVariant,
                    strokeCap = StrokeCap.Round
                )
            } else {
                Text(
                    text = when {
                        info.visitCount > 0 -> "已打卡 ${info.visitCount} 次"
                        info.isInferredFromParent -> "所在省市已到访（可补充具体区县记录）"
                        else -> "还没有去过这里，记一笔吧"
                    },
                    style = MaterialTheme.typography.bodyLarge,
                    color = if (info.isVisited) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant
                )
            }

            Spacer(modifier = Modifier.height(14.dp))

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                FilledTonalIconButton(
                    onClick = onFocus,
                    modifier = Modifier.size(48.dp),
                    shape = RoundedCornerShape(14.dp)
                ) {
                    Icon(Icons.Rounded.CenterFocusStrong, contentDescription = "放大查看")
                }

                Button(
                    onClick = onAddHere,
                    modifier = Modifier
                        .weight(1f)
                        .height(48.dp),
                    shape = RoundedCornerShape(14.dp)
                ) {
                    Icon(Icons.Rounded.Add, contentDescription = null, modifier = Modifier.size(20.dp))
                    Spacer(modifier = Modifier.width(6.dp))
                    Text("在这里记一笔", fontSize = 16.sp, fontWeight = FontWeight.Bold)
                }
            }
        }
    }
}
