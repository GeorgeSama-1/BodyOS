package com.example.data.local.dao

import androidx.room.Dao
import androidx.room.Query
import androidx.room.Upsert
import com.example.data.local.entity.AiConversationEntity
import com.example.data.local.entity.AiMemoryEntity
import com.example.data.local.entity.AiMessageEntity
import com.example.data.local.entity.AiPrivacyConfigEntity
import com.example.data.local.entity.AiProviderConfigEntity
import com.example.data.local.entity.AiRunTraceEntity
import com.example.data.local.entity.AiSuggestionProposalEntity
import kotlinx.coroutines.flow.Flow

@Dao
interface AiAgentDao {
    // Provider Config
    @Query("SELECT * FROM ai_provider_configs WHERE id = 'default_provider' LIMIT 1")
    fun observeProviderConfig(): Flow<AiProviderConfigEntity?>

    @Query("SELECT * FROM ai_provider_configs WHERE id = 'default_provider' LIMIT 1")
    suspend fun getProviderConfigOnce(): AiProviderConfigEntity?

    @Upsert
    suspend fun upsertProviderConfig(config: AiProviderConfigEntity)

    // Privacy Config
    @Query("SELECT * FROM ai_privacy_configs WHERE id = 'default_privacy' LIMIT 1")
    fun observePrivacyConfig(): Flow<AiPrivacyConfigEntity?>

    @Query("SELECT * FROM ai_privacy_configs WHERE id = 'default_privacy' LIMIT 1")
    suspend fun getPrivacyConfigOnce(): AiPrivacyConfigEntity?

    @Upsert
    suspend fun upsertPrivacyConfig(config: AiPrivacyConfigEntity)

    // Memories
    @Query("SELECT * FROM ai_memories ORDER BY updatedAt DESC")
    fun observeAllMemories(): Flow<List<AiMemoryEntity>>

    @Query("SELECT * FROM ai_memories WHERE isEnabled = 1 ORDER BY updatedAt DESC")
    suspend fun getEnabledMemoriesOnce(): List<AiMemoryEntity>

    @Query("SELECT * FROM ai_memories")
    suspend fun getAllMemoriesOnce(): List<AiMemoryEntity>

    @Upsert
    suspend fun upsertMemory(memory: AiMemoryEntity)

    @Query("DELETE FROM ai_memories WHERE id = :id")
    suspend fun deleteMemory(id: String)

    @Query("DELETE FROM ai_memories")
    suspend fun clearAllMemories()

    // Conversations & Messages
    @Query("SELECT * FROM ai_conversations ORDER BY updatedAt DESC LIMIT 50")
    fun observeConversations(): Flow<List<AiConversationEntity>>

    @Query("SELECT * FROM ai_conversations WHERE id = :id LIMIT 1")
    suspend fun getConversationOnce(id: String): AiConversationEntity?

    @Upsert
    suspend fun upsertConversation(conversation: AiConversationEntity)

    @Query("DELETE FROM ai_conversations WHERE id = :id")
    suspend fun deleteConversation(id: String)

    @Query("SELECT * FROM ai_messages WHERE conversationId = :conversationId ORDER BY createdAt ASC")
    fun observeMessages(conversationId: String): Flow<List<AiMessageEntity>>

    @Query("SELECT * FROM ai_messages WHERE conversationId = :conversationId ORDER BY createdAt ASC")
    suspend fun getMessagesOnce(conversationId: String): List<AiMessageEntity>

    @Upsert
    suspend fun upsertMessage(message: AiMessageEntity)

    // Run Traces
    @Query("SELECT * FROM ai_run_traces ORDER BY startedAt DESC LIMIT 100")
    fun observeRunTraces(): Flow<List<AiRunTraceEntity>>

    @Query("SELECT * FROM ai_run_traces WHERE runId = :runId LIMIT 1")
    suspend fun getRunTraceOnce(runId: String): AiRunTraceEntity?

    @Query("SELECT * FROM ai_run_traces")
    suspend fun getAllRunTracesOnce(): List<AiRunTraceEntity>

    @Upsert
    suspend fun upsertRunTrace(trace: AiRunTraceEntity)

    @Query("DELETE FROM ai_run_traces")
    suspend fun clearRunTraces()

    // Suggestion Proposals
    @Query("SELECT * FROM ai_suggestion_proposals ORDER BY createdAt DESC LIMIT 100")
    fun observeProposals(): Flow<List<AiSuggestionProposalEntity>>

    @Query("SELECT * FROM ai_suggestion_proposals WHERE status = 'PENDING' ORDER BY createdAt DESC")
    fun observePendingProposals(): Flow<List<AiSuggestionProposalEntity>>

    @Query("SELECT * FROM ai_suggestion_proposals WHERE id = :id LIMIT 1")
    suspend fun getProposalByIdOnce(id: String): AiSuggestionProposalEntity?

    @Query("SELECT * FROM ai_suggestion_proposals WHERE idempotencyKey = :key LIMIT 1")
    suspend fun getProposalByIdempotencyKeyOnce(key: String): AiSuggestionProposalEntity?

    @Query("SELECT * FROM ai_suggestion_proposals")
    suspend fun getAllProposalsOnce(): List<AiSuggestionProposalEntity>

    @Upsert
    suspend fun upsertProposal(proposal: AiSuggestionProposalEntity)
}
