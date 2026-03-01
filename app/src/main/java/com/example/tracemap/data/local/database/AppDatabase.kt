package com.example.tracemap.data.local.database

import androidx.room.Database
import androidx.room.RoomDatabase
import androidx.room.TypeConverters
import com.example.tracemap.data.local.entity.Converters
import com.example.tracemap.data.local.entity.FootprintEntity

/**
 * 应用数据库
 */
@Database(
    entities = [FootprintEntity::class],
    version = 1,
    exportSchema = false
)
@TypeConverters(Converters::class)
abstract class AppDatabase : RoomDatabase() {
    abstract fun footprintDao(): FootprintDao
}
