package com.privacyvpn.core.database.dao

import androidx.room.*
import com.privacyvpn.core.database.entity.TrackingDomain
import kotlinx.coroutines.flow.Flow

@Dao
interface TrackingDomainDao {

    @Query("SELECT * FROM tracking_domains ORDER BY domain ASC")
    fun getAll(): Flow<List<TrackingDomain>>

    @Query("SELECT * FROM tracking_domains WHERE domain = :domain LIMIT 1")
    suspend fun getByDomain(domain: String): TrackingDomain?

    @Query("SELECT * FROM tracking_domains WHERE category = :category ORDER BY domain ASC")
    fun getByCategory(category: String): Flow<List<TrackingDomain>>

    @Query("SELECT * FROM tracking_domains WHERE is_monitored = 1")
    fun getMonitored(): Flow<List<TrackingDomain>>

    @Query("SELECT * FROM tracking_domains WHERE is_blocked = 1")
    fun getBlocked(): Flow<List<TrackingDomain>>

    @Query("SELECT domain FROM tracking_domains WHERE is_monitored = 1")
    suspend fun getMonitoredDomainNames(): List<String>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insert(domain: TrackingDomain): Long

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertAll(vararg domains: TrackingDomain)

    @Update
    suspend fun update(domain: TrackingDomain)

    @Delete
    suspend fun delete(domain: TrackingDomain)

    @Query("DELETE FROM tracking_domains WHERE domain = :domain")
    suspend fun deleteByDomain(domain: String)

    @Query("SELECT COUNT(*) FROM tracking_domains")
    suspend fun count(): Int
}
