package com.faresblur.database

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import kotlinx.coroutines.flow.Flow

@Dao
interface ProtectionEventDao {

    @Insert
    suspend fun insert(event: ProtectionEventEntity): Long

    @Query("SELECT * FROM protection_events ORDER BY timestamp DESC LIMIT :limit")
    fun recent(limit: Int): Flow<List<ProtectionEventEntity>>

    @Query("SELECT * FROM protection_events ORDER BY timestamp DESC LIMIT :limit")
    suspend fun recentOnce(limit: Int): List<ProtectionEventEntity>

    @Query("SELECT COUNT(*) FROM protection_events")
    fun totalCount(): Flow<Int>

    @Query("SELECT COUNT(*) FROM protection_events WHERE timestamp >= :since")
    suspend fun countSince(since: Long): Int

    @Query("SELECT COUNT(*) FROM protection_events WHERE timestamp >= :since")
    fun countSinceFlow(since: Long): Flow<Int>

    @Query("SELECT module AS module, COUNT(*) AS count FROM protection_events WHERE timestamp >= :since GROUP BY module")
    suspend fun countsByModuleSince(since: Long): List<ModuleCount>

    @Query("SELECT module AS module, COUNT(*) AS count FROM protection_events GROUP BY module")
    suspend fun countsByModuleAll(): List<ModuleCount>

    @Query("SELECT COUNT(*) FROM protection_events")
    suspend fun totalOnce(): Int

    @Query("DELETE FROM protection_events")
    suspend fun deleteAll()

    @Query("DELETE FROM protection_events WHERE timestamp < :before")
    suspend fun deleteOlderThan(before: Long): Int
}

@Dao
interface ProbeResultDao {

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(result: ProbeResultEntity)

    @Query("SELECT * FROM capture_probes")
    fun all(): Flow<List<ProbeResultEntity>>

    @Query("SELECT * FROM capture_probes")
    suspend fun allOnce(): List<ProbeResultEntity>

    @Query("SELECT * FROM capture_probes WHERE appId = :appId LIMIT 1")
    suspend fun forApp(appId: String): ProbeResultEntity?

    @Query("DELETE FROM capture_probes")
    suspend fun deleteAll()
}
