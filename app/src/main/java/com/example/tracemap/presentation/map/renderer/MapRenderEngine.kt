package com.example.tracemap.presentation.map.renderer

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Typeface
import com.example.tracemap.domain.model.AdminLevel
import com.example.tracemap.domain.model.MapFeatureData
import com.example.tracemap.domain.model.RegionHeatInfo
import kotlin.math.abs

/**
 * 双缓冲离屏位图渲染器 + 实时矢量叠加层（选中高亮 & 智能避让文字标注）。
 *
 * 性能关键设计：
 * - 底图（填充色 + 细边界 + 省界轮廓叠加）在后台线程渲染到含 25% 溢出边距的 Bitmap 上；
 * - 手指双指缩放/拖拽/惯性滑动期间，UI 线程只需 1 次 GPU Matrix drawBitmap（< 0.5ms）；
 * - 切换省/市/县、暗黑/白昼、热力模式时，旧图保持可见直至新图渲染完成原子替换，**零黑屏、零闪烁**！
 */
class MapBitmapSnapshot(
    val bitmap: Bitmap,
    val level: AdminLevel,
    val isDark: Boolean,
    val dataVersion: Int,
    val renderedScale: Float,
    val renderedOffsetX: Float,
    val renderedOffsetY: Float,
    val canvasWidth: Float,
    val canvasHeight: Float,
    val worldLeft: Float,
    val worldTop: Float,
    val worldRight: Float,
    val worldBottom: Float,
    val effScale: Float
) {
    fun coversViewport(
        state: ViewportState,
        cw: Float,
        ch: Float,
        level: AdminLevel,
        isDark: Boolean,
        dataVersion: Int
    ): Boolean {
        if (this.level != level || this.isDark != isDark || this.dataVersion != dataVersion) return false
        val scaleRatio = state.scale / renderedScale
        if (scaleRatio < 0.72f || scaleRatio > 1.38f) return false
        val (vl, vt) = MapViewportMath.screenToWorld(0f, 0f, state, cw, ch)
        val (vr, vb) = MapViewportMath.screenToWorld(cw, ch, state, cw, ch)
        return vl >= worldLeft && vt >= worldTop && vr <= worldRight && vb <= worldBottom
    }
}

object MapRenderEngine {
    private const val BLEED_RATIO = 0.25f

    /**
     * 在后台线程渲染一张高质量带 25% 溢出边距的底图位图。
     */
    fun renderSnapshot(
        level: AdminLevel,
        features: List<MapFeatureData>,
        provinceOverlays: List<MapFeatureData>,
        heatByCode: Map<String, RegionHeatInfo>,
        palette: MapPalette,
        viewport: ViewportState,
        canvasWidth: Float,
        canvasHeight: Float,
        dataVersion: Int
    ): MapBitmapSnapshot? {
        if (canvasWidth <= 1f || canvasHeight <= 1f || features.isEmpty()) return null

        val maxSide = 1920f
        val bleedFactor = 1f + BLEED_RATIO * 2f
        val rawW = canvasWidth * bleedFactor
        val rawH = canvasHeight * bleedFactor
        val downscale = minOf(1f, maxSide / maxOf(rawW, rawH))

        val bmpW = maxOf(64, (rawW * downscale).toInt())
        val bmpH = maxOf(64, (rawH * downscale).toInt())

        val bitmap = Bitmap.createBitmap(bmpW, bmpH, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bitmap)
        canvas.drawColor(palette.ocean)

        val baseFit = MapProjection.computeBaseFitScale(canvasWidth, canvasHeight)
        val effScale = baseFit * viewport.scale
        val wcx = MapProjection.WORLD_WIDTH * 0.5f
        val wcy = MapProjection.WORLD_HEIGHT * 0.5f

        val padX = canvasWidth * BLEED_RATIO
        val padY = canvasHeight * BLEED_RATIO

        val (worldLeft, worldTop) = MapViewportMath.screenToWorld(-padX, -padY, viewport, canvasWidth, canvasHeight)
        val (worldRight, worldBottom) = MapViewportMath.screenToWorld(
            canvasWidth + padX,
            canvasHeight + padY,
            viewport,
            canvasWidth,
            canvasHeight
        )
        val cullRect = RectF(worldLeft, worldTop, worldRight, worldBottom)

        val totalScale = effScale * downscale
        val transX = (padX + canvasWidth * 0.5f + viewport.offsetX) * downscale - wcx * totalScale
        val transY = (padY + canvasHeight * 0.5f + viewport.offsetY) * downscale - wcy * totalScale

        canvas.save()
        canvas.translate(transX, transY)
        canvas.scale(totalScale, totalScale)

        val fillPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.FILL
        }

