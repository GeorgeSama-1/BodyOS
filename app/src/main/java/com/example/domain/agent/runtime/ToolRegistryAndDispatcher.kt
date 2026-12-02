package com.example.domain.agent.runtime

import com.example.data.local.entity.AiPrivacyConfigEntity
import com.example.domain.agent.BodyOsAgentTools
import com.example.domain.engine.DateUtils
import com.example.domain.engine.RuleSimulationInput
import com.example.domain.model.FatigueLevel
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.withTimeout
import org.json.JSONArray
import org.json.JSONObject

enum class ToolPrivacyCategory {
    PROFILE,
    TRAINING,
    NUTRITION,
    BODY_METRICS,
    RECOVERY,
    GPS,
    RAW_HEALTH
}

data class RegisteredTool(
    val name: String,
    val description: String,
    val parametersSchemaJson: String,
    val requiredParams: List<String> = emptyList(),
    val privacyCategory: ToolPrivacyCategory,
    val isProposalTool: Boolean = false
)

data class ToolExecutionResult(
    val toolName: String,
    val success: Boolean,
    val contentForLlm: String,
    val sanitizedSummary: String,
    val durationMs: Long,
    val blockedByPrivacy: Boolean = false,
    val createdProposalId: String? = null
)

/**
 * Registers all 29 LLM-callable tools from [BodyOsAgentTools] (strictly EXCLUDING direct write/confirmation tools
 * such as `applyConfirmedSuggestion`), enforces JSON argument validation, privacy allowlist checks,
 * per-tool timeouts, and prompt-injection delimiting (`<untrusted_data>`).
 */
