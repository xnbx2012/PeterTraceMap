package com.example.tracemap.presentation.map.renderer

import kotlin.math.abs

/**
 * 纯 Kotlin 视口变换数学（完全对齐照片缩放直觉）。
 * 坐标系约定：
 *   screenX = canvasCenterX + (worldX - worldCenterX) * effectiveScale + offsetX
 *   screenY = canvasCenterY + (worldY - worldCenterY) * effectiveScale + offsetY
 * 其中 effectiveScale = baseFitScale * scale。
 */
data class ViewportState(
    val scale: Float = 1f,
    val offsetX: Float = 0f,
    val offsetY: Float = 0f
)

object MapViewportMath {
    const val MIN_SCALE = 0.85f
    const val MAX_SCALE = 250f

    /**
     * 以屏幕点 centroid 为缩放中心进行双指捏合缩放 + 同时平移。
     * 数学不变量：在 pan = (0, 0) 且未触及缩放上下限时，缩放前后 centroid 下方的世界坐标点完全不动！
     */
    fun applyPinchAndPan(
        current: ViewportState,
        canvasWidth: Float,
        canvasHeight: Float,
        centroidX: Float,
        centroidY: Float,
        panX: Float,
        panY: Float,
        zoomFactor: Float
    ): ViewportState {
        val targetScale = (current.scale * zoomFactor).coerceIn(MIN_SCALE, MAX_SCALE)
        val actualZoom = if (current.scale > 0f) targetScale / current.scale else 1f

        val pivotX = centroidX - canvasWidth * 0.5f
        val pivotY = centroidY - canvasHeight * 0.5f

        val newOffsetX = pivotX - (pivotX - current.offsetX) * actualZoom + panX
        val newOffsetY = pivotY - (pivotY - current.offsetY) * actualZoom + panY

        return clampPan(
            ViewportState(targetScale, newOffsetX, newOffsetY),
            canvasWidth,
            canvasHeight
        )
    }

    fun applyPan(
        current: ViewportState,
        canvasWidth: Float,
        canvasHeight: Float,
        deltaX: Float,
        deltaY: Float
    ): ViewportState {
        return clampPan(
            current.copy(offsetX = current.offsetX + deltaX, offsetY = current.offsetY + deltaY),
            canvasWidth,
            canvasHeight
        )
    }

    fun clampPan(
        state: ViewportState,
        canvasWidth: Float,
        canvasHeight: Float
    ): ViewportState {
        if (canvasWidth <= 0f || canvasHeight <= 0f) return state
        val baseFit = MapProjection.computeBaseFitScale(canvasWidth, canvasHeight)
        val effScale = baseFit * state.scale
        val halfWorldW = MapProjection.WORLD_WIDTH * 0.5f * effScale
        val halfWorldH = MapProjection.WORLD_HEIGHT * 0.5f * effScale

        // Allow generous downward pan so South China Sea islands remain reachable,
        // while preventing the user from losing the map completely off-screen.
        val maxOffsetX = halfWorldW + canvasWidth * 0.35f
        val maxOffsetYUp = halfWorldH + canvasHeight * 0.35f
        val maxOffsetYDown = halfWorldH + canvasHeight * 0.55f

        return state.copy(
            offsetX = state.offsetX.coerceIn(-maxOffsetX, maxOffsetX),
            offsetY = state.offsetY.coerceIn(-maxOffsetYDown, maxOffsetYUp)
        )
    }

    fun screenToWorld(
        sx: Float,
        sy: Float,
        state: ViewportState,
        canvasWidth: Float,
        canvasHeight: Float
    ): Pair<Float, Float> {
        val baseFit = MapProjection.computeBaseFitScale(canvasWidth, canvasHeight)
        val effScale = baseFit * state.scale
        val wcx = MapProjection.WORLD_WIDTH * 0.5f
        val wcy = MapProjection.WORLD_HEIGHT * 0.5f
        val wx = (sx - canvasWidth * 0.5f - state.offsetX) / effScale + wcx
        val wy = (sy - canvasHeight * 0.5f - state.offsetY) / effScale + wcy
        return wx to wy
    }

    fun worldToScreen(
        wx: Float,
        wy: Float,
        state: ViewportState,
        canvasWidth: Float,
        canvasHeight: Float
    ): Pair<Float, Float> {
        val baseFit = MapProjection.computeBaseFitScale(canvasWidth, canvasHeight)
        val effScale = baseFit * state.scale
        val wcx = MapProjection.WORLD_WIDTH * 0.5f
        val wcy = MapProjection.WORLD_HEIGHT * 0.5f
        val sx = canvasWidth * 0.5f + (wx - wcx) * effScale + state.offsetX
        val sy = canvasHeight * 0.5f + (wy - wcy) * effScale + state.offsetY
        return sx to sy
    }

    /**
     * 计算将指定世界矩形居中并适当留白显示所需的目标视口。
     */
    fun computeFocusState(
        minWX: Float,
        minWY: Float,
        maxWX: Float,
        maxWY: Float,
        canvasWidth: Float,
        canvasHeight: Float,
        fillRatio: Float = 0.62f
    ): ViewportState {
        if (canvasWidth <= 0f || canvasHeight <= 0f) return ViewportState()
        val bw = maxOf(1f, maxWX - minWX)
        val bh = maxOf(1f, maxWY - minWY)
        val baseFit = MapProjection.computeBaseFitScale(canvasWidth, canvasHeight)
        val targetEff = minOf((canvasWidth * fillRatio) / bw, (canvasHeight * fillRatio) / bh)
        val targetScale = (targetEff / baseFit).coerceIn(1f, 160f)
        val eff = baseFit * targetScale

        val boxCX = (minWX + maxWX) * 0.5f
        val boxCY = (minWY + maxWY) * 0.5f
        val wcx = MapProjection.WORLD_WIDTH * 0.5f
        val wcy = MapProjection.WORLD_HEIGHT * 0.5f

        val offsetX = -(boxCX - wcx) * eff
        val offsetY = -(boxCY - wcy) * eff

        return clampPan(ViewportState(targetScale, offsetX, offsetY), canvasWidth, canvasHeight)
    }

    fun nearlyEqual(a: ViewportState, b: ViewportState, eps: Float = 0.5f): Boolean {
        return abs(a.scale - b.scale) < 0.002f &&
            abs(a.offsetX - b.offsetX) < eps &&
            abs(a.offsetY - b.offsetY) < eps
    }
}
