package com.privacyvpn.core.database.dao

import androidx.room.*
import com.privacyvpn.core.database.entity.AuditLogEntry
import kotlinx.coroutines.flow.Flow

@Dao
interface AuditLogDao {

    @Query("SELECT * FROM audit_logs ORDER BY timestamp DESC LIMIT :limit")
    fun getRecentLogs(limit: Int = 100): Flow<List<AuditLogEntry>>

    @Query("SELECT * FROM audit_logs ORDER BY timestamp DESC LIMIT :limit")
    suspend fun getRecentLogsSync(limit: Int = 100): List<AuditLogEntry>

    @Query("SELECT * FROM audit_logs WHERE severity = :severity ORDER BY timestamp DESC LIMIT :limit")
    fun getBySeverity(severity: String, limit: Int = 50): Flow<List<AuditLogEntry>>

    @Query("SELECT * FROM audit_logs WHERE domain = :domain ORDER BY timestamp DESC LIMIT :limit")
    fun getByDomain(domain: String, limit: Int = 50): Flow<List<AuditLogEntry>>

    @Query("SELECT * FROM audit_logs WHERE timestamp BETWEEN :startTime AND :endTime ORDER BY timestamp DESC")
    fun getByTimeRange(startTime: Long, endTime: Long): Flow<List<AuditLogEntry>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insert(entry: AuditLogEntry): Long

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertAll(vararg entries: AuditLogEntry)

    @Query("DELETE FROM audit_logs WHERE timestamp < :beforeTimestamp")
    suspend fun deleteOlderThan(beforeTimestamp: Long): Int

    @Query("DELETE FROM audit_logs WHERE id = :id")
    suspend fun deleteById(id: Long)

    @Query("DELETE FROM audit_logs")
    suspend fun clearAll()

    @Query("SELECT COUNT(*) FROM audit_logs")
    suspend fun count(): Long

    @Query("SELECT COUNT(*) FROM audit_logs WHERE severity = 'CRITICAL'")
    suspend fun countCritical(): Long
}
