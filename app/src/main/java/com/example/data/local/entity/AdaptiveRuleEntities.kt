package com.example.data.local.entity

import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey
import com.squareup.moshi.JsonClass

/**
 * Structured, serializable adaptive training rule (no arbitrary scripting).
 * Evaluated deterministically with explicit priority ordering:
 * SAFETY(100) > USER_EXPLICIT(80) > DAILY_STATE(60) > INTER_SET(50) > BASELINE(30) > PROGRESSION(20)
 */
@JsonClass(generateAdapter = true)
@Entity(
    tableName = "adaptive_rules",
    indices = [Index("isEnabled"), Index("priority"), Index("targetExerciseId")]
)
data class AdaptiveRuleEntity(
    @PrimaryKey val id: String,
    val name: String,
    val description: String = "",
    val priorityTier: String = "DAILY_STATE", // SAFETY, USER_EXPLICIT, DAILY_STATE, INTER_SET, BASELINE, PROGRESSION
    val priority: Int = 60,
    val logicOperator: String = "AND", // AND, OR
    val conditionsJson: String = "[]", // List<AdaptiveRuleCondition>
    val actionsJson: String = "[]", // List<AdaptiveRuleAction>
    val targetExerciseId: String? = null, // null = applies to all exercises or filtered by category
    val targetCategory: String? = null, // STRENGTH, RUNNING, or muscle group tag
    val effectiveFromIso: String? = null,
    val effectiveUntilIso: String? = null,
    val isBuiltIn: Boolean = false,
    val isEnabled: Boolean = true,
    val version: Int = 1,
    val createdAt: Long = System.currentTimeMillis(),
    val updatedAt: Long = System.currentTimeMillis()
)

/**
 * Immutable history snapshot saved whenever a user edits an adaptive rule.
 */
@JsonClass(generateAdapter = true)
@Entity(
    tableName = "adaptive_rule_versions",
    indices = [Index("ruleId"), Index("savedAt")]
)
data class AdaptiveRuleVersionEntity(
    @PrimaryKey val id: String,
    val ruleId: String,
    val version: Int,
    val snapshotJson: String,
    val changeNote: String = "",
    val savedAt: Long = System.currentTimeMillis()
)
