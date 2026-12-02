package com.example.domain.agent.runtime

import com.example.data.local.BodyOsDatabase
import com.example.data.local.entity.AiConversationEntity
import com.example.data.local.entity.AiMessageEntity
import com.example.data.local.entity.AiPrivacyConfigEntity
import com.example.data.local.entity.AiProviderConfigEntity
import com.example.data.local.entity.AiRunTraceEntity
import com.example.domain.engine.DateUtils
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.withTimeout
import org.json.JSONArray
import org.json.JSONObject
import java.util.UUID
import java.util.concurrent.atomic.AtomicReference

data class AgentRunProgress(
    val isRunning: Boolean = false,
    val activeRunId: String? = null,
    val statusText: String = "",
    val currentRound: Int = 0,
    val executedToolLabels: List<String> = emptyList()
)

data class AgentRunOutcome(
    val runId: String,
    val conversationId: String,
    val status: String, // COMPLETED, CANCELLED, FAILED, TIMEOUT, TOKEN_LIMIT, DISABLED
    val assistantMessage: String,
    val createdProposalIds: List<String> = emptyList(),
    val trace: AiRunTraceEntity
)

/**
 * Full BodyOS AI Agent Runtime Loop, RunManager & Sanitized TraceRecorder.
 * Guarantees:
 * - Strictly OFF by default (`isAiEnabled = false` -> zero LLM calls).
 * - Multi-round tool calling with maxToolRounds, duplicate-call loop guard, total token budget,
 *   single-tool timeout, and whole-run timeout.
 * - Cooperative cancellation: if cancelled or superseded by a newer run, late responses are discarded
 *   and never written to conversation history.
 * - Fallback mode when `supportsToolCalling = false`: prefetches safe read-only summary locally.
 * - Trace records real provider token usage (never fabricated) alongside optional local token estimate,
 *   and sanitizes API keys / GPS coordinates.
 */
