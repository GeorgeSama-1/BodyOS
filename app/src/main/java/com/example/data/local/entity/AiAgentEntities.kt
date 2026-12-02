package com.example.data.local.entity

import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey
import com.squareup.moshi.JsonClass

/**
 * User-configurable LLM provider settings.
 * API keys are NEVER stored in this table — they are stored encrypted in Android Keystore via ApiKeySecureStore.
 * AI feature is strictly OFF by default (isAiEnabled = false).
 */
@JsonClass(generateAdapter = true)
@Entity(tableName = "ai_provider_configs")
data class AiProviderConfigEntity(
    @PrimaryKey val id: String = "default_provider",
    val isAiEnabled: Boolean = false,
    val providerType: String = "OPENAI_COMPATIBLE",
    val displayName: String = "OpenAI Compatible",
    val baseUrl: String = "https://api.openai.com/v1",
    val modelName: String = "gpt-4o-mini",
    val timeoutSec: Int = 45,
    val maxTokens: Int = 1200,
    val maxToolRounds: Int = 6,
    val temperature: Double = 0.2,
    val supportsToolCalling: Boolean = true,
    val supportsStructuredOutput: Boolean = true,
    val hasApiKeyConfigured: Boolean = false,
    val updatedAt: Long = System.currentTimeMillis()
)

/**
 * Granular privacy consent & data category allowlist for AI Agent.
 * Sensitive categories (GPS tracks, body photos, raw health records) default to FALSE.
 */
@JsonClass(generateAdapter = true)
@Entity(tableName = "ai_privacy_configs")
data class AiPrivacyConfigEntity(
    @PrimaryKey val id: String = "default_privacy",
    val hasAcceptedPrivacyNotice: Boolean = false,
    val privacyNoticeVersion: String = "v2.0",
    val allowProfileSummary: Boolean = true,
    val allowTrainingSummary: Boolean = true,
    val allowNutritionSummary: Boolean = true,
    val allowBodyMetricsSummary: Boolean = true,
    val allowRecoverySummary: Boolean = true,
    val allowGpsTracks: Boolean = false, // Default DENY
    val allowBodyPhotos: Boolean = false, // Default DENY
    val allowRawHealthRecords: Boolean = false, // Default DENY
    val sanitizeTraceLogs: Boolean = true,
    val updatedAt: Long = System.currentTimeMillis()
)

/**
 * Inspectable, user-editable Agent Memory.
 * Database business records remain the Single Source of Truth (SSOT); memory only stores
 * preferences, constraints, short-term working context, or tagged historical summaries.
 */
@JsonClass(generateAdapter = true)
@Entity(
    tableName = "ai_memories",
    indices = [Index("memoryType"), Index("isEnabled")]
)
data class AiMemoryEntity(
    @PrimaryKey val id: String,
    val memoryType: String, // USER_PROFILE, USER_PREFERENCE, WORKING_MEMORY, HISTORICAL_SUMMARY
    val title: String,
    val content: String,
    val isInferred: Boolean = false, // Inferred vs explicitly stated by user
    val isEnabled: Boolean = true,
    val sourceRunId: String? = null,
    val createdAt: Long = System.currentTimeMillis(),
    val updatedAt: Long = System.currentTimeMillis()
)

@JsonClass(generateAdapter = true)
@Entity(
    tableName = "ai_conversations",
    indices = [Index("updatedAt")]
)
data class AiConversationEntity(
    @PrimaryKey val id: String,
    val title: String,
    val skillId: String? = null,
    val createdAt: Long = System.currentTimeMillis(),
    val updatedAt: Long = System.currentTimeMillis()
)

@JsonClass(generateAdapter = true)
@Entity(
    tableName = "ai_messages",
    foreignKeys = [
        ForeignKey(
            entity = AiConversationEntity::class,
            parentColumns = ["id"],
            childColumns = ["conversationId"],
            onDelete = ForeignKey.CASCADE
        )
    ],
    indices = [Index("conversationId"), Index("createdAt")]
)
data class AiMessageEntity(
    @PrimaryKey val id: String,
    val conversationId: String,
    val runId: String? = null,
    val role: String, // USER, ASSISTANT, SYSTEM, TOOL_SUMMARY
    val content: String,
    val structuredJson: String? = null,
    val toolCallsSummaryJson: String = "[]",
    val createdAt: Long = System.currentTimeMillis()
)

/**
 * Auditable execution trace for every AI Agent run.
 * Distinguishes real provider token usage vs unknown/local estimate; never records API keys or raw GPS.
 */
@JsonClass(generateAdapter = true)
@Entity(
    tableName = "ai_run_traces",
    indices = [Index("conversationId"), Index("startedAt"), Index("status")]
)
data class AiRunTraceEntity(
    @PrimaryKey val runId: String,
    val conversationId: String? = null,
    val skillId: String? = null,
    val providerName: String = "",
    val modelName: String = "",
    val status: String = "RUNNING", // RUNNING, COMPLETED, CANCELLED, FAILED, TIMEOUT, TOKEN_LIMIT
    val roundsUsed: Int = 0,
    val toolCallsCount: Int = 0,
    val toolTraceJson: String = "[]", // Sanitized tool calls, latency, status
    val promptTokens: Int? = null, // null if provider didn't return usage
    val completionTokens: Int? = null,
    val totalTokens: Int? = null,
    val isTokenUsageEstimated: Boolean = false,
    val estimatedLocalTokens: Int? = null,
    val latencyMs: Long = 0L,
    val errorMessage: String? = null,
    val startedAt: Long = System.currentTimeMillis(),
    val finishedAt: Long? = null
)

/**
 * Version-checked, idempotent AI proposal awaiting explicit user UI confirmation.
 * AI can ONLY create proposals; execution happens exclusively via deterministic domain services
 * after a real user confirmation click.
 */
@JsonClass(generateAdapter = true)
@Entity(
    tableName = "ai_suggestion_proposals",
    indices = [Index("status"), Index("runId"), Index("proposalType")]
)
data class AiSuggestionProposalEntity(
    @PrimaryKey val id: String,
    val runId: String? = null,
    val conversationId: String? = null,
    val proposalType: String, // TRAINING_ADJUSTMENT, NUTRITION_ADJUSTMENT, SCHEDULE_ADJUSTMENT
    val title: String,
    val summary: String,
    val reason: String,
    val riskWarning: String = "",
    val evidenceJson: String = "{}",
    val beforeSnapshotJson: String = "{}",
    val afterSnapshotJson: String = "{}",
    val payloadJson: String = "{}",
    val targetEntityVersion: Long = 0L, // Checked before execution to prevent stale overwrite
    val idempotencyKey: String,
    val status: String = "PENDING", // PENDING, ACCEPTED, ACCEPTED_MODIFIED, REJECTED, DEFERRED, EXPIRED, REVOKED
    val appliedRevisionId: String? = null,
    val createdAt: Long = System.currentTimeMillis(),
    val decidedAt: Long? = null
)
