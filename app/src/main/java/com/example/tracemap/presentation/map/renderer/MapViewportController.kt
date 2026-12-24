package com.example.tracemap.presentation.map.renderer

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.AnimationVector3D
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.TwoWayConverter
import androidx.compose.animation.core.exponentialDecay
import androidx.compose.animation.core.spring
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.setValue
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.launch

/**
 * 地图视口控制器（完全脱离 ViewModel 高频状态更新）。
 * 在双指缩放/拖拽/惯性滑动期间，仅更新 FloatState 供 Canvas draw 阶段读取，
 * 做到 **0 次 Composable 重组**，稳定 60/120 FPS 丝滑体验。
 */
@Stable
class MapViewportController {
    var scale by mutableFloatStateOf(1f)
        private set
    var offsetX by mutableFloatStateOf(0f)
        private set
    var offsetY by mutableFloatStateOf(0f)
        private set

    var canvasWidth by mutableFloatStateOf(0f)
        private set
    var canvasHeight by mutableFloatStateOf(0f)
        private set

    /** 手势或惯性滑动结束时自增，用于触发高质量离屏位图重绘。 */
    var settledVersion by mutableIntStateOf(0)
        private set

    var isInteracting: Boolean = false
        private set

    private var activeAnimJob: Job? = null

    private val viewportConverter = TwoWayConverter<ViewportState, AnimationVector3D>(
        convertToVector = { AnimationVector3D(it.scale, it.offsetX, it.offsetY) },
        convertFromVector = { ViewportState(it.v1, it.v2, it.v3) }
    )

    fun updateCanvasSize(width: Float, height: Float) {
        if (width > 0f && height > 0f) {
            val changed = canvasWidth != width || canvasHeight != height
            canvasWidth = width
            canvasHeight = height
            if (changed) {
                settledVersion++
            }
        }
    }

    fun snapshot(): ViewportState = ViewportState(scale, offsetX, offsetY)

    fun cancelAnimations() {
        activeAnimJob?.cancel()
        activeAnimJob = null
    }

    fun beginGesture() {
        cancelAnimations()
        isInteracting = true
    }

    fun applyPinchAndPan(
        centroidX: Float,
        centroidY: Float,
        panX: Float,
        panY: Float,
        zoomFactor: Float
    ) {
        val next = MapViewportMath.applyPinchAndPan(
            current = snapshot(),
            canvasWidth = canvasWidth,
            canvasHeight = canvasHeight,
            centroidX = centroidX,
            centroidY = centroidY,
            panX = panX,
            panY = panY,
            zoomFactor = zoomFactor
        )
        scale = next.scale
        offsetX = next.offsetX
        offsetY = next.offsetY
    }

    fun endGesture() {
        isInteracting = false
        settledVersion++
    }

    fun fling(scope: CoroutineScope, velocityX: Float, velocityY: Float) {
        cancelAnimations()
        if (kotlin.math.hypot(velocityX, velocityY) < 220f) {
            isInteracting = false
            settledVersion++
            return
        }
        isInteracting = true
        val startX = offsetX
        val startY = offsetY
        val decay = exponentialDecay<Float>(frictionMultiplier = 1.6f)
        activeAnimJob = scope.launch {
            try {
                coroutineScope {
                    val ax = Animatable(startX)
                    val ay = Animatable(startY)
                    val j1 = launch {
                        ax.animateDecay(velocityX, decay) {
                            val clamped = MapViewportMath.clampPan(
                                ViewportState(scale, value, offsetY),
                                canvasWidth,
                                canvasHeight
                            )
                            offsetX = clamped.offsetX
                        }
                    }
                    val j2 = launch {
                        ay.animateDecay(velocityY, decay) {
                            val clamped = MapViewportMath.clampPan(
                                ViewportState(scale, offsetX, value),
                                canvasWidth,
                                canvasHeight
                            )
                            offsetY = clamped.offsetY
                        }
                    }
                    j1.join()
                    j2.join()
                }
            } finally {
                isInteracting = false
                settledVersion++
            }
        }
    }

    fun animateTo(scope: CoroutineScope, target: ViewportState) {
        cancelAnimations()
        val clamped = MapViewportMath.clampPan(target, canvasWidth, canvasHeight)
        isInteracting = true
        val anim = Animatable(snapshot(), viewportConverter)
        activeAnimJob = scope.launch {
            try {
                anim.animateTo(
                    targetValue = clamped,
                    animationSpec = spring(
                        dampingRatio = 0.86f,
                        stiffness = Spring.StiffnessMediumLow
                    )
                ) {
                    scale = value.scale
                    offsetX = value.offsetX
                    offsetY = value.offsetY
                }
            } finally {
                isInteracting = false
                settledVersion++
            }
        }
    }

    fun zoomAtCenter(scope: CoroutineScope, factor: Float) {
        val target = MapViewportMath.applyPinchAndPan(
            current = snapshot(),
            canvasWidth = canvasWidth,
            canvasHeight = canvasHeight,
            centroidX = canvasWidth * 0.5f,
            centroidY = canvasHeight * 0.5f,
            panX = 0f,
            panY = 0f,
            zoomFactor = factor
        )
        animateTo(scope, target)
    }

    fun zoomAtPoint(scope: CoroutineScope, sx: Float, sy: Float, factor: Float) {
        val target = MapViewportMath.applyPinchAndPan(
            current = snapshot(),
            canvasWidth = canvasWidth,
            canvasHeight = canvasHeight,
            centroidX = sx,
            centroidY = sy,
            panX = 0f,
            panY = 0f,
            zoomFactor = factor
        )
        animateTo(scope, target)
    }

    fun reset(scope: CoroutineScope) {
        animateTo(scope, ViewportState(1f, 0f, 0f))
    }

    fun focusWorldBounds(scope: CoroutineScope, minX: Float, minY: Float, maxX: Float, maxY: Float) {
        val target = MapViewportMath.computeFocusState(
            minWX = minX,
            minWY = minY,
            maxWX = maxX,
            maxWY = maxY,
            canvasWidth = canvasWidth,
            canvasHeight = canvasHeight
        )
        animateTo(scope, target)
    }

    fun screenToWorld(sx: Float, sy: Float): Pair<Float, Float> {
        return MapViewportMath.screenToWorld(sx, sy, snapshot(), canvasWidth, canvasHeight)
    }
}