class AgentRunManager(
    private val database: BodyOsDatabase,
    private val llmProvider: LlmProvider,
    private val dispatcher: ToolRegistryAndDispatcher,
    private val memoryManager: MemoryManager,
    private val contextBuilder: ContextBuilder = ContextBuilder(),
    private val wholeRunTimeoutMsOverride: Long? = null,
    private val tokenBudgetOverride: Int? = null
) {
    private val _progress = MutableStateFlow(AgentRunProgress())
    val progress: StateFlow<AgentRunProgress> = _progress.asStateFlow()

    private val activeRunIdRef = AtomicReference<String?>(null)

    fun cancelActiveRun() {
        activeRunIdRef.set(null)
        _progress.value = AgentRunProgress(isRunning = false, statusText = "已取消当前分析")
    }

    suspend fun runAgent(
        userPrompt: String,
        conversationId: String? = null,
        skillId: String? = null,
        todayIso: String = DateUtils.todayIso()
    ): AgentRunOutcome {
        val aiDao = database.aiAgentDao()
        val providerConfig = aiDao.getProviderConfigOnce() ?: AiProviderConfigEntity()
        val privacyConfig = aiDao.getPrivacyConfigOnce() ?: AiPrivacyConfigEntity()

        val runId = "run_${UUID.randomUUID().toString().take(8)}"
        val convId = conversationId ?: "conv_${UUID.randomUUID().toString().take(8)}"
        val startedAt = System.currentTimeMillis()

        // 1. Strict OFF-by-default & privacy consent gate — ZERO network calls allowed when off
        if (!providerConfig.isAiEnabled) {
            val trace = AiRunTraceEntity(
                runId = runId,
                conversationId = convId,
                skillId = skillId,
                providerName = providerConfig.displayName,
                modelName = providerConfig.modelName,
                status = "FAILED",
                errorMessage = "AI 助手默认关闭，未发起任何网络请求。",
                startedAt = startedAt,
                finishedAt = System.currentTimeMillis()
            )
            return AgentRunOutcome(
                runId = runId,
                conversationId = convId,
                status = "DISABLED",
                assistantMessage = "AI 助手当前为关闭状态。所有核心离线功能均可正常使用；如需启用，请先在「AI 配置与隐私」中阅读隐私说明并手动开启。",
                trace = trace
            )
        }

        if (!privacyConfig.hasAcceptedPrivacyNotice) {
            val trace = AiRunTraceEntity(
                runId = runId,
                conversationId = convId,
                skillId = skillId,
                providerName = providerConfig.displayName,
                modelName = providerConfig.modelName,
                status = "FAILED",
                errorMessage = "未确认隐私授权说明，已阻止数据发送。",
                startedAt = startedAt,
                finishedAt = System.currentTimeMillis()
            )
            return AgentRunOutcome(
                runId = runId,
                conversationId = convId,
                status = "DISABLED",
                assistantMessage = "尚未确认 AI 数据隐私说明。请先在「AI 配置与隐私」中勾选确认允许的数据范围后再使用。",
                trace = trace
            )
        }

        // Ensure conversation & save user message
        val existingConv = aiDao.getConversationOnce(convId)
        if (existingConv == null) {
            aiDao.upsertConversation(
                AiConversationEntity(
                    id = convId,
                    title = SkillRegistry.getSkillById(skillId)?.title ?: userPrompt.take(24),
                    skillId = skillId,
                    createdAt = startedAt,
                    updatedAt = startedAt
                )
            )
        }
        aiDao.upsertMessage(
            AiMessageEntity(
                id = "msg_${UUID.randomUUID().toString().take(8)}",
                conversationId = convId,
                runId = runId,
                role = "USER",
                content = userPrompt,
                createdAt = startedAt
            )
        )

        // Register active run ID (supersedes any previous run)
        activeRunIdRef.set(runId)
        val initialTrace = AiRunTraceEntity(
            runId = runId,
            conversationId = convId,
            skillId = skillId,
            providerName = providerConfig.displayName,
            modelName = providerConfig.modelName,
            status = "RUNNING",
            startedAt = startedAt
        )
        aiDao.upsertRunTrace(initialTrace)
        _progress.value = AgentRunProgress(
            isRunning = true,
            activeRunId = runId,
            statusText = "正在构建隐私安全上下文..."
        )

        val skill = SkillRegistry.getSkillById(skillId)
        val enabledMemories = memoryManager.getEnabledMemories()
        val history = aiDao.getMessagesOnce(convId).dropLast(1) // exclude current user message

        val fallbackSnapshot = if (!providerConfig.supportsToolCalling) {
            buildSafeFallbackSnapshot(privacyConfig, runId, convId, todayIso)
        } else null

        val built = contextBuilder.buildMessages(
            userPrompt = userPrompt,
            skill = skill,
            privacy = privacyConfig,
            enabledMemories = enabledMemories,
            recentHistory = history,
            supportsToolCalling = providerConfig.supportsToolCalling,
            fallbackDataSnapshot = fallbackSnapshot,
            todayIso = todayIso
        )

        val toolDefs = if (providerConfig.supportsToolCalling) {
            dispatcher.getToolDefinitions(privacyConfig)
        } else {
            emptyList()
        }

        val requestConfig = LlmRequestConfig(
            baseUrl = providerConfig.baseUrl,
            modelName = providerConfig.modelName,
            timeoutSec = providerConfig.timeoutSec,
            maxTokens = providerConfig.maxTokens,
            temperature = providerConfig.temperature,
            supportsToolCalling = providerConfig.supportsToolCalling,
            supportsStructuredOutput = providerConfig.supportsStructuredOutput
        )

        val messages = built.messages.toMutableList()
        val toolTraceItems = JSONArray()
        val executedLabels = mutableListOf<String>()
        val createdProposals = mutableListOf<String>()
        val seenCallSignatures = mutableMapOf<String, Int>()

        var roundsUsed = 0
        var toolCallsCount = 0
        var realPromptTokens: Int? = null
        var realCompletionTokens: Int? = null
        var realTotalTokens: Int? = null
        var estimatedLocalTokens = built.estimatedPromptTokens

        val maxRounds = providerConfig.maxToolRounds.coerceIn(1, 10)
        val totalTokenBudget = tokenBudgetOverride ?: (providerConfig.maxTokens * (maxRounds + 2)).coerceAtLeast(4000)
        val wholeRunTimeoutMs = wholeRunTimeoutMsOverride ?: (providerConfig.timeoutSec.coerceIn(5, 180) * 1000L * 2)

        var finalStatus = "COMPLETED"
        var finalText = ""
        var errorMessage: String? = null

        try {
            withTimeout(wholeRunTimeoutMs) {
                while (true) {
                    if (activeRunIdRef.get() != runId) {
                        finalStatus = "CANCELLED"
                        errorMessage = "运行已被用户取消或新请求取代"
                        break
                    }
                    roundsUsed++
                    _progress.value = AgentRunProgress(
                        isRunning = true,
                        activeRunId = runId,
                        statusText = "正在分析中（第 $roundsUsed 轮）...",
                        currentRound = roundsUsed,
                        executedToolLabels = executedLabels.toList()
                    )

                    val response = llmProvider.chat(
                        messages = messages,
                        tools = if (roundsUsed <= maxRounds) toolDefs else emptyList(),
                        config = requestConfig
                    )

                    // Discard late response if cancelled during network flight
                    if (activeRunIdRef.get() != runId) {
                        finalStatus = "CANCELLED"
                        errorMessage = "运行已取消，已丢弃过期响应"
                        break
                    }

                    // Accumulate honest real usage if reported by provider
                    response.usage?.let { u ->
                        u.promptTokens?.let { realPromptTokens = (realPromptTokens ?: 0) + it }
                        u.completionTokens?.let { realCompletionTokens = (realCompletionTokens ?: 0) + it }
                        u.totalTokens?.let { realTotalTokens = (realTotalTokens ?: 0) + it }
                    }
                    estimatedLocalTokens += ContextBuilder.estimateTokens(response.content)

                    // Token budget check
                    val observedTokens = realTotalTokens ?: estimatedLocalTokens
                    if (observedTokens > totalTokenBudget) {
                        finalStatus = "TOKEN_LIMIT"
                        errorMessage = "已达本次运行的 Token 预算上限 ($observedTokens > $totalTokenBudget)"
                        finalText = response.content?.takeIf { it.isNotBlank() }
                            ?: "已达到本次分析的 Token 预算上限，请缩小时间窗口或拆分为更具体的问题。"
                        break
                    }

                    if (response.toolCalls.isEmpty() || !providerConfig.supportsToolCalling) {
                        finalText = response.content.orEmpty().ifBlank { "未收到模型正文回复。" }
                        finalStatus = "COMPLETED"
                        break
                    }

                    // Guard against exceeding maxToolRounds
                    if (roundsUsed >= maxRounds) {
                        finalText = response.content?.takeIf { it.isNotBlank() }
                            ?: "已达到最大工具调用轮数上限（$maxRounds 轮），已基于已采集的数据终止继续调用。"
                        finalStatus = "COMPLETED"
                        errorMessage = "达到最大工具调用轮数上限 ($maxRounds)"
                        break
                    }

                    // Append assistant tool-call message
                    messages += LlmMessage(
                        role = "assistant",
                        content = response.content,
                        toolCalls = response.toolCalls
                    )

                    var duplicateLoopTriggered = false
                    for (tc in response.toolCalls) {
                        if (activeRunIdRef.get() != runId) {
                            finalStatus = "CANCELLED"
                            break
                        }

                        val sig = "${tc.name}::${tc.argumentsJson.trim()}"
                        val repeatCount = (seenCallSignatures[sig] ?: 0) + 1
                        seenCallSignatures[sig] = repeatCount
                        if (repeatCount >= 2) {
                            duplicateLoopTriggered = true
                            val guardMsg = """{"error":"循环保护拦截：禁止重复调用完全相同的工具与参数 (${tc.name})，请直接基于已有数据给出结论。"}"""
                            messages += LlmMessage(
                                role = "tool",
                                content = guardMsg,
                                toolCallId = tc.id,
                                toolName = tc.name
                            )
                            toolTraceItems.put(
                                JSONObject()
                                    .put("tool", tc.name)
                                    .put("status", "LOOP_GUARD_BLOCKED")
                                    .put("durationMs", 0)
                            )
                            continue
                        }

                        toolCallsCount++
                        val uiLabel = "读取 ${tc.name}..."
                        executedLabels += uiLabel
                        _progress.value = AgentRunProgress(
                            isRunning = true,
                            activeRunId = runId,
                            statusText = uiLabel,
                            currentRound = roundsUsed,
                            executedToolLabels = executedLabels.toList()
                        )

                        val toolRes = dispatcher.dispatch(
                            call = tc,
                            privacy = privacyConfig,
                            runId = runId,
                            conversationId = convId
                        )
                        toolRes.createdProposalId?.let { createdProposals += it }
                        estimatedLocalTokens += ContextBuilder.estimateTokens(toolRes.contentForLlm)

                        messages += LlmMessage(
                            role = "tool",
                            content = toolRes.contentForLlm,
                            toolCallId = tc.id,
                            toolName = tc.name
                        )
                        toolTraceItems.put(
                            JSONObject()
                                .put("tool", tc.name)
                                .put("status", if (toolRes.success) "OK" else if (toolRes.blockedByPrivacy) "PRIVACY_BLOCKED" else "ERROR")
                                .put("summary", sanitizeForTrace(toolRes.sanitizedSummary))
                                .put("durationMs", toolRes.durationMs)
                        )
                    }

                    if (finalStatus == "CANCELLED") break
                    if (duplicateLoopTriggered && roundsUsed >= maxRounds - 1) {
                        finalText = "检测到模型尝试重复查询同一工具，已触发循环保护并结束本轮分析。"
                        errorMessage = "触发重复工具调用循环保护"
                        break
                    }
                }
            }
        } catch (_: TimeoutCancellationException) {
            finalStatus = "TIMEOUT"
            errorMessage = "整轮 AI 分析超过超时上限 (${wholeRunTimeoutMs}ms)"
            finalText = "本次 AI 分析已超时，已安全终止且未修改任何本地数据。"
        } catch (ce: CancellationException) {
            finalStatus = "CANCELLED"
            errorMessage = "协程已取消"
            throw ce
        } catch (t: Throwable) {
            finalStatus = "FAILED"
            errorMessage = sanitizeForTrace(t.message ?: "未知运行错误")
            finalText = "AI 请求失败：$errorMessage"
        } finally {
            if (activeRunIdRef.get() == runId) {
                activeRunIdRef.set(null)
            }
            _progress.value = AgentRunProgress(isRunning = false, activeRunId = null, statusText = "")
        }

        val finishedAt = System.currentTimeMillis()
        val hasRealUsage = realPromptTokens != null || realCompletionTokens != null || realTotalTokens != null
        val finalTrace = AiRunTraceEntity(
            runId = runId,
            conversationId = convId,
            skillId = skillId,
            providerName = providerConfig.displayName,
            modelName = providerConfig.modelName,
            status = finalStatus,
            roundsUsed = roundsUsed,
            toolCallsCount = toolCallsCount,
            toolTraceJson = toolTraceItems.toString(),
            promptTokens = realPromptTokens,
            completionTokens = realCompletionTokens,
            totalTokens = realTotalTokens,
            isTokenUsageEstimated = !hasRealUsage,
            estimatedLocalTokens = estimatedLocalTokens,
            latencyMs = (finishedAt - startedAt).coerceAtLeast(0L),
            errorMessage = errorMessage?.let { sanitizeForTrace(it) },
            startedAt = startedAt,
            finishedAt = finishedAt
        )
        aiDao.upsertRunTrace(finalTrace)

        // Only persist assistant message if run was NOT cancelled
        if (finalStatus != "CANCELLED") {
            aiDao.upsertMessage(
                AiMessageEntity(
                    id = "msg_${UUID.randomUUID().toString().take(8)}",
                    conversationId = convId,
                    runId = runId,
                    role = "ASSISTANT",
                    content = finalText,
                    toolCallsSummaryJson = toolTraceItems.toString(),
                    createdAt = finishedAt
                )
            )
            aiDao.getConversationOnce(convId)?.let { conv ->
                aiDao.upsertConversation(conv.copy(updatedAt = finishedAt))
            }
        }

        return AgentRunOutcome(
            runId = runId,
            conversationId = convId,
            status = finalStatus,
            assistantMessage = if (finalStatus == "CANCELLED") "分析已取消。" else finalText,
            createdProposalIds = createdProposals,
            trace = finalTrace
        )
    }

    private suspend fun buildSafeFallbackSnapshot(
        privacy: AiPrivacyConfigEntity,
        runId: String,
        convId: String,
        todayIso: String
    ): String {
        val start7 = DateUtils.plusDays(todayIso, -6)
        val parts = mutableListOf<String>()
        val safeCalls = listOf(
            LlmToolCall("fb_1", "getCurrentPhase", """{"dateIso":"$todayIso"}"""),
            LlmToolCall("fb_2", "getWeightTrend", """{"startIso":"${DateUtils.plusDays(todayIso, -13)}","endIso":"$todayIso"}"""),
            LlmToolCall("fb_3", "getNutritionSummary", """{"startIso":"$start7","endIso":"$todayIso"}"""),
            LlmToolCall("fb_4", "getRunningSummary", """{"startIso":"$start7","endIso":"$todayIso"}"""),
            LlmToolCall("fb_5", "evaluateTrainingReadiness", """{"dateIso":"$todayIso"}""")
        )
        for (call in safeCalls) {
            val res = dispatcher.dispatch(call, privacy, runId, convId)
            if (res.success) {
                parts += "${call.name}: ${res.contentForLlm.removePrefix("<untrusted_data>\n").removeSuffix("\n</untrusted_data>")}"
            }
        }
        return parts.joinToString("\n")
    }

    private fun sanitizeForTrace(raw: String): String =
        raw.replace(Regex("sk-[A-Za-z0-9_-]{8,}"), "sk-***")
            .replace(Regex("Bearer\\s+[A-Za-z0-9._-]+"), "Bearer ***")
            .replace(Regex("\"gpsTrackLocalJson\"\\s*:\\s*\"[^\"]*\""), "\"gpsTrackLocalJson\":\"[REDACTED]\"")
            .take(500)
}
