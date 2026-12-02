package com.example.ui.ai

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.example.AppContainer
import com.example.data.local.entity.AiMemoryEntity
import com.example.data.local.entity.AiMessageEntity
import com.example.data.local.entity.AiPrivacyConfigEntity
import com.example.data.local.entity.AiProviderConfigEntity
import com.example.data.local.entity.AiRunTraceEntity
import com.example.data.local.entity.AiSuggestionProposalEntity
import com.example.domain.agent.runtime.AgentRunProgress
import com.example.domain.agent.runtime.ProposalEditOverrides
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

data class AiAssistantUiState(
    val providerConfig: AiProviderConfigEntity = AiProviderConfigEntity(),
    val privacyConfig: AiPrivacyConfigEntity = AiPrivacyConfigEntity(),
    val maskedApiKey: String = "未配置",
    val activeConversationId: String? = null,
    val messages: List<AiMessageEntity> = emptyList(),
    val pendingProposals: List<AiSuggestionProposalEntity> = emptyList(),
    val allProposals: List<AiSuggestionProposalEntity> = emptyList(),
    val memories: List<AiMemoryEntity> = emptyList(),
    val runTraces: List<AiRunTraceEntity> = emptyList(),
    val runProgress: AgentRunProgress = AgentRunProgress(),
    val statusBanner: String? = null
)

@OptIn(kotlinx.coroutines.ExperimentalCoroutinesApi::class)
class AiAssistantViewModel(private val container: AppContainer) : ViewModel() {

    private val aiDao = container.database.aiAgentDao()
    private val activeConvIdFlow = MutableStateFlow<String?>("default_main_conv")
    private val maskedKeyFlow = MutableStateFlow(container.apiKeySecureStore.getMaskedPreview())
    private val bannerFlow = MutableStateFlow<String?>(null)

    private val messagesFlow = activeConvIdFlow.flatMapLatest { convId ->
        if (convId == null) flowOf(emptyList()) else aiDao.observeMessages(convId)
    }

    private val coreConfigsFlow = combine(
        aiDao.observeProviderConfig(),
        aiDao.observePrivacyConfig(),
        maskedKeyFlow,
        activeConvIdFlow,
        bannerFlow
    ) { prov, priv, mask, convId, banner ->
        CoreConfigs(
            prov ?: AiProviderConfigEntity(),
            priv ?: AiPrivacyConfigEntity(),
            mask,
            convId,
            banner
        )
    }

