package com.example.domain.agent.runtime

import androidx.room.withTransaction
import com.example.data.local.BodyOsDatabase
import com.example.data.local.entity.AdjustmentSuggestionEntity
import com.example.data.local.entity.AiSuggestionProposalEntity
import com.example.data.local.entity.PlanRevisionEntity
import com.example.data.repository.MetricsRepository
import com.example.domain.engine.DateUtils
import com.example.domain.engine.PlanEngine
import org.json.JSONObject
import java.util.UUID

data class ProposalExecutionResult(
    val success: Boolean,
    val proposalId: String,
    val finalStatus: String,
    val message: String,
    val appliedRevisionId: String? = null
)

data class ProposalEditOverrides(
    val suggestedKcal: Int? = null,
    val suggestedProteinG: Int? = null,
    val suggestedCarbsG: Int? = null,
    val suggestedFatG: Int? = null,
    val targetDateIso: String? = null,
    val note: String? = null
)

/**
 * Deterministic, version-checked, idempotent Proposal Approval Manager.
 * Guarantees:
 * 1. Execution ONLY proceeds when `confirmFromUi == true` (never callable by LLM).
 * 2. Already decided proposals cannot be executed twice (idempotency guard).
 * 3. `targetEntityVersion` is verified against current DB state to prevent stale overwrites.
 * 4. Business mutations route exclusively through deterministic domain services ([MetricsRepository], [PlanEngine]).
 * 5. Historical nutrition targets and completed workout logs are NEVER overwritten.
 */
