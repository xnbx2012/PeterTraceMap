package com.example.tracemap.data.local.entity

import androidx.room.TypeConverter
import com.example.tracemap.domain.model.AdminLevel

/**
 * Room 类型转换器
 */
class Converters {
    @TypeConverter
    fun fromAdminLevel(level: AdminLevel): String {
        return level.name
    }

    @TypeConverter
    fun toAdminLevel(value: String): AdminLevel {
        return try {
            AdminLevel.valueOf(value)
        } catch (e: IllegalArgumentException) {
            AdminLevel.PROVINCE
        }
    }
}
