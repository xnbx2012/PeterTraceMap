package com.example.tracemap.data.local.entity

import androidx.room.Entity
import androidx.room.PrimaryKey
import com.example.tracemap.domain.model.AdminLevel
import com.example.tracemap.domain.model.Footprint

/**
 * 足迹实体
 */
@Entity(tableName = "footprints")
data class FootprintEntity(
    @PrimaryKey(autoGenerate = true)
    val id: Long = 0,
    val adminCode: String,
    val adminName: String,
    val level: AdminLevel,
    val visitDate: Long,
    val note: String? = null
) {
    /**
     * 转换为领域模型
     */
    fun toDomainModel(): Footprint {
        return Footprint(
            id = id,
            adminCode = adminCode,
            adminName = adminName,
            level = level,
            visitDate = visitDate,
            note = note
        )
    }

    companion object {
        /**
         * 从领域模型创建实体
         */
        fun fromDomainModel(footprint: Footprint): FootprintEntity {
            return FootprintEntity(
                id = footprint.id,
                adminCode = footprint.adminCode,
                adminName = footprint.adminName,
                level = footprint.level,
                visitDate = footprint.visitDate,
                note = footprint.note
            )
        }
    }
}