class ToolRegistryAndDispatcher(
    private val tools: BodyOsAgentTools,
    private val perToolTimeoutMs: Long = 10_000L
) {
    val registeredTools: List<RegisteredTool> = listOf(
        // 1..15 Read-only & deterministic read tools (tool #16 applyConfirmedSuggestion is INTENTIONALLY NOT EXPOSED to LLM)
        RegisteredTool(
            name = "getUserProfile",
            description = "读取用户基础身体档案与跑步基准能力（身高、目标、静息/最大心率等）",
            parametersSchemaJson = """{"type":"object","properties":{}}""",
            privacyCategory = ToolPrivacyCategory.PROFILE
        ),
        RegisteredTool(
            name = "getActivePlan",
            description = "读取当前激活的长期训练计划与阶段列表",
            parametersSchemaJson = """{"type":"object","properties":{}}""",
            privacyCategory = ToolPrivacyCategory.TRAINING
        ),
        RegisteredTool(
            name = "getPlanHistory",
            description = "读取历史与当前全部训练计划列表",
            parametersSchemaJson = """{"type":"object","properties":{}}""",
            privacyCategory = ToolPrivacyCategory.TRAINING
        ),
        RegisteredTool(
            name = "getNutritionSummary",
            description = "获取指定日期区间内的饮食热量、蛋白质/碳水/脂肪与达标统计",
            parametersSchemaJson = """{"type":"object","properties":{"startIso":{"type":"string"},"endIso":{"type":"string"}},"required":["startIso","endIso"]}""",
            requiredParams = listOf("startIso", "endIso"),
            privacyCategory = ToolPrivacyCategory.NUTRITION
        ),
        RegisteredTool(
            name = "getNutritionTargets",
            description = "获取指定日期的生效营养目标（自动遵循历史目标不可回溯原则）",
            parametersSchemaJson = """{"type":"object","properties":{"dateIso":{"type":"string"}},"required":["dateIso"]}""",
            requiredParams = listOf("dateIso"),
            privacyCategory = ToolPrivacyCategory.NUTRITION
        ),
        RegisteredTool(
            name = "getBodyMeasurements",
            description = "读取指定日期区间的体重、腰围、体脂等身体指标记录",
            parametersSchemaJson = """{"type":"object","properties":{"startIso":{"type":"string"},"endIso":{"type":"string"}},"required":["startIso","endIso"]}""",
            requiredParams = listOf("startIso", "endIso"),
            privacyCategory = ToolPrivacyCategory.BODY_METRICS
        ),
        RegisteredTool(
            name = "getWeightTrend",
            description = "读取确定性计算的7日移动平均体重趋势与周均变化速率",
            parametersSchemaJson = """{"type":"object","properties":{"startIso":{"type":"string"},"endIso":{"type":"string"}},"required":["startIso","endIso"]}""",
            requiredParams = listOf("startIso", "endIso"),
            privacyCategory = ToolPrivacyCategory.BODY_METRICS
        ),
        RegisteredTool(
            name = "getWorkoutHistory",
            description = "读取指定日期区间的力量训练完成记录",
            parametersSchemaJson = """{"type":"object","properties":{"startIso":{"type":"string"},"endIso":{"type":"string"}},"required":["startIso","endIso"]}""",
            requiredParams = listOf("startIso", "endIso"),
            privacyCategory = ToolPrivacyCategory.TRAINING
        ),
        RegisteredTool(
            name = "getExercisePerformance",
            description = "读取单个力量动作的表现统计（最高重量、估算1RM、平均RIR）",
            parametersSchemaJson = """{"type":"object","properties":{"exerciseId":{"type":"string"}},"required":["exerciseId"]}""",
            requiredParams = listOf("exerciseId"),
            privacyCategory = ToolPrivacyCategory.TRAINING
        ),
        RegisteredTool(
            name = "getRunningSummary",
            description = "读取指定日期区间的总跑量、次数、距离加权配速与平均心率",
            parametersSchemaJson = """{"type":"object","properties":{"startIso":{"type":"string"},"endIso":{"type":"string"}},"required":["startIso","endIso"]}""",
            requiredParams = listOf("startIso", "endIso"),
            privacyCategory = ToolPrivacyCategory.TRAINING
        ),
        RegisteredTool(
            name = "getRecoveryHistory",
            description = "读取指定日期区间的恢复、睡眠、静息心率与疲劳主观日志",
            parametersSchemaJson = """{"type":"object","properties":{"startIso":{"type":"string"},"endIso":{"type":"string"}},"required":["startIso","endIso"]}""",
            requiredParams = listOf("startIso", "endIso"),
            privacyCategory = ToolPrivacyCategory.RECOVERY
        ),
        RegisteredTool(
            name = "getWeeklyReport",
            description = "读取指定周一日期对应的确定性每周复盘报告",
            parametersSchemaJson = """{"type":"object","properties":{"weekStartIso":{"type":"string"}},"required":["weekStartIso"]}""",
            requiredParams = listOf("weekStartIso"),
            privacyCategory = ToolPrivacyCategory.TRAINING
        ),
        RegisteredTool(
            name = "evaluateTrainingReadiness",
            description = "评估指定日期的确定性训练准备度",
            parametersSchemaJson = """{"type":"object","properties":{"dateIso":{"type":"string"}}}""",
            privacyCategory = ToolPrivacyCategory.RECOVERY
        ),
        RegisteredTool(
            name = "generateTrainingSuggestion",
            description = "根据疲劳等级调用只读适应性训练建议",
            parametersSchemaJson = """{"type":"object","properties":{"fatigueLevel":{"type":"string"},"dateIso":{"type":"string"},"hasDiscomfort":{"type":"boolean"}},"required":["fatigueLevel"]}""",
            requiredParams = listOf("fatigueLevel"),
            privacyCategory = ToolPrivacyCategory.TRAINING
        ),
        RegisteredTool(
            name = "getRunningDetails",
            description = "读取单次跑步详情（分段、心率区间、计时拆解；GPS默认严格脱敏禁止访问）",
            parametersSchemaJson = """{"type":"object","properties":{"runId":{"type":"string"},"includeGps":{"type":"boolean"}},"required":["runId"]}""",
            requiredParams = listOf("runId"),
            privacyCategory = ToolPrivacyCategory.TRAINING
        ),
        RegisteredTool(
            name = "getRunningIntensityDistribution",
            description = "读取指定区间跑步心率区间分布、高强度占比与长距离占比",
            parametersSchemaJson = """{"type":"object","properties":{"startIso":{"type":"string"},"endIso":{"type":"string"}},"required":["startIso","endIso"]}""",
            requiredParams = listOf("startIso", "endIso"),
            privacyCategory = ToolPrivacyCategory.TRAINING
        ),
        RegisteredTool(
            name = "getExercisePerformanceTrend",
            description = "读取单个动作的 RIR 分布与同重量最大次数趋势",
            parametersSchemaJson = """{"type":"object","properties":{"exerciseId":{"type":"string"}},"required":["exerciseId"]}""",
            requiredParams = listOf("exerciseId"),
            privacyCategory = ToolPrivacyCategory.TRAINING
        ),
        RegisteredTool(
            name = "getNutritionCompleteness",
            description = "读取指定区间饮食记录完整度统计（完整/部分/未记录/确认0摄入）",
            parametersSchemaJson = """{"type":"object","properties":{"startIso":{"type":"string"},"endIso":{"type":"string"}},"required":["startIso","endIso"]}""",
            requiredParams = listOf("startIso", "endIso"),
            privacyCategory = ToolPrivacyCategory.NUTRITION
        ),
        RegisteredTool(
            name = "getRecoveryTrend",
            description = "读取指定区间的睡眠均值、静息心率均值、疲劳天数与疼痛天数",
            parametersSchemaJson = """{"type":"object","properties":{"startIso":{"type":"string"},"endIso":{"type":"string"}},"required":["startIso","endIso"]}""",
            requiredParams = listOf("startIso", "endIso"),
            privacyCategory = ToolPrivacyCategory.RECOVERY
        ),
        RegisteredTool(
            name = "getTrainingLoad",
            description = "读取独立的跑步 sRPE 负荷、Banister TRIMP 负荷、急慢性跑量比及力量有效组数",
            parametersSchemaJson = """{"type":"object","properties":{"startIso":{"type":"string"},"endIso":{"type":"string"}},"required":["startIso","endIso"]}""",
            requiredParams = listOf("startIso", "endIso"),
            privacyCategory = ToolPrivacyCategory.TRAINING
        ),
        RegisteredTool(
            name = "getCrossModuleAnalysis",
            description = "读取8大跨模块关联分析（含样本量、完整度、Pearson r 与暂无法判断守卫）",
            parametersSchemaJson = """{"type":"object","properties":{"startIso":{"type":"string"},"endIso":{"type":"string"}},"required":["startIso","endIso"]}""",
            requiredParams = listOf("startIso", "endIso"),
            privacyCategory = ToolPrivacyCategory.TRAINING
        ),
        RegisteredTool(
            name = "getImportDataQuality",
            description = "读取多源数据导入统计、待处理冲突数与 Health Connect 同步状态",
            parametersSchemaJson = """{"type":"object","properties":{}}""",
            privacyCategory = ToolPrivacyCategory.TRAINING
        ),
        RegisteredTool(
            name = "getCurrentPhase",
            description = "读取当前激活计划所处阶段与周次",
            parametersSchemaJson = """{"type":"object","properties":{"dateIso":{"type":"string"}}}""",
            privacyCategory = ToolPrivacyCategory.TRAINING
        ),
        RegisteredTool(
            name = "getAdaptiveRules",
            description = "读取已配置的自适应训练规则清单与优先级",
            parametersSchemaJson = """{"type":"object","properties":{}}""",
            privacyCategory = ToolPrivacyCategory.TRAINING
        ),
        RegisteredTool(
            name = "simulateTrainingAdjustment",
            description = "纯只读模拟自适应训练规则输出（不写入数据库）",
            parametersSchemaJson = """{"type":"object","properties":{"sleepHours":{"type":"number"},"todayRunDistanceKm":{"type":"number"},"fatigueLevel":{"type":"string"},"hasPain":{"type":"boolean"},"lastSetRir":{"type":"number"},"plannedWeightKg":{"type":"number"},"plannedSets":{"type":"integer"}}}""",
            privacyCategory = ToolPrivacyCategory.TRAINING
        ),
        // Proposal tools ONLY create PENDING proposals — never mutate business tables
        RegisteredTool(
            name = "proposeTrainingAdjustment",
            description = "生成一条待用户确认的训练调整提案（不直接修改计划）",
            parametersSchemaJson = """{"type":"object","properties":{"title":{"type":"string"},"summary":{"type":"string"},"reason":{"type":"string"},"beforeSummary":{"type":"string"},"afterSummary":{"type":"string"},"riskWarning":{"type":"string"}},"required":["title","summary","reason"]}""",
            requiredParams = listOf("title", "summary", "reason"),
            privacyCategory = ToolPrivacyCategory.TRAINING,
            isProposalTool = true
        ),
        RegisteredTool(
            name = "proposeNutritionAdjustment",
            description = "生成一条待用户确认的未来营养热量/宏量调整提案（不直接修改目标）",
            parametersSchemaJson = """{"type":"object","properties":{"title":{"type":"string"},"reason":{"type":"string"},"currentKcal":{"type":"integer"},"suggestedKcal":{"type":"integer"},"suggestedProteinG":{"type":"integer"},"suggestedCarbsG":{"type":"integer"},"suggestedFatG":{"type":"integer"},"effectiveDateIso":{"type":"string"},"riskWarning":{"type":"string"}},"required":["title","reason","currentKcal","suggestedKcal"]}""",
            requiredParams = listOf("title", "reason", "currentKcal", "suggestedKcal"),
            privacyCategory = ToolPrivacyCategory.NUTRITION,
            isProposalTool = true
        ),
        RegisteredTool(
            name = "proposeScheduleAdjustment",
            description = "生成一条待用户确认的日程调整提案（不直接移动训练日程）",
            parametersSchemaJson = """{"type":"object","properties":{"title":{"type":"string"},"reason":{"type":"string"},"scheduledWorkoutId":{"type":"string"},"fromDateIso":{"type":"string"},"toDateIso":{"type":"string"},"riskWarning":{"type":"string"}},"required":["title","reason","scheduledWorkoutId","fromDateIso","toDateIso"]}""",
            requiredParams = listOf("title", "reason", "scheduledWorkoutId", "fromDateIso", "toDateIso"),
            privacyCategory = ToolPrivacyCategory.TRAINING,
            isProposalTool = true
        )
    )

    private val toolMap = registeredTools.associateBy { it.name }

    fun getToolDefinitions(privacy: AiPrivacyConfigEntity): List<LlmToolDefinition> =
        registeredTools
            .filter { isCategoryAllowed(it.privacyCategory, privacy) }
            .map { LlmToolDefinition(it.name, it.description, it.parametersSchemaJson) }

    fun isCategoryAllowed(category: ToolPrivacyCategory, privacy: AiPrivacyConfigEntity): Boolean = when (category) {
        ToolPrivacyCategory.PROFILE -> privacy.allowProfileSummary
        ToolPrivacyCategory.TRAINING -> privacy.allowTrainingSummary
        ToolPrivacyCategory.NUTRITION -> privacy.allowNutritionSummary
        ToolPrivacyCategory.BODY_METRICS -> privacy.allowBodyMetricsSummary
        ToolPrivacyCategory.RECOVERY -> privacy.allowRecoverySummary
        ToolPrivacyCategory.GPS -> privacy.allowGpsTracks
        ToolPrivacyCategory.RAW_HEALTH -> privacy.allowRawHealthRecords
    }

    suspend fun dispatch(
        call: LlmToolCall,
        privacy: AiPrivacyConfigEntity,
        runId: String,
        conversationId: String?,
        timeoutOverrideMs: Long? = null
    ): ToolExecutionResult {
        val startMs = System.currentTimeMillis()
        // Explicitly reject direct write / confirmation tools even if LLM hallucinates them
        if (call.name == "applyConfirmedSuggestion" || call.name.startsWith("delete") || call.name.startsWith("write") || call.name.startsWith("execute")) {
            return ToolExecutionResult(
                toolName = call.name,
                success = false,
                contentForLlm = """{"error":"安全拦截：AI 无权直接执行数据库写入或伪造用户确认，请使用 propose* 工具生成待确认提案。"}""",
                sanitizedSummary = "已拦截非法写入工具调用 ${call.name}",
                durationMs = System.currentTimeMillis() - startMs
            )
        }

        val spec = toolMap[call.name]
            ?: return ToolExecutionResult(
                toolName = call.name,
                success = false,
                contentForLlm = """{"error":"未知或未注册的工具：${call.name}"}""",
                sanitizedSummary = "未找到工具 ${call.name}",
                durationMs = System.currentTimeMillis() - startMs
            )

        if (!isCategoryAllowed(spec.privacyCategory, privacy)) {
            return ToolExecutionResult(
                toolName = call.name,
                success = false,
                contentForLlm = """{"error":"隐私策略拦截：用户未授权 AI 访问 ${spec.privacyCategory.name} 类数据。"}""",
                sanitizedSummary = "隐私拦截：${call.name} (${spec.privacyCategory.name})",
                durationMs = System.currentTimeMillis() - startMs,
                blockedByPrivacy = true
            )
        }

        val args = runCatching {
            val trimmed = call.argumentsJson.trim().ifEmpty { "{}" }
            JSONObject(trimmed)
        }.getOrElse {
            return ToolExecutionResult(
                toolName = call.name,
                success = false,
                contentForLlm = """{"error":"参数 JSON 格式非法，请检查工具 schema。"}""",
                sanitizedSummary = "参数格式非法：${call.name}",
                durationMs = System.currentTimeMillis() - startMs
            )
        }

        // Validate required parameters & ISO date format where applicable
        for (req in spec.requiredParams) {
            if (!args.has(req) || args.isNull(req) || args.optString(req).isBlank()) {
                return ToolExecutionResult(
                    toolName = call.name,
                    success = false,
                    contentForLlm = """{"error":"参数校验失败：缺少必填参数 '$req'"}""",
                    sanitizedSummary = "缺少必填参数 $req",
                    durationMs = System.currentTimeMillis() - startMs
                )
            }
        }
        for (dateKey in listOf("startIso", "endIso", "dateIso", "weekStartIso", "fromDateIso", "toDateIso", "effectiveDateIso")) {
            if (args.has(dateKey) && !args.isNull(dateKey)) {
                val v = args.optString(dateKey)
                if (v.isNotBlank() && !ISO_DATE_REGEX.matches(v)) {
                    return ToolExecutionResult(
                        toolName = call.name,
                        success = false,
                        contentForLlm = """{"error":"参数校验失败：'$dateKey' 必须为 YYYY-MM-DD 格式"}""",
                        sanitizedSummary = "日期参数格式错误：$dateKey",
                        durationMs = System.currentTimeMillis() - startMs
                    )
                }
            }
        }

        // Explicit GPS access check inside getRunningDetails
        if (call.name == "getRunningDetails" && args.optBoolean("includeGps", false) && !privacy.allowGpsTracks) {
            return ToolExecutionResult(
                toolName = call.name,
                success = false,
                contentForLlm = """{"error":"隐私策略拦截：GPS 轨迹默认仅保存在本地，用户未授权 AI 访问 GPS 坐标。"}""",
                sanitizedSummary = "隐私拦截：禁止访问 GPS 轨迹",
                durationMs = System.currentTimeMillis() - startMs,
                blockedByPrivacy = true
            )
        }

        return try {
            val timeoutMs = timeoutOverrideMs ?: perToolTimeoutMs
            var createdProposalId: String? = null
            val rawPayload = withTimeout(timeoutMs) {
                executeTool(call.name, args, privacy, runId, conversationId) { pid ->
                    createdProposalId = pid
                }
            }
            val elapsed = System.currentTimeMillis() - startMs
            ToolExecutionResult(
                toolName = call.name,
                success = true,
                contentForLlm = wrapUntrustedData(rawPayload),
                sanitizedSummary = if (createdProposalId != null) {
                    "已生成待确认提案 ($createdProposalId)"
                } else {
                    "完成 ${call.name} (${elapsed}ms)"
                },
                durationMs = elapsed,
                createdProposalId = createdProposalId
            )
        } catch (_: TimeoutCancellationException) {
            val elapsed = System.currentTimeMillis() - startMs
            ToolExecutionResult(
                toolName = call.name,
                success = false,
                contentForLlm = """{"error":"工具执行超时 (${timeoutOverrideMs ?: perToolTimeoutMs}ms)"}""",
                sanitizedSummary = "工具超时：${call.name}",
                durationMs = elapsed
            )
        } catch (t: Throwable) {
            val elapsed = System.currentTimeMillis() - startMs
            ToolExecutionResult(
                toolName = call.name,
                success = false,
                contentForLlm = """{"error":"工具执行异常：${t.message?.take(120) ?: "未知错误"}"}""",
                sanitizedSummary = "工具异常：${call.name}",
                durationMs = elapsed
            )
        }
    }

    private suspend fun executeTool(
        name: String,
        args: JSONObject,
        privacy: AiPrivacyConfigEntity,
        runId: String,
        conversationId: String?,
        onProposalCreated: (String) -> Unit
    ): String {
        val today = DateUtils.todayIso()
        return when (name) {
            "getUserProfile" -> {
                val p = tools.getUserProfile()
                if (p == null) "{}" else toJson(
                    mapOf(
                        "gender" to p.gender,
                        "age" to p.age,
                        "heightCm" to p.heightCm,
                        "currentWeightKg" to p.currentWeightKg,
                        "goal" to p.currentGoalSummary,
                        "restingHrBpm" to p.restingHrBpm,
                        "measuredMaxHrBpm" to p.measuredMaxHrBpm,
                        "vo2Max" to p.vo2Max,
                        "estimatedBmrKcal" to p.estimatedBmrKcal
                    )
                )
            }
            "getActivePlan" -> {
                val snap = tools.getActivePlan()
                toJson(
                    mapOf(
                        "program" to snap.program?.let {
                            mapOf(
                                "id" to it.id,
                                "name" to it.name,
                                "goalType" to it.goalType,
                                "status" to it.status,
                                "startDateIso" to it.startDateIso,
                                "endDateIso" to it.endDateIso,
                                "plannedWeeks" to it.plannedWeeks,
                                "isIndefinite" to it.isIndefinite
                            )
                        },
                        "phases" to snap.phases.map {
                            mapOf(
                                "id" to it.id,
                                "name" to it.name,
                                "phaseType" to it.phaseType,
                                "startWeek" to it.startWeek,
                                "endWeek" to it.endWeek,
                                "targetCaloriesKcal" to it.targetCaloriesKcal,
                                "isDeload" to it.isDeload,
                                "isCanceled" to it.isCanceled
                            )
                        }
                    )
                )
            }
            "getPlanHistory" -> toJson(
                tools.getPlanHistory().map {
                    mapOf("id" to it.id, "name" to it.name, "goalType" to it.goalType, "status" to it.status, "startDateIso" to it.startDateIso)
                }
            )
            "getNutritionSummary" -> {
                val s = tools.getNutritionSummary(args.getString("startIso"), args.getString("endIso"))
                toJson(
                    mapOf(
                        "avgDailyCalories" to s.avgDailyCalories,
                        "avgDailyProteinG" to s.avgDailyProteinG,
                        "avgDailyCarbsG" to s.avgDailyCarbsG,
                        "avgDailyFatG" to s.avgDailyFatG,
                        "avgCalorieDiffFromTarget" to s.avgCalorieDiffFromTarget,
                        "completeLoggedDays" to s.completeLoggedDays,
                        "partialLoggedDays" to s.partialLoggedDays,
                        "unloggedDays" to s.unloggedDays,
                        "confirmedZeroDays" to s.confirmedZeroDays,
                        "trainingDayAvgKcal" to s.trainingDayAvgKcal,
                        "restDayAvgKcal" to s.restDayAvgKcal
                    )
                )
            }
            "getNutritionTargets" -> {
                val t = tools.getNutritionTargets(args.getString("dateIso"), today)
                toJson(
                    mapOf(
                        "dateIso" to t.dateIso,
                        "targetCaloriesKcal" to t.targetCaloriesKcal,
                        "targetProteinG" to t.targetProteinG,
                        "targetCarbsG" to t.targetCarbsG,
                        "targetFatG" to t.targetFatG,
                        "trainingDayType" to t.trainingDayType.name,
                        "isLockedHistory" to t.isLockedHistory
                    )
                )
            }
            "getBodyMeasurements" -> toJson(
                tools.getBodyMeasurements(args.getString("startIso"), args.getString("endIso")).map {
                    mapOf(
                        "dateIso" to it.dateIso,
                        "weightKg" to it.weightKg,
                        "waistCm" to it.waistCm,
                        "bodyFatPct" to it.bodyFatPct,
                        "sleepHours" to it.sleepHours,
                        "restingHrBpm" to it.restingHrBpm,
                        "dailySteps" to it.dailySteps,
                        "notes" to it.notes
                    )
                }
            )
            "getWeightTrend" -> {
                val wt = tools.getWeightTrend(args.getString("startIso"), args.getString("endIso"))
                toJson(
                    mapOf(
                        "latestWeightKg" to wt.latestWeightKg,
                        "movingAvg7dLatestKg" to wt.movingAvg7dLatestKg,
                        "movingAvg7dDeltaKg" to wt.movingAvg7dDeltaKg,
                        "weeklyChangeRateKg" to wt.weeklyChangeRateKg,
                        "delta14dKg" to wt.delta14dKg,
                        "delta30dKg" to wt.delta30dKg,
                        "waistDeltaCm" to wt.waistDeltaCm,
                        "trendPointCount" to wt.trendPoints.size
                    )
                )
            }
            "getWorkoutHistory" -> toJson(
                tools.getWorkoutHistory(args.getString("startIso"), args.getString("endIso")).map {
                    mapOf(
                        "id" to it.id,
                        "dateIso" to it.dateIso,
                        "title" to it.title,
                        "status" to it.status,
                        "fatigueLevel" to it.fatigueLevel,
                        "completionTag" to it.completionTag,
                        "durationSec" to it.durationSec,
                        "notes" to it.notes
                    )
                }
            )
            "getExercisePerformance" -> {
                val perf = tools.getExercisePerformance(args.getString("exerciseId"))
                if (perf == null) """{"error":"未找到动作"}""" else toJson(
                    mapOf(
                        "exerciseId" to perf.exerciseId,
                        "exerciseName" to perf.exerciseName,
                        "weightMeasureType" to perf.weightMeasureType,
                        "maxWeightKg" to perf.maxWeightKg,
                        "bestEstimated1RmKg" to perf.bestEstimated1RmKg,
                        "avgRir" to perf.avgRir,
                        "totalWorkingSets" to perf.totalWorkingSets
                    )
                )
            }
            "getRunningSummary" -> {
                val r = tools.getRunningSummary(args.getString("startIso"), args.getString("endIso"))
                toJson(
                    mapOf(
                        "totalDistanceKm" to r.totalDistanceKm,
                        "totalRuns" to r.totalRuns,
                        "totalDurationSec" to r.totalDurationSec,
                        "distanceWeightedAvgPaceSecPerKm" to r.distanceWeightedAvgPaceSecPerKm,
                        "avgHrBpm" to r.avgHrBpm
                    )
                )
            }
            "getRecoveryHistory" -> toJson(
                tools.getRecoveryHistory(args.getString("startIso"), args.getString("endIso")).map {
                    mapOf(
                        "dateIso" to it.dateIso,
                        "fatigueLevel" to it.fatigueLevel,
                        "sleepHours" to it.sleepHours,
                        "restingHrBpm" to it.restingHrBpm,
                        "muscleSoreness" to it.muscleSoreness,
                        "discomfortOrPain" to it.discomfortOrPain,
                        "notes" to it.notes
                    )
                }
            )
            "getWeeklyReport" -> {
                val rep = tools.getWeeklyReport(args.getString("weekStartIso"), generateIfMissing = true)
                if (rep == null) """{"error":"无法生成该周周报"}""" else toJson(
                    mapOf(
                        "weekStartIso" to rep.weekStartIso,
                        "weekEndIso" to rep.weekEndIso,
                        "avgWeightKg" to rep.avgWeightKg,
                        "weightDeltaKg" to rep.weightDeltaKg,
                        "totalRunKm" to rep.totalRunKm,
                        "runCount" to rep.runCount,
                        "strengthCount" to rep.strengthCount,
                        "strengthWorkingSets" to rep.strengthWorkingSets,
                        "avgDailyCalories" to rep.avgDailyCalories,
                        "avgDailyProteinG" to rep.avgDailyProteinG,
                        "completeFoodDays" to rep.completeFoodDays,
                        "summaryJson" to rep.summaryJson
                    )
                )
            }
            "evaluateTrainingReadiness" -> {
                val dateIso = args.optString("dateIso").ifBlank { today }
                val rd = tools.evaluateTrainingReadiness(dateIso)
                toJson(
                    mapOf(
                        "dateIso" to rd.dateIso,
                        "fatigueLevel" to rd.fatigueLevel.name,
                        "sleepHours" to rd.sleepHours,
                        "restingHrBpm" to rd.restingHrBpm,
                        "baselineRestingHrBpm" to rd.baselineRestingHrBpm,
                        "ranEarlierToday" to rd.ranEarlierToday,
                        "isReadyForHighIntensity" to rd.isReadyForHighIntensity,
                        "summary" to rd.summary
                    )
                )
            }
            "generateTrainingSuggestion" -> {
                val fl = runCatching { FatigueLevel.valueOf(args.getString("fatigueLevel").uppercase()) }
                    .getOrDefault(FatigueLevel.GOOD)
                val dateIso = args.optString("dateIso").ifBlank { today }
                val discomfort = args.optBoolean("hasDiscomfort", false)
                val rec = tools.generateTrainingSuggestion(fl, dateIso, discomfort)
                toJson(
                    mapOf<String, Any?>(
                        "title" to rec.title,
                        "rationale" to rec.rationale,
                        "isRestSuggested" to rec.isRestSuggested,
                        "generalWeightScale" to rec.generalWeightScale,
                        "generalSetScale" to rec.generalSetScale,
                        "recoveryWarning" to rec.recoveryWarning
                    )
                )
            }
            "getRunningDetails" -> {
                val allowGps = args.optBoolean("includeGps", false) && privacy.allowGpsTracks
                toJson(tools.getRunningDetails(args.getString("runId"), allowGps = allowGps))
            }
            "getRunningIntensityDistribution" -> toJson(
                tools.getRunningIntensityDistribution(args.getString("startIso"), args.getString("endIso"))
            )
            "getExercisePerformanceTrend" -> toJson(
                tools.getExercisePerformanceTrend(args.getString("exerciseId"))
            )
            "getNutritionCompleteness" -> toJson(
                tools.getNutritionCompleteness(args.getString("startIso"), args.getString("endIso"))
            )
            "getRecoveryTrend" -> toJson(
                tools.getRecoveryTrend(args.getString("startIso"), args.getString("endIso"))
            )
            "getTrainingLoad" -> toJson(
                tools.getTrainingLoad(args.getString("startIso"), args.getString("endIso"))
            )
            "getCrossModuleAnalysis" -> toJson(
                tools.getCrossModuleAnalysis(args.getString("startIso"), args.getString("endIso"))
            )
            "getImportDataQuality" -> toJson(tools.getImportDataQuality())
            "getCurrentPhase" -> toJson(
                tools.getCurrentPhase(args.optString("dateIso").ifBlank { today })
            )
            "getAdaptiveRules" -> toJson(tools.getAdaptiveRules())
            "simulateTrainingAdjustment" -> {
                val fl = runCatching { FatigueLevel.valueOf(args.optString("fatigueLevel").ifBlank { "GOOD" }.uppercase()) }
                    .getOrDefault(FatigueLevel.GOOD)
                val simInput = RuleSimulationInput(
                    sleepHours = args.optDoubleOrNull("sleepHours"),
                    todayRunKm = args.optDoubleOrNull("todayRunDistanceKm") ?: 0.0,
                    fatigueLevel = fl,
                    hasPain = args.optBoolean("hasPain", false),
                    lastSetRir = args.optDoubleOrNull("lastSetRir"),
                    baseWeightKg = args.optDoubleOrNull("plannedWeightKg") ?: 70.0,
                    baseSets = args.optInt("plannedSets", 3)
                )
                val res = tools.simulateTrainingAdjustment(simInput)
                toJson(
                    mapOf(
                        "originalWeightKg" to res.beforePlan.weightKg,
                        "adjustedWeightKg" to res.afterPlan.weightKg,
                        "originalSets" to res.beforePlan.sets,
                        "adjustedSets" to res.afterPlan.sets,
                        "targetRir" to res.afterPlan.targetRir,
                        "progressionBlocked" to res.afterPlan.progressionBlocked,
                        "matchedRules" to res.matchedRules.map { "${it.ruleName}(${it.priorityTier})" },
                        "conflictNotes" to res.conflictNotes,
                        "summary" to res.summaryExplanation
                    )
                )
            }
            "proposeTrainingAdjustment" -> {
                val prop = tools.proposeTrainingAdjustment(
                    runId = runId,
                    conversationId = conversationId,
                    title = args.getString("title"),
                    summary = args.getString("summary"),
                    reason = args.getString("reason"),
                    beforeSummary = args.optString("beforeSummary", "当前计划"),
                    afterSummary = args.optString("afterSummary", args.getString("summary")),
                    riskWarning = args.optString("riskWarning", "")
                )
                onProposalCreated(prop.id)
                toJson(
                    mapOf(
                        "proposalId" to prop.id,
                        "status" to prop.status,
                        "message" to "已创建待用户确认的训练调整提案，不会自动写入数据库。"
                    )
                )
            }
            "proposeNutritionAdjustment" -> {
                val prop = tools.proposeNutritionAdjustment(
                    runId = runId,
                    conversationId = conversationId,
                    title = args.getString("title"),
                    reason = args.getString("reason"),
                    currentKcal = args.getInt("currentKcal"),
                    suggestedKcal = args.getInt("suggestedKcal"),
                    suggestedProteinG = args.optIntOrNull("suggestedProteinG"),
                    suggestedCarbsG = args.optIntOrNull("suggestedCarbsG"),
                    suggestedFatG = args.optIntOrNull("suggestedFatG"),
                    effectiveDateIso = args.optString("effectiveDateIso").ifBlank { today },
                    riskWarning = args.optString("riskWarning", "")
                )
                onProposalCreated(prop.id)
                toJson(
                    mapOf(
                        "proposalId" to prop.id,
                        "status" to prop.status,
                        "message" to "已创建待用户确认的未来营养调整提案，需用户在界面点击确认后生效。"
                    )
                )
            }
            "proposeScheduleAdjustment" -> {
                val prop = tools.proposeScheduleAdjustment(
                    runId = runId,
                    conversationId = conversationId,
                    title = args.getString("title"),
                    reason = args.getString("reason"),
                    scheduledWorkoutId = args.getString("scheduledWorkoutId"),
                    fromDateIso = args.getString("fromDateIso"),
                    toDateIso = args.getString("toDateIso"),
                    riskWarning = args.optString("riskWarning", "")
                )
                onProposalCreated(prop.id)
                toJson(
                    mapOf(
                        "proposalId" to prop.id,
                        "status" to prop.status,
                        "message" to "已创建待用户确认的日程调整提案，需用户确认后生效。"
                    )
                )
            }
            else -> """{"error":"未实现的工具：$name"}"""
        }
    }

    /**
     * Wraps tool results (which may contain untrusted user notes or external file metadata)
     * in explicit non-instruction delimiters to harden against prompt injection.
     */
    internal fun wrapUntrustedData(jsonPayload: String): String =
        "<untrusted_data>\n$jsonPayload\n</untrusted_data>"

    private fun JSONObject.optDoubleOrNull(key: String): Double? =
        if (has(key) && !isNull(key)) runCatching { getDouble(key) }.getOrNull() else null

    private fun JSONObject.optIntOrNull(key: String): Int? =
        if (has(key) && !isNull(key)) runCatching { getInt(key) }.getOrNull() else null

    private fun toJson(value: Any?): String = when (value) {
        null -> "null"
        is Map<*, *> -> {
            val obj = JSONObject()
            value.forEach { (k, v) ->
                if (k != null) obj.put(k.toString(), toJsonElement(v))
            }
            obj.toString()
        }
        is List<*> -> {
            val arr = JSONArray()
            value.forEach { arr.put(toJsonElement(it)) }
            arr.toString()
        }
        else -> value.toString()
    }

    private fun toJsonElement(v: Any?): Any = when (v) {
        null -> JSONObject.NULL
        is Number, is Boolean, is String -> v
        is Map<*, *> -> {
            val obj = JSONObject()
            v.forEach { (k, inner) -> if (k != null) obj.put(k.toString(), toJsonElement(inner)) }
            obj
        }
        is Iterable<*> -> {
            val arr = JSONArray()
            v.forEach { arr.put(toJsonElement(it)) }
            arr
        }
        else -> v.toString()
    }

    companion object {
        private val ISO_DATE_REGEX = Regex("^\\d{4}-\\d{2}-\\d{2}$")
    }
}