        // Subtle national drop shadow using province outlines
        if (provinceOverlays.isNotEmpty()) {
            fillPaint.color = palette.landShadowColor
            canvas.save()
            val shadowOff = 2.8f / totalScale
            canvas.translate(0f, shadowOff)
            for (pf in provinceOverlays) {
                if (RectF.intersects(cullRect, pf.worldBounds)) {
                    canvas.drawPath(pf.worldPath, fillPaint)
                }
            }
            canvas.restore()
        }

        // Draw filled regions (viewport-culled!)
        for (f in features) {
            if (!RectF.intersects(cullRect, f.worldBounds)) continue
            val tier = heatByCode[f.adminCode]?.heatTier ?: 0
            fillPaint.color = palette.fillForTier(tier)
            canvas.drawPath(f.worldPath, fillPaint)
        }

        // Draw internal region borders
        val borderStrokeWorld = when (level) {
            AdminLevel.PROVINCE -> 1.15f / totalScale
            AdminLevel.CITY -> (if (viewport.scale > 6f) 1.0f else 0.72f) / totalScale
            AdminLevel.COUNTY -> (if (viewport.scale > 12f) 1.1f else 0.55f) / totalScale
        }
        val strokePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            color = palette.borderColor
            strokeWidth = borderStrokeWorld
            strokeJoin = Paint.Join.ROUND
        }

        for (f in features) {
            if (!RectF.intersects(cullRect, f.worldBounds)) continue
            canvas.drawPath(f.worldPath, strokePaint)
        }

        // Requirement #6: ALWAYS overlay clear Province contours when showing City or County level!
        if (level != AdminLevel.PROVINCE && provinceOverlays.isNotEmpty()) {
            val provStrokeWorld = when (level) {
                AdminLevel.CITY -> 1.65f / totalScale
                AdminLevel.COUNTY -> 1.9f / totalScale
                else -> 1.2f / totalScale
            }
            val provPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                style = Paint.Style.STROKE
                color = palette.provinceOverlayColor
                strokeWidth = provStrokeWorld
                strokeJoin = Paint.Join.ROUND
            }
            for (pf in provinceOverlays) {
                if (!RectF.intersects(cullRect, pf.worldBounds)) continue
                canvas.drawPath(pf.worldPath, provPaint)
            }
        }

        canvas.restore()

        return MapBitmapSnapshot(
            bitmap = bitmap,
            level = level,
            isDark = palette.isDark,
            dataVersion = dataVersion,
            renderedScale = viewport.scale,
            renderedOffsetX = viewport.offsetX,
            renderedOffsetY = viewport.offsetY,
            canvasWidth = canvasWidth,
            canvasHeight = canvasHeight,
            worldLeft = worldLeft,
            worldTop = worldTop,
            worldRight = worldRight,
            worldBottom = worldBottom,
            effScale = totalScale
        )
    }

    /**
     * 在 UI Canvas 上绘制缓存位图（使用单一 GPU Matrix，保证缩放拖拽极速流畅）。
     */
    fun drawSnapshot(
        canvas: Canvas,
        snapshot: MapBitmapSnapshot,
        currentViewport: ViewportState,
        canvasWidth: Float,
        canvasHeight: Float,
        matrix: Matrix
    ) {
        val baseFit = MapProjection.computeBaseFitScale(canvasWidth, canvasHeight)
        val currEff = baseFit * currentViewport.scale
        val relScale = currEff / snapshot.effScale

        val wcx = MapProjection.WORLD_WIDTH * 0.5f
        val wcy = MapProjection.WORLD_HEIGHT * 0.5f

        val snapWorldAtZeroX = snapshot.worldLeft
        val snapWorldAtZeroY = snapshot.worldTop

        val screenXOfSnapLeft = canvasWidth * 0.5f + (snapWorldAtZeroX - wcx) * currEff + currentViewport.offsetX
        val screenYOfSnapTop = canvasHeight * 0.5f + (snapWorldAtZeroY - wcy) * currEff + currentViewport.offsetY

        matrix.reset()
        matrix.postScale(relScale, relScale)
        matrix.postTranslate(screenXOfSnapLeft, screenYOfSnapTop)
        canvas.drawBitmap(snapshot.bitmap, matrix, BITMAP_PAINT)
    }

    /**
     * 在实时矢量层绘制优雅的选中区域高亮（双层描边 + 柔光，永远锐利不模糊）。
     */
    fun drawSelectedHighlight(
        canvas: Canvas,
        feature: MapFeatureData,
        palette: MapPalette,
        viewport: ViewportState,
        canvasWidth: Float,
        canvasHeight: Float
    ) {
        val baseFit = MapProjection.computeBaseFitScale(canvasWidth, canvasHeight)
        val effScale = baseFit * viewport.scale
        val wcx = MapProjection.WORLD_WIDTH * 0.5f
        val wcy = MapProjection.WORLD_HEIGHT * 0.5f

        canvas.save()
        canvas.translate(
            canvasWidth * 0.5f + viewport.offsetX - wcx * effScale,
            canvasHeight * 0.5f + viewport.offsetY - wcy * effScale
        )
        canvas.scale(effScale, effScale)

        // Subtle tinted fill overlay
        SELECTION_FILL_PAINT.color = palette.selectionFillOverlay
        canvas.drawPath(feature.worldPath, SELECTION_FILL_PAINT)

        // Outer soft contrast casing
        SELECTION_GLOW_PAINT.color = palette.selectionGlowColor
        SELECTION_GLOW_PAINT.strokeWidth = 7f / effScale
        canvas.drawPath(feature.worldPath, SELECTION_GLOW_PAINT)

        // Crisp inner emerald stroke
        SELECTION_STROKE_PAINT.color = palette.selectionStrokeColor
        SELECTION_STROKE_PAINT.strokeWidth = 3f / effScale
        canvas.drawPath(feature.worldPath, SELECTION_STROKE_PAINT)

        canvas.restore()
    }

    /**
     * 智能文字标注叠加层：
     * - 根据当前缩放级别自动控制显示密度
     * - 已访问区域和面积较大区域优先显示
     * - 屏幕空间碰撞检测避免文字互相重叠
     * - 带描边光晕确保白昼/暗黑以及各种热力底色上都清晰可读
     */
    fun drawLabels(
        canvas: Canvas,
        level: AdminLevel,
        features: List<MapFeatureData>,
        heatByCode: Map<String, RegionHeatInfo>,
        palette: MapPalette,
        viewport: ViewportState,
        canvasWidth: Float,
        canvasHeight: Float,
        density: Float,
        selectedCode: String?
    ) {
        // Skip dense city/county labels when zoomed far out to avoid clutter
        val minScaleForLevel = when (level) {
            AdminLevel.PROVINCE -> 0.5f
            AdminLevel.CITY -> 1.6f
            AdminLevel.COUNTY -> 4.2f
        }
        if (viewport.scale < minScaleForLevel) return

        val textSizePx = when (level) {
            AdminLevel.PROVINCE -> (12f * density).coerceIn(22f, 40f)
            AdminLevel.CITY -> (11f * density).coerceIn(20f, 36f)
            AdminLevel.COUNTY -> (10.5f * density).coerceIn(19f, 34f)
        }

        LABEL_HALO_PAINT.textSize = textSizePx
        LABEL_HALO_PAINT.strokeWidth = 3.2f * density
        LABEL_TEXT_PAINT.textSize = textSizePx

        // Order candidates: selected -> visited -> larger area
        val candidates = ArrayList<MapFeatureData>(features.size)
        for (f in features) {
            val (sx, sy) = MapViewportMath.worldToScreen(
                f.labelWorldX, f.labelWorldY, viewport, canvasWidth, canvasHeight
            )
            if (sx < -60f || sx > canvasWidth + 60f || sy < -40f || sy > canvasHeight + 40f) continue
            candidates.add(f)
        }

        candidates.sortWith(
            compareByDescending<MapFeatureData> { it.adminCode == selectedCode }
                .thenByDescending { heatByCode[it.adminCode]?.isVisited == true }
                .thenByDescending { it.areaWeight }
        )

        val occupied = ArrayList<RectF>(minOf(candidates.size, 64))
        val pad = 4f * density
        val maxLabels = when (level) {
            AdminLevel.PROVINCE -> 40
            AdminLevel.CITY -> 90
            AdminLevel.COUNTY -> 75
        }
        val fm = LABEL_TEXT_PAINT.fontMetrics
        val textHalfH = (fm.descent - fm.ascent) * 0.5f

        var drawn = 0
        for (f in candidates) {
            if (drawn >= maxLabels) break
            val (sx, sy) = MapViewportMath.worldToScreen(
                f.labelWorldX, f.labelWorldY, viewport, canvasWidth, canvasHeight
            )
            val label = if (level == AdminLevel.PROVINCE) f.shortName else f.name.take(6)
            val textW = LABEL_TEXT_PAINT.measureText(label)
            val rect = RectF(
                sx - textW * 0.5f - pad,
                sy - textHalfH - pad * 0.5f,
                sx + textW * 0.5f + pad,
                sy + textHalfH + pad * 0.5f
            )

            var collides = false
            for (o in occupied) {
                if (RectF.intersects(rect, o)) {
                    collides = true
                    break
                }
            }
            if (collides) continue
            occupied.add(rect)

            val heat = heatByCode[f.adminCode]
            val isVisited = heat?.isVisited == true
            val isSelected = f.adminCode == selectedCode

            LABEL_HALO_PAINT.color = if (isVisited) palette.visitedLabelHaloColor else palette.labelHaloColor
            LABEL_TEXT_PAINT.color = if (isSelected) {
                palette.selectionStrokeColor
            } else if (isVisited) {
                palette.visitedLabelTextColor
            } else {
                palette.labelTextColor
            }
            LABEL_TEXT_PAINT.typeface = if (isVisited || isSelected) Typeface.DEFAULT_BOLD else Typeface.DEFAULT
            LABEL_HALO_PAINT.typeface = LABEL_TEXT_PAINT.typeface

            val baseline = sy - (fm.ascent + fm.descent) * 0.5f
            canvas.drawText(label, sx, baseline, LABEL_HALO_PAINT)
            canvas.drawText(label, sx, baseline, LABEL_TEXT_PAINT)
            drawn++
        }
    }

    private val BITMAP_PAINT = Paint(Paint.FILTER_BITMAP_FLAG)

    private val SELECTION_FILL_PAINT = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
    }

    private val SELECTION_GLOW_PAINT = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeJoin = Paint.Join.ROUND
        strokeCap = Paint.Cap.ROUND
    }

    private val SELECTION_STROKE_PAINT = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeJoin = Paint.Join.ROUND
        strokeCap = Paint.Cap.ROUND
    }

    private val LABEL_HALO_PAINT = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeJoin = Paint.Join.ROUND
        textAlign = Paint.Align.CENTER
    }

    private val LABEL_TEXT_PAINT = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
        textAlign = Paint.Align.CENTER
    }
}
