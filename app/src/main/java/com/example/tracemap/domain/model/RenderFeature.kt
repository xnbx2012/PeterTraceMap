package com.example.tracemap.domain.model

import com.example.tracemap.data.asset.GeometrySimplifier

/**
 * 渲染特性 - 用于地图渲染
 */
data class RenderFeature(
    val adminCode: String,
    val name: String,
    val level: AdminLevel,
    val polygons: List<List<List<List<Double>>>>,  // 简化后的多边形坐标: List<Polygon> where Polygon = List<Ring> where Ring = List<Coordinate> where Coordinate = List<Double>
    val bounds: Bounds,
    val isVisited: Boolean = false,
    val isSelected: Boolean = false
) {
    companion object {
        fun fromFeature(
            feature: Feature,
            level: AdminLevel,
            simplifyTolerance: Double = 0.0,
            isVisited: Boolean = false
        ): RenderFeature? {
            val coords = feature.geometry.getPolygonCoordinates()
            if (coords.isEmpty()) return null

            val simplifiedCoords = if (simplifyTolerance > 0) {
                GeometrySimplifier.simplifyPolygons(coords, simplifyTolerance)
            } else {
                coords
            }

            val bounds = feature.geometry.getBounds() ?: return null

            return RenderFeature(
                adminCode = feature.getAdminCode(),
                name = feature.getName(),
                level = level,
                polygons = simplifiedCoords,
                bounds = bounds,
                isVisited = isVisited
            )
        }
    }
}

/**
 * 地图变换状态
 */
data class MapTransform(
    val scale: Float = 1f,
    val offsetX: Float = 0f,
    val offsetY: Float = 0f
) {
    /**
     * 应用缩放
     */
    fun withScale(newScale: Float, pivot: Offset? = null): MapTransform {
        return if (pivot != null) {
            val scaleRatio = newScale / scale
            val newOffsetX = pivot.x - (pivot.x - offsetX) * scaleRatio
            val newOffsetY = pivot.y - (pivot.y - offsetY) * scaleRatio
            MapTransform(newScale, newOffsetX, newOffsetY)
        } else {
            copy(scale = newScale)
        }
    }

    /**
     * 应用平移
     */
    fun withPan(deltaX: Float, deltaY: Float): MapTransform {
        return copy(offsetX = offsetX + deltaX, offsetY = offsetY + deltaY)
    }

    companion object {
        val IDENTITY = MapTransform()
    }
}

/**
 * 2D偏移量
 */
data class Offset(val x: Float, val y: Float)
