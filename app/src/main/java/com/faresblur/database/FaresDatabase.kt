package com.faresblur.database

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase

@Database(
    entities = [ProtectionEventEntity::class, ProbeResultEntity::class],
    version = 1,
    exportSchema = true,
)
abstract class FaresDatabase : RoomDatabase() {

    abstract fun protectionEventDao(): ProtectionEventDao

    abstract fun probeResultDao(): ProbeResultDao

    companion object {
        private const val NAME = "faresblur.db"

        fun create(context: Context): FaresDatabase =
            Room.databaseBuilder(context.applicationContext, FaresDatabase::class.java, NAME)
                .fallbackToDestructiveMigration()
                .build()
    }
}
