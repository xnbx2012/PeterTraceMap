package com.example.tracemap.data.model

import kotlinx.serialization.Serializable

/**
 * 行政区划数据模型（从area_code_2024.json解析）
 */
@Serializable
data class AreaCodeNode(
    val code: Long,
    val name: String,
    val level: Int,
    val pcode: Long,
    val children: List<AreaCodeNode> = emptyList()
)

/**
 * 省市区数据
 */
data class ProvinceData(
    val code: String,    // 省级编码 (如 "11")
    val name: String     // 省份名称
)

data class CityData(
    val code: String,    // 城市编码 (如 "01")
    val name: String     // 城市名称
)

data class CountyData(
    val code: String,    // 区县编码 (如 "01")
    val name: String     // 区县名称
)
