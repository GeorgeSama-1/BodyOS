package com.example.data.local.dao

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Upsert
import com.example.data.local.entity.AdaptiveRuleEntity
import com.example.data.local.entity.AdaptiveRuleVersionEntity
import kotlinx.coroutines.flow.Flow

@Dao
interface AdaptiveRuleDao {
    @Query("SELECT * FROM adaptive_rules ORDER BY priority DESC, updatedAt DESC")
    fun observeAllRules(): Flow<List<AdaptiveRuleEntity>>

    @Query("SELECT * FROM adaptive_rules WHERE isEnabled = 1 ORDER BY priority DESC, updatedAt DESC")
    suspend fun getEnabledRulesOnce(): List<AdaptiveRuleEntity>

    @Query("SELECT * FROM adaptive_rules ORDER BY priority DESC, updatedAt DESC")
    suspend fun getAllRulesOnce(): List<AdaptiveRuleEntity>

    @Query("SELECT * FROM adaptive_rules WHERE id = :id LIMIT 1")
    suspend fun getRuleByIdOnce(id: String): AdaptiveRuleEntity?

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insertRuleIfAbsent(rule: AdaptiveRuleEntity): Long

    @Upsert
    suspend fun upsertRule(rule: AdaptiveRuleEntity)

    @Query("DELETE FROM adaptive_rules WHERE id = :id")
    suspend fun deleteRule(id: String)

    @Query("SELECT * FROM adaptive_rule_versions WHERE ruleId = :ruleId ORDER BY version DESC")
    fun observeRuleVersions(ruleId: String): Flow<List<AdaptiveRuleVersionEntity>>

    @Query("SELECT * FROM adaptive_rule_versions WHERE ruleId = :ruleId ORDER BY version DESC")
    suspend fun getRuleVersionsOnce(ruleId: String): List<AdaptiveRuleVersionEntity>

    @Query("SELECT * FROM adaptive_rule_versions")
    suspend fun getAllRuleVersions(): List<AdaptiveRuleVersionEntity>

    @Upsert
    suspend fun upsertRuleVersion(version: AdaptiveRuleVersionEntity)
}