    val uiState: StateFlow<AiAssistantUiState> = combine(
        coreConfigsFlow,
        messagesFlow,
        aiDao.observeProposals(),
        aiDao.observeAllMemories(),
        combine(aiDao.observeRunTraces(), container.agentRunManager.progress) { t, p -> t to p }
    ) { cfg, msgs, proposals, memories, (traces, progress) ->
        AiAssistantUiState(
            providerConfig = cfg.provider,
            privacyConfig = cfg.privacy,
            maskedApiKey = cfg.maskedKey,
            activeConversationId = cfg.convId,
            messages = msgs,
            pendingProposals = proposals.filter { it.status == "PENDING" || it.status == "DEFERRED" },
            allProposals = proposals,
            memories = memories,
            runTraces = traces,
            runProgress = progress,
            statusBanner = cfg.banner
        )
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), AiAssistantUiState())

    fun sendPrompt(prompt: String, skillId: String? = null) {
        val trimmed = prompt.trim()
        if (trimmed.isEmpty()) return
        viewModelScope.launch {
            val outcome = container.agentRunManager.runAgent(
                userPrompt = trimmed,
                conversationId = activeConvIdFlow.value,
                skillId = skillId
            )
            activeConvIdFlow.value = outcome.conversationId
            if (outcome.status == "DISABLED" || outcome.status == "FAILED" || outcome.status == "TIMEOUT") {
                bannerFlow.value = outcome.assistantMessage
            } else if (outcome.createdProposalIds.isNotEmpty()) {
                bannerFlow.value = "AI 已生成 ${outcome.createdProposalIds.size} 条待确认提案，请在下方卡片审阅后决定是否采纳。"
            }
        }
    }

    fun cancelRun() {
        container.agentRunManager.cancelActiveRun()
        bannerFlow.value = "已取消正在进行的 AI 分析"
    }

    fun startNewConversation() {
        activeConvIdFlow.value = "conv_${java.util.UUID.randomUUID().toString().take(8)}"
        bannerFlow.value = "已新建空白对话"
    }

    fun saveProviderConfig(
        isEnabled: Boolean,
        displayName: String,
        baseUrl: String,
        modelName: String,
        timeoutSec: Int,
        maxTokens: Int,
        maxToolRounds: Int,
        temperature: Double,
        supportsToolCalling: Boolean,
        supportsStructuredOutput: Boolean,
        newRawApiKey: String?
    ) {
        viewModelScope.launch {
            if (!newRawApiKey.isNullOrBlank()) {
                container.apiKeySecureStore.saveApiKey(newRawApiKey)
            }
            val hasKey = container.apiKeySecureStore.hasApiKey()
            maskedKeyFlow.value = container.apiKeySecureStore.getMaskedPreview()
            val updated = uiState.value.providerConfig.copy(
                isAiEnabled = isEnabled,
                displayName = displayName.trim().ifBlank { "OpenAI Compatible" },
                baseUrl = baseUrl.trim(),
                modelName = modelName.trim(),
                timeoutSec = timeoutSec.coerceIn(5, 180),
                maxTokens = maxTokens.coerceIn(256, 16000),
                maxToolRounds = maxToolRounds.coerceIn(1, 10),
                temperature = temperature.coerceIn(0.0, 2.0),
                supportsToolCalling = supportsToolCalling,
                supportsStructuredOutput = supportsStructuredOutput,
                hasApiKeyConfigured = hasKey,
                updatedAt = System.currentTimeMillis()
            )
            aiDao.upsertProviderConfig(updated)
            bannerFlow.value = "已保存 AI 服务配置（API Key 仅加密保存在 Android Keystore，绝不进入备份）"
        }
    }

    fun clearApiKey() {
        viewModelScope.launch {
            container.apiKeySecureStore.clearApiKey()
            maskedKeyFlow.value = container.apiKeySecureStore.getMaskedPreview()
            aiDao.upsertProviderConfig(
                uiState.value.providerConfig.copy(
                    hasApiKeyConfigured = false,
                    updatedAt = System.currentTimeMillis()
                )
            )
            bannerFlow.value = "已从 Android Keystore 清除 API Key"
        }
    }

    fun updatePrivacyConfig(updated: AiPrivacyConfigEntity) {
        viewModelScope.launch {
            aiDao.upsertPrivacyConfig(updated.copy(updatedAt = System.currentTimeMillis()))
            bannerFlow.value = "已更新 AI 数据隐私授权范围"
        }
    }

    fun approveProposal(proposalId: String, overrides: ProposalEditOverrides? = null) {
        viewModelScope.launch {
            val res = container.approvalManager.approveProposal(
                proposalId = proposalId,
                confirmFromUi = true,
                overrides = overrides
            )
            bannerFlow.value = res.message
        }
    }

    fun rejectProposal(proposalId: String) {
        viewModelScope.launch {
            val res = container.approvalManager.rejectProposal(proposalId)
            bannerFlow.value = res.message
        }
    }

    fun deferProposal(proposalId: String) {
        viewModelScope.launch {
            val res = container.approvalManager.deferProposal(proposalId)
            bannerFlow.value = res.message
        }
    }

    fun addMemory(type: String, title: String, content: String) {
        if (title.isBlank() || content.isBlank()) return
        viewModelScope.launch {
            container.memoryManager.addMemory(type, title, content, isInferred = false)
            bannerFlow.value = "已新增记忆「$title」"
        }
    }

    fun toggleMemory(memory: AiMemoryEntity, enabled: Boolean) {
        viewModelScope.launch {
            container.memoryManager.toggleMemory(memory, enabled)
        }
    }

    fun deleteMemory(id: String) {
        viewModelScope.launch {
            container.memoryManager.deleteMemory(id)
            bannerFlow.value = "已删除该条记忆"
        }
    }

    fun clearAllMemories() {
        viewModelScope.launch {
            container.memoryManager.clearAllMemories()
            bannerFlow.value = "已清空全部 AI 记忆（业务数据库不受影响）"
        }
    }

    fun clearBanner() {
        bannerFlow.value = null
    }

    private data class CoreConfigs(
        val provider: AiProviderConfigEntity,
        val privacy: AiPrivacyConfigEntity,
        val maskedKey: String,
        val convId: String?,
        val banner: String?
    )

    class Factory(private val container: AppContainer) : ViewModelProvider.Factory {
        @Suppress("UNCHECKED_CAST")
        override fun <T : ViewModel> create(modelClass: Class<T>): T = AiAssistantViewModel(container) as T
    }
}
