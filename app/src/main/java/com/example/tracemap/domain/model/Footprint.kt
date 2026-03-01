package com.example.tracemap.domain.model

import androidx.room.Entity
import androidx.room.PrimaryKey
import kotlinx.serialization.Serializable

/**
 * 足迹记录
 */
@Entity(tableName = "footprints")
@Serializable
data class Footprint(
    @PrimaryKey(autoGenerate = true)
    val id: Long = 0,
    val adminCode: String,
    val adminName: String,
    val level: AdminLevel,
    val visitDate: Long,
    val note: String? = null
) {
    /**
     * 获取AdminCode对象
     */
    fun getAdminCodeObj(): AdminCode = AdminCode.fromString(adminCode)

    /**
     * 格式化日期显示
     */
    fun getFormattedDate(): String {
        val date = java.util.Date(visitDate)
        val format = java.text.SimpleDateFormat("yyyy-MM-dd", java.util.Locale.getDefault())
        return format.format(date)
    }
}
