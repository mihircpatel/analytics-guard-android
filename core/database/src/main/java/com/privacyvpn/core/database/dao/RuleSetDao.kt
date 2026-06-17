package com.privacyvpn.core.database.dao

import androidx.room.*
import com.privacyvpn.core.database.entity.RuleSet
import kotlinx.coroutines.flow.Flow

@Dao
interface RuleSetDao {

    @Query("SELECT * FROM rule_sets WHERE is_active = 1 ORDER BY priority DESC")
    fun getActiveRules(): Flow<List<RuleSet>>

    @Query("SELECT * FROM rule_sets WHERE domain = :domain AND is_active = 1 ORDER BY priority DESC")
    fun getActiveRulesForDomain(domain: String): Flow<List<RuleSet>>

    @Query("SELECT * FROM rule_sets WHERE domain = :domain AND is_active = 1 ORDER BY priority DESC")
    suspend fun getActiveRulesForDomainSync(domain: String): List<RuleSet>

    @Query("SELECT * FROM rule_sets ORDER BY domain ASC, priority DESC")
    fun getAll(): Flow<List<RuleSet>>

    @Query("SELECT * FROM rule_sets WHERE id = :id LIMIT 1")
    suspend fun getById(id: Long): RuleSet?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insert(rule: RuleSet): Long

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertAll(vararg rules: RuleSet)

    @Update
    suspend fun update(rule: RuleSet)

    @Delete
    suspend fun delete(rule: RuleSet)

    @Query("DELETE FROM rule_sets WHERE id = :id")
    suspend fun deleteById(id: Long)

    @Query("SELECT COUNT(*) FROM rule_sets WHERE is_active = 1")
    suspend fun countActive(): Int
}