class ApprovalManager(
    private val database: BodyOsDatabase,
    private val metricsRepository: MetricsRepository,
    private val planEngine: PlanEngine
) {

    suspend fun approveProposal(
        proposalId: String,
        confirmFromUi: Boolean,
        overrides: ProposalEditOverrides? = null,
        todayIso: String = DateUtils.todayIso()
    ): ProposalExecutionResult {
        if (!confirmFromUi) {
            return ProposalExecutionResult(
                success = false,
                proposalId = proposalId,
                finalStatus = "PENDING",
                message = "安全拦截：必须通过界面显式用户确认才可执行提案。"
            )
        }

        val proposal = database.aiAgentDao().getProposalByIdOnce(proposalId)
            ?: return ProposalExecutionResult(
                success = false,
                proposalId = proposalId,
                finalStatus = "NOT_FOUND",
                message = "未找到提案 $proposalId"
            )

        // Idempotency guard: only PENDING or DEFERRED proposals can be executed
        if (proposal.status != "PENDING" && proposal.status != "DEFERRED") {
            return ProposalExecutionResult(
                success = false,
                proposalId = proposalId,
                finalStatus = proposal.status,
                message = "提案已处理（当前状态：${proposal.status}），已拦截重复执行。"
            )
        }

        val payload = runCatching { JSONObject(proposal.payloadJson) }.getOrElse { JSONObject() }

        return when (proposal.proposalType) {
            "NUTRITION_ADJUSTMENT" -> executeNutritionProposal(proposal, payload, overrides, todayIso)
            "SCHEDULE_ADJUSTMENT" -> executeScheduleProposal(proposal, payload, overrides, todayIso)
            "TRAINING_ADJUSTMENT" -> executeTrainingProposal(proposal, payload, overrides, todayIso)
            else -> ProposalExecutionResult(
                success = false,
                proposalId = proposalId,
                finalStatus = proposal.status,
                message = "不支持的提案类型：${proposal.proposalType}"
            )
        }
    }

    suspend fun rejectProposal(proposalId: String): ProposalExecutionResult {
        val proposal = database.aiAgentDao().getProposalByIdOnce(proposalId)
            ?: return ProposalExecutionResult(false, proposalId, "NOT_FOUND", "未找到提案")
        if (proposal.status != "PENDING" && proposal.status != "DEFERRED") {
            return ProposalExecutionResult(false, proposalId, proposal.status, "提案已处于终态：${proposal.status}")
        }
        database.aiAgentDao().upsertProposal(
            proposal.copy(status = "REJECTED", decidedAt = System.currentTimeMillis())
        )
        return ProposalExecutionResult(true, proposalId, "REJECTED", "已拒绝该建议，原有计划与目标未作任何变更。")
    }

    suspend fun deferProposal(proposalId: String): ProposalExecutionResult {
        val proposal = database.aiAgentDao().getProposalByIdOnce(proposalId)
            ?: return ProposalExecutionResult(false, proposalId, "NOT_FOUND", "未找到提案")
        if (proposal.status != "PENDING") {
            return ProposalExecutionResult(false, proposalId, proposal.status, "仅待确认提案可延后处理。")
        }
        database.aiAgentDao().upsertProposal(
            proposal.copy(status = "DEFERRED", decidedAt = System.currentTimeMillis())
        )
        return ProposalExecutionResult(true, proposalId, "DEFERRED", "已延后处理该建议，稍后可再次查看确认。")
    }

    private suspend fun executeNutritionProposal(
        proposal: AiSuggestionProposalEntity,
        payload: JSONObject,
        overrides: ProposalEditOverrides?,
        todayIso: String
    ): ProposalExecutionResult {
        // Stale version check against current nutrition rules
        val currentVersion = database.nutritionDao().getAllTargetRules().maxOfOrNull { it.updatedAt } ?: 0L
        if (proposal.targetEntityVersion > 0L && currentVersion > proposal.targetEntityVersion) {
            return ProposalExecutionResult(
                success = false,
                proposalId = proposal.id,
                finalStatus = proposal.status,
                message = "冲突拦截：你的营养目标在提案生成后已被修改（版本已过期），请重新生成建议。"
            )
        }

        val currentKcal = payload.optInt("currentKcal", 2500)
        val rawSuggestedKcal = payload.optInt("suggestedKcal", currentKcal)
        val finalKcal = overrides?.suggestedKcal ?: rawSuggestedKcal
        val proteinG = overrides?.suggestedProteinG ?: payload.optIntOrNull("proteinG")
        val carbsG = overrides?.suggestedCarbsG ?: payload.optIntOrNull("carbsG")
        val fatG = overrides?.suggestedFatG ?: payload.optIntOrNull("fatG")
        val effectiveDate = payload.optString("effectiveDateIso").ifBlank { todayIso }
        val isModified = overrides != null && (
            (overrides.suggestedKcal != null && overrides.suggestedKcal != rawSuggestedKcal) ||
                overrides.suggestedProteinG != null ||
                overrides.suggestedCarbsG != null ||
                overrides.suggestedFatG != null
            )

        val bridgeSuggestionId = "aisug_${proposal.id}"
        val bridgeSuggestion = AdjustmentSuggestionEntity(
            id = bridgeSuggestionId,
            ruleId = "ai_proposal_${proposal.id}",
            generatedDateIso = todayIso,
            effectiveDateIso = effectiveDate,
            triggerCondition = proposal.title,
            dataUsedSummary = proposal.summary,
            reason = proposal.reason,
            currentValueKcal = currentKcal,
            suggestedValueKcal = finalKcal,
            suggestedDeltaKcal = finalKcal - currentKcal,
            status = "PENDING",
            isInsufficientData = false,
            suggestionType = "AI_NUTRITION_PROPOSAL",
            suggestedProteinG = proteinG,
            suggestedCarbsG = carbsG,
            suggestedFatG = fatG
        )
        database.bodyRecoveryDao().upsertSuggestion(bridgeSuggestion)

        metricsRepository.decideSuggestion(
            suggestion = bridgeSuggestion,
            accept = true,
            customKcalOverride = finalKcal,
            customProteinG = proteinG,
            customCarbsG = carbsG,
            customFatG = fatG,
            todayIso = effectiveDate
        )

        val finalStatus = if (isModified) "ACCEPTED_MODIFIED" else "ACCEPTED"
        database.aiAgentDao().upsertProposal(
            proposal.copy(
                status = finalStatus,
                appliedRevisionId = bridgeSuggestionId,
                decidedAt = System.currentTimeMillis()
            )
        )
        return ProposalExecutionResult(
            success = true,
            proposalId = proposal.id,
            finalStatus = finalStatus,
            message = "已按确认结果更新自 $effectiveDate 起生效的营养目标（$currentKcal → $finalKcal kcal），历史记录保持不变。",
            appliedRevisionId = bridgeSuggestionId
        )
    }

    private suspend fun executeScheduleProposal(
        proposal: AiSuggestionProposalEntity,
        payload: JSONObject,
        overrides: ProposalEditOverrides?,
        todayIso: String
    ): ProposalExecutionResult {
        val workoutId = payload.optString("scheduledWorkoutId")
        val rawToDate = payload.optString("toDateIso")
        val targetDate = overrides?.targetDateIso?.takeIf { it.isNotBlank() } ?: rawToDate
        if (workoutId.isBlank() || targetDate.isBlank()) {
            return ProposalExecutionResult(false, proposal.id, proposal.status, "日程提案缺少目标训练或日期信息。")
        }

        val currentWorkout = database.planDao().getAllScheduledWorkouts().firstOrNull { it.id == workoutId }
            ?: return ProposalExecutionResult(false, proposal.id, proposal.status, "目标日程已不存在，无法执行调整。")

        if (proposal.targetEntityVersion > 0L && currentWorkout.updatedAt > proposal.targetEntityVersion) {
            return ProposalExecutionResult(
                success = false,
                proposalId = proposal.id,
                finalStatus = proposal.status,
                message = "冲突拦截：该日程在提案生成后已被修改（版本过期），已拒绝覆盖。"
            )
        }

        val moved = planEngine.moveScheduledWorkout(workoutId, targetDate)
            ?: return ProposalExecutionResult(false, proposal.id, proposal.status, "日程移动失败。")

        val isModified = overrides?.targetDateIso != null && overrides.targetDateIso != rawToDate
        val finalStatus = if (isModified) "ACCEPTED_MODIFIED" else "ACCEPTED"
        val revId = "rev_ai_${UUID.randomUUID().toString().take(8)}"
        database.withTransaction {
            database.planDao().insertRevision(
                PlanRevisionEntity(
                    id = revId,
                    programId = moved.programId,
                    actionType = "AI_CONFIRMED_MOVE_WORKOUT",
                    summary = "用户确认 AI 建议：将「${moved.title}」移动至 $targetDate",
                    effectiveDateIso = todayIso
                )
            )
            database.aiAgentDao().upsertProposal(
                proposal.copy(
                    status = finalStatus,
                    appliedRevisionId = revId,
                    decidedAt = System.currentTimeMillis()
                )
            )
        }
        return ProposalExecutionResult(
            success = true,
            proposalId = proposal.id,
            finalStatus = finalStatus,
            message = "已将「${moved.title}」移动至 $targetDate。",
            appliedRevisionId = revId
        )
    }

    private suspend fun executeTrainingProposal(
        proposal: AiSuggestionProposalEntity,
        @Suppress("UNUSED_PARAMETER") payload: JSONObject,
        overrides: ProposalEditOverrides?,
        todayIso: String
    ): ProposalExecutionResult {
        val activeProgram = database.planDao().getActiveProgramOnce()
        if (proposal.targetEntityVersion > 0L && activeProgram != null && activeProgram.updatedAt > proposal.targetEntityVersion) {
            return ProposalExecutionResult(
                success = false,
                proposalId = proposal.id,
                finalStatus = proposal.status,
                message = "冲突拦截：当前计划在提案生成后已被修改（版本已过期），请重新生成建议。"
            )
        }

        val isModified = !overrides?.note.isNullOrBlank()
        val finalStatus = if (isModified) "ACCEPTED_MODIFIED" else "ACCEPTED"
        val revId = "rev_ai_${UUID.randomUUID().toString().take(8)}"
        val summaryNote = buildString {
            append("用户确认 AI 训练调整建议：${proposal.title} — ${proposal.summary}")
            if (!overrides?.note.isNullOrBlank()) append("（用户补充：${overrides?.note}）")
        }

        database.withTransaction {
            database.planDao().insertRevision(
                PlanRevisionEntity(
                    id = revId,
                    programId = activeProgram?.id,
                    actionType = "AI_CONFIRMED_TRAINING_ADJUST",
                    summary = summaryNote,
                    effectiveDateIso = todayIso
                )
            )
            database.aiAgentDao().upsertProposal(
                proposal.copy(
                    status = finalStatus,
                    appliedRevisionId = revId,
                    decidedAt = System.currentTimeMillis()
                )
            )
        }
        return ProposalExecutionResult(
            success = true,
            proposalId = proposal.id,
            finalStatus = finalStatus,
            message = "已记录确认的训练调整修订（历史训练记录保持不变）。",
            appliedRevisionId = revId
        )
    }

    private fun JSONObject.optIntOrNull(key: String): Int? =
        if (has(key) && !isNull(key)) runCatching { getInt(key) }.getOrNull() else null
}
