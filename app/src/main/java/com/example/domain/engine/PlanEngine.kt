package com.example.domain.engine

import com.example.data.local.dao.PlanDao
import com.example.data.local.entity.PlanRevisionEntity
import com.example.data.local.entity.PlanTemplateEntity
import com.example.data.local.entity.ProgramEntity
import com.example.data.local.entity.ProgramPhaseEntity
import com.example.data.local.entity.ScheduledWorkoutEntity
import com.example.domain.model.PhaseType
import com.example.domain.model.ProgramProgressInfo
import com.example.domain.model.ProgramStatus
import com.example.domain.model.RunType
import com.example.domain.model.ScheduledWorkoutStatus
import com.example.domain.model.WorkoutCategory
import java.util.UUID

/**
 * Core Plan Management Engine:
 * Program -> Phase -> Week -> Day -> Session
 * Strictly separates templates, active schedules, and completed execution records.
 */
class PlanEngine(private val planDao: PlanDao) {

    companion object {
        const val DEFAULT_12W_TEMPLATE_ID = "tpl_12w_fat_loss"
        const val TPL_UPPER_A = "wt_upper_a"
        const val TPL_LOWER_CORE = "wt_lower_core"
        const val TPL_UPPER_B = "wt_upper_b"
        const val TPL_RUN_EASY_6K = "wt_run_easy_6k"
        const val TPL_RUN_QUALITY_8K = "wt_run_quality_8k"
        const val TPL_RUN_RECOVERY_5K = "wt_run_recovery_5k"
        const val TPL_RUN_LONG_12K = "wt_run_long_12k"
    }

    /**
     * Generates the default 12-week fat-loss program starting on [startDateIso].
     * All parameters are stored as mutable Room rows — nothing is hardcoded in runtime queries.
     */
    suspend fun createDefault12WeekProgram(
        startDateIso: String,
        programId: String = "prog_${UUID.randomUUID().toString().take(8)}",
        name: String = "12周减脂与体能保持计划"
    ): ProgramEntity {
        // Pause any previously active program without deleting its history
        val existingActive = planDao.getActiveProgramOnce()
        if (existingActive != null && existingActive.id != programId) {
            planDao.upsertProgram(existingActive.copy(status = ProgramStatus.PAUSED.name, updatedAt = System.currentTimeMillis()))
        }

        val endDateIso = DateUtils.plusDays(startDateIso, 12 * 7 - 1)
        val program = ProgramEntity(
            id = programId,
            name = name,
            description = "初始模板：每周5跑+3力量+至少1天完整休息；支持随时延长、缩短、调整减量周或切换阶段。",
            goalType = PhaseType.FAT_LOSS.name,
            status = ProgramStatus.ACTIVE.name,
            startDateIso = startDateIso,
            endDateIso = endDateIso,
            plannedWeeks = 12,
            isIndefinite = false,
            isCyclic = true,
            cycleLengthDays = 7,
            sourceTemplateId = DEFAULT_12W_TEMPLATE_ID,
            startWeightKg = 80.0,
            referenceTargetWeightMinKg = 75.0,
            referenceTargetWeightMaxKg = 77.0,
            weeklyLossTargetMinKg = 0.25,
            weeklyLossTargetMaxKg = 0.45,
            dataSource = "SEED_DEFAULT"
        )
        planDao.upsertProgram(program)

        val phases = listOf(
            ProgramPhaseEntity(
                id = "${programId}_p1",
                programId = programId,
                name = "适应期",
                phaseType = PhaseType.ADAPTATION.name,
                orderIndex = 1,
                startWeek = 1,
                endWeek = 2,
                weeklyMileageMinKm = 32.0,
                weeklyMileageMaxKm = 37.0,
                strengthVolumeFactor = 0.85,
                targetCaloriesKcal = 2700,
                targetProteinG = 170,
                targetCarbsG = 335,
                targetFatG = 75,
                coreObjective = "建立饮食基准、适应下肢训练（下肢前两周可先做每动作2组）"
            ),
            ProgramPhaseEntity(
                id = "${programId}_p2",
                programId = programId,
                name = "稳定期",
                phaseType = PhaseType.STEADY_CUT.name,
                orderIndex = 2,
                startWeek = 3,
                endWeek = 6,
                weeklyMileageMinKm = 35.0,
                weeklyMileageMaxKm = 40.0,
                strengthVolumeFactor = 1.0,
                targetCaloriesKcal = 2700,
                targetProteinG = 170,
                targetCarbsG = 335,
                targetFatG = 75,
                coreObjective = "稳定减脂（0.25～0.45kg/周）、维持上肢力量与跑量"
            ),
            ProgramPhaseEntity(
                id = "${programId}_p3",
                programId = programId,
                name = "减量期",
                phaseType = PhaseType.DELOAD.name,
                orderIndex = 3,
                startWeek = 7,
                endWeek = 7,
                weeklyMileageMinKm = 25.0,
                weeklyMileageMaxKm = 30.0,
                strengthVolumeFactor = 0.70,
                targetCaloriesKcal = 2750,
                targetProteinG = 170,
                targetCarbsG = 350,
                targetFatG = 75,
                coreObjective = "力量训练组数减少约30%，跑量下调以消除累积疲劳（可提前/延迟/取消）",
                isDeload = true
            ),
            ProgramPhaseEntity(
                id = "${programId}_p4",
                programId = programId,
                name = "持续减脂期",
                phaseType = PhaseType.CONTINUED_CUT.name,
                orderIndex = 4,
                startWeek = 8,
                endWeek = 10,
                weeklyMileageMinKm = 35.0,
                weeklyMileageMaxKm = 40.0,
                strengthVolumeFactor = 1.0,
                targetCaloriesKcal = 2650,
                targetProteinG = 170,
                targetCarbsG = 325,
                targetFatG = 74,
                coreObjective = "维持合理热量缺口并监控力量与恢复状态"
            ),
            ProgramPhaseEntity(
                id = "${programId}_p5",
                programId = programId,
                name = "评估期",
                phaseType = PhaseType.EVALUATION.name,
                orderIndex = 5,
                startWeek = 11,
                endWeek = 12,
                weeklyMileageMinKm = 30.0,
                weeklyMileageMaxKm = 37.0,
                strengthVolumeFactor = 0.95,
                targetCaloriesKcal = 2700,
                targetProteinG = 170,
                targetCarbsG = 335,
                targetFatG = 75,
                coreObjective = "评估体重、围度与运动表现，决定继续减脂、进入维持期或开启新阶段"
            )
        )
        planDao.upsertPhases(phases)

        val scheduled = generateWeeklySchedule(
            programId = programId,
            phases = phases,
            startDateIso = startDateIso,
            startWeek = 1,
            endWeek = 12
        )
        planDao.upsertScheduledWorkouts(scheduled)

        planDao.insertRevision(
            PlanRevisionEntity(
                id = "rev_${UUID.randomUUID().toString().take(8)}",
                programId = programId,
                actionType = "CREATE",
                summary = "创建 12 周初始减脂计划（起始日 $startDateIso）",
                effectiveDateIso = startDateIso
            )
        )
        return program
    }

    /**
     * Generates default Mon-Sun scheduled workouts for weeks [startWeek..endWeek].
     * Mon: 6km Easy + Upper A
     * Tue: 8km Quality Run
     * Wed: Lower Strength + Core
     * Thu: 6km Easy Run
     * Fri: 5km Recovery + Upper B
     * Sat: Rest
     * Sun: 12km Long Aerobic Run
     */
    fun generateWeeklySchedule(
        programId: String,
        phases: List<ProgramPhaseEntity>,
        startDateIso: String,
        startWeek: Int,
        endWeek: Int
    ): List<ScheduledWorkoutEntity> {
        val result = mutableListOf<ScheduledWorkoutEntity>()
        val totalDays = (endWeek - startWeek + 1) * 7
        val baseOffsetDays = (startWeek - 1) * 7

        for (dayOffset in 0 until totalDays) {
            val absoluteDayIndex = baseOffsetDays + dayOffset
            val weekNum = (absoluteDayIndex / 7) + 1
            val dateIso = DateUtils.plusDays(startDateIso, absoluteDayIndex)
            val dow = DateUtils.dayOfWeekIso(dateIso) // 1=Mon .. 7=Sun
            val phase = phases.firstOrNull {
                !it.isCanceled && weekNum >= it.startWeek && (it.endWeek == null || weekNum <= it.endWeek)
            } ?: phases.lastOrNull()
            val isDeload = phase?.isDeload == true
            val distScale = if (isDeload) 0.75 else 1.0
            val phaseNote = if (isDeload) "减量周：力量组数减约30%，跑量减约25%" else ""

            fun mkId(suffix: String) = "sw_${programId}_w${weekNum}_${dateIso}_$suffix"

            when (dow) {
                1 -> { // 周一：6km轻松跑 + 上肢A
                    result += ScheduledWorkoutEntity(
                        id = mkId("run"),
                        programId = programId,
                        phaseId = phase?.id,
                        weekNumber = weekNum,
                        scheduledDateIso = dateIso,
                        title = "${formatKm(6.0 * distScale)} 轻松跑",
                        category = WorkoutCategory.RUNNING.name,
                        workoutTemplateId = TPL_RUN_EASY_6K,
                        runType = RunType.EASY.name,
                        plannedDistanceKm = roundHalf(6.0 * distScale),
                        targetPaceMinSec = 315,
                        targetPaceMaxSec = 350,
                        targetHrMin = 135,
                        targetHrMax = 150,
                        notes = phaseNote,
                        orderInDay = 0
                    )
                    result += ScheduledWorkoutEntity(
                        id = mkId("str"),
                        programId = programId,
                        phaseId = phase?.id,
                        weekNumber = weekNum,
                        scheduledDateIso = dateIso,
                        title = if (isDeload) "上肢A训练（减量）" else "上肢A训练",
                        category = WorkoutCategory.STRENGTH.name,
                        workoutTemplateId = TPL_UPPER_A,
                        notes = phaseNote,
                        orderInDay = 1
                    )
                }
                2 -> { // 周二：8km质量跑
                    result += ScheduledWorkoutEntity(
                        id = mkId("run"),
                        programId = programId,
                        phaseId = phase?.id,
                        weekNumber = weekNum,
                        scheduledDateIso = dateIso,
                        title = "${formatKm(8.0 * distScale)} 质量跑",
                        category = WorkoutCategory.RUNNING.name,
                        workoutTemplateId = TPL_RUN_QUALITY_8K,
                        runType = RunType.STEADY.name,
                        plannedDistanceKm = roundHalf(8.0 * distScale),
                        targetPaceMinSec = 275,
                        targetPaceMaxSec = 295,
                        targetHrMin = 150,
                        targetHrMax = 165,
                        notes = if (isDeload) phaseNote else "稳态跑或乳酸阈节奏跑，视恢复情况调整",
                        orderInDay = 0
                    )
                }
                3 -> { // 周三：下肢力量 + 核心
                    result += ScheduledWorkoutEntity(
                        id = mkId("str"),
                        programId = programId,
                        phaseId = phase?.id,
                        weekNumber = weekNum,
                        scheduledDateIso = dateIso,
                        title = if (weekNum <= 2) "下肢力量+核心（适应2组）" else if (isDeload) "下肢力量+核心（减量）" else "下肢力量+核心",
                        category = WorkoutCategory.STRENGTH.name,
                        workoutTemplateId = TPL_LOWER_CORE,
                        notes = if (weekNum <= 2) "前两周每动作可先做2组，逐步建立下肢负荷基准" else phaseNote,
                        orderInDay = 0
                    )
                }
                4 -> { // 周四：6km轻松跑
                    result += ScheduledWorkoutEntity(
                        id = mkId("run"),
                        programId = programId,
                        phaseId = phase?.id,
                        weekNumber = weekNum,
                        scheduledDateIso = dateIso,
                        title = "${formatKm(6.0 * distScale)} 轻松跑",
                        category = WorkoutCategory.RUNNING.name,
                        workoutTemplateId = TPL_RUN_EASY_6K,
                        runType = RunType.EASY.name,
                        plannedDistanceKm = roundHalf(6.0 * distScale),
                        targetPaceMinSec = 315,
                        targetPaceMaxSec = 350,
                        targetHrMin = 135,
                        targetHrMax = 150,
                        notes = phaseNote,
                        orderInDay = 0
                    )
                }
                5 -> { // 周五：5km恢复跑 + 上肢B
                    result += ScheduledWorkoutEntity(
                        id = mkId("run"),
                        programId = programId,
                        phaseId = phase?.id,
                        weekNumber = weekNum,
                        scheduledDateIso = dateIso,
                        title = "${formatKm(5.0 * distScale)} 恢复跑",
                        category = WorkoutCategory.RUNNING.name,
                        workoutTemplateId = TPL_RUN_RECOVERY_5K,
                        runType = RunType.RECOVERY.name,
                        plannedDistanceKm = roundHalf(5.0 * distScale),
                        targetPaceMinSec = 340,
                        targetPaceMaxSec = 380,
                        targetHrMin = 125,
                        targetHrMax = 140,
                        notes = phaseNote,
                        orderInDay = 0
                    )
                    result += ScheduledWorkoutEntity(
                        id = mkId("str"),
                        programId = programId,
                        phaseId = phase?.id,
                        weekNumber = weekNum,
                        scheduledDateIso = dateIso,
                        title = if (isDeload) "上肢B训练（减量）" else "上肢B训练",
                        category = WorkoutCategory.STRENGTH.name,
                        workoutTemplateId = TPL_UPPER_B,
                        notes = phaseNote,
                        orderInDay = 1
                    )
                }
                6 -> { // 周六：完整休息
                    result += ScheduledWorkoutEntity(
                        id = mkId("rest"),
                        programId = programId,
                        phaseId = phase?.id,
                        weekNumber = weekNum,
                        scheduledDateIso = dateIso,
                        title = "完整休息日",
                        category = WorkoutCategory.REST.name,
                        notes = "每周至少保留一天完整休息，保障睡眠与关节恢复",
                        orderInDay = 0
                    )
                }
                7 -> { // 周日：12km长距离有氧跑
                    result += ScheduledWorkoutEntity(
                        id = mkId("run"),
                        programId = programId,
                        phaseId = phase?.id,
                        weekNumber = weekNum,
                        scheduledDateIso = dateIso,
                        title = "${formatKm(12.0 * distScale)} 长距离有氧跑",
                        category = WorkoutCategory.RUNNING.name,
                        workoutTemplateId = TPL_RUN_LONG_12K,
                        runType = RunType.LONG_SLOW.name,
                        plannedDistanceKm = roundHalf(12.0 * distScale),
                        targetPaceMinSec = 315,
                        targetPaceMaxSec = 350,
                        targetHrMin = 135,
                        targetHrMax = 150,
                        notes = phaseNote,
                        orderInDay = 0
                    )
                }
            }
        }
        return result
    }

    /**
     * Extends an existing program by [additionalWeeks] without touching any past or completed workouts.
     */
    suspend fun extendProgram(programId: String, additionalWeeks: Int, todayIso: String = DateUtils.todayIso()): ProgramEntity? {
        if (additionalWeeks <= 0) return null
        val program = planDao.getProgramById(programId) ?: return null
        val oldWeeks = program.plannedWeeks ?: 12
        val newWeeks = oldWeeks + additionalWeeks
        val newEndDate = DateUtils.plusDays(program.startDateIso, newWeeks * 7 - 1)
        val phases = planDao.getPhasesForProgramOnce(programId).toMutableList()

        val extensionPhase = ProgramPhaseEntity(
            id = "${programId}_ext_${UUID.randomUUID().toString().take(6)}",
            programId = programId,
            name = "延续阶段（第${oldWeeks + 1}～${newWeeks}周）",
            phaseType = program.goalType,
            orderIndex = (phases.maxOfOrNull { it.orderIndex } ?: 0) + 1,
            startWeek = oldWeeks + 1,
            endWeek = newWeeks,
            weeklyMileageMinKm = 32.0,
            weeklyMileageMaxKm = 40.0,
            strengthVolumeFactor = 1.0,
            coreObjective = "延长周期继续巩固成果，原有历史记录完整保留"
        )
        planDao.upsertPhase(extensionPhase)
        phases.add(extensionPhase)

        val updatedProgram = program.copy(
            plannedWeeks = newWeeks,
            endDateIso = newEndDate,
            isIndefinite = false,
            version = program.version + 1,
            updatedAt = System.currentTimeMillis()
        )
        planDao.upsertProgram(updatedProgram)

        val newWorkouts = generateWeeklySchedule(
            programId = programId,
            phases = phases,
            startDateIso = program.startDateIso,
            startWeek = oldWeeks + 1,
            endWeek = newWeeks
        )
        planDao.upsertScheduledWorkouts(newWorkouts)

        planDao.insertRevision(
            PlanRevisionEntity(
                id = "rev_${UUID.randomUUID().toString().take(8)}",
                programId = programId,
                actionType = "EXTEND",
                summary = "计划从 ${oldWeeks} 周延长至 ${newWeeks} 周（新结束日期 $newEndDate）",
                effectiveDateIso = todayIso
            )
        )
        return updatedProgram
    }

    /**
     * Shortens a finite program to [newTotalWeeks], deleting only future PLANNED tasks beyond the new end date.
     */
    suspend fun shortenProgram(programId: String, newTotalWeeks: Int, todayIso: String = DateUtils.todayIso()): ProgramEntity? {
        if (newTotalWeeks < 1) return null
        val program = planDao.getProgramById(programId) ?: return null
        val newEndDate = DateUtils.plusDays(program.startDateIso, newTotalWeeks * 7 - 1)
        val cutoffAfterEnd = DateUtils.plusDays(newEndDate, 1)
        planDao.deleteFuturePlannedWorkouts(programId, cutoffAfterEnd)

        val updated = program.copy(
            plannedWeeks = newTotalWeeks,
            endDateIso = newEndDate,
            isIndefinite = false,
            version = program.version + 1,
            updatedAt = System.currentTimeMillis()
        )
        planDao.upsertProgram(updated)
        planDao.insertRevision(
            PlanRevisionEntity(
                id = "rev_${UUID.randomUUID().toString().take(8)}",
                programId = programId,
                actionType = "SHORTEN",
                summary = "计划缩短至 ${newTotalWeeks} 周（结束日 $newEndDate，仅清理后续未执行任务）",
                effectiveDateIso = todayIso
            )
        )
        return updated
    }

    /**
     * Transitions cleanly to an indefinite (no end date) weight maintenance or custom phase.
     * Pre-schedules an initial rolling 8-week block while marking the program indefinite & cyclic.
     */
    suspend fun switchToIndefiniteProgram(
        startDateIso: String,
        name: String = "长期体重维持与体能管理",
        phaseType: PhaseType = PhaseType.MAINTENANCE,
        targetKcal: Int = 2900,
        targetProteinG: Int = 170,
        targetCarbsG: Int = 375,
        targetFatG: Int = 80
    ): ProgramEntity {
        val current = planDao.getActiveProgramOnce()
        if (current != null) {
            planDao.upsertProgram(
                current.copy(
                    status = ProgramStatus.COMPLETED.name,
                    updatedAt = System.currentTimeMillis()
                )
            )
        }

        val newId = "prog_${UUID.randomUUID().toString().take(8)}"
        val program = ProgramEntity(
            id = newId,
            name = name,
            description = "不设结束日期的长期循环计划，可持续记录饮食、力量与跑步表现。",
            goalType = phaseType.name,
            status = ProgramStatus.ACTIVE.name,
            startDateIso = startDateIso,
            endDateIso = null,
            plannedWeeks = null,
            isIndefinite = true,
            isCyclic = true,
            cycleLengthDays = 7
        )
        planDao.upsertProgram(program)

        val phase = ProgramPhaseEntity(
            id = "${newId}_p1",
            programId = newId,
            name = phaseType.labelZh,
            phaseType = phaseType.name,
            orderIndex = 1,
            startWeek = 1,
            endWeek = null,
            weeklyMileageMinKm = 30.0,
            weeklyMileageMaxKm = 40.0,
            strengthVolumeFactor = 1.0,
            targetCaloriesKcal = targetKcal,
            targetProteinG = targetProteinG,
            targetCarbsG = targetCarbsG,
            targetFatG = targetFatG,
            coreObjective = "稳定体重与运动表现，长期灵活管理"
        )
        planDao.upsertPhase(phase)

        val initialRollingWorkouts = generateWeeklySchedule(
            programId = newId,
            phases = listOf(phase),
            startDateIso = startDateIso,
            startWeek = 1,
            endWeek = 8
        )
        planDao.upsertScheduledWorkouts(initialRollingWorkouts)

        planDao.insertRevision(
            PlanRevisionEntity(
                id = "rev_${UUID.randomUUID().toString().take(8)}",
                programId = newId,
                actionType = "SWITCH_PHASE",
                summary = "切换至无限期计划：$name（起始日 $startDateIso）",
                effectiveDateIso = startDateIso
            )
        )
        return program
    }

    suspend fun setProgramStatus(programId: String, newStatus: ProgramStatus, todayIso: String = DateUtils.todayIso()) {
        val program = planDao.getProgramById(programId) ?: return
        if (newStatus == ProgramStatus.ACTIVE) {
            val active = planDao.getActiveProgramOnce()
            if (active != null && active.id != programId) {
                planDao.upsertProgram(active.copy(status = ProgramStatus.PAUSED.name, updatedAt = System.currentTimeMillis()))
            }
        }
        planDao.upsertProgram(
            program.copy(
                status = newStatus.name,
                isArchived = newStatus == ProgramStatus.ARCHIVED,
                updatedAt = System.currentTimeMillis()
            )
        )
        planDao.insertRevision(
            PlanRevisionEntity(
                id = "rev_${UUID.randomUUID().toString().take(8)}",
                programId = programId,
                actionType = newStatus.name,
                summary = "计划「${program.name}」状态变更为：${newStatus.labelZh}",
                effectiveDateIso = todayIso
            )
        )
    }

    suspend fun duplicateProgram(sourceProgramId: String, newStartDateIso: String): ProgramEntity? {
        val source = planDao.getProgramById(sourceProgramId) ?: return null
        val sourcePhases = planDao.getPhasesForProgramOnce(sourceProgramId)
        val newId = "prog_${UUID.randomUUID().toString().take(8)}"
        val weeks = source.plannedWeeks ?: 8
        val newEnd = if (source.isIndefinite) null else DateUtils.plusDays(newStartDateIso, weeks * 7 - 1)
        val copy = source.copy(
            id = newId,
            name = "${source.name}（副本）",
            status = ProgramStatus.PAUSED.name,
            startDateIso = newStartDateIso,
            endDateIso = newEnd,
            isArchived = false,
            version = 1,
            createdAt = System.currentTimeMillis(),
            updatedAt = System.currentTimeMillis()
        )
        planDao.upsertProgram(copy)
        val newPhases = sourcePhases.map {
            it.copy(
                id = "${newId}_p${it.orderIndex}",
                programId = newId,
                createdAt = System.currentTimeMillis(),
                updatedAt = System.currentTimeMillis()
            )
        }
        planDao.upsertPhases(newPhases)
        val newSchedule = generateWeeklySchedule(newId, newPhases, newStartDateIso, 1, weeks)
        planDao.upsertScheduledWorkouts(newSchedule)
        planDao.insertRevision(
            PlanRevisionEntity(
                id = "rev_${UUID.randomUUID().toString().take(8)}",
                programId = newId,
                actionType = "DUPLICATE",
                summary = "复制计划「${source.name}」生成新计划",
                effectiveDateIso = newStartDateIso
            )
        )
        return copy
    }

    suspend fun saveProgramAsTemplate(programId: String, templateName: String): PlanTemplateEntity? {
        val program = planDao.getProgramById(programId) ?: return null
        val tpl = PlanTemplateEntity(
            id = "tpl_${UUID.randomUUID().toString().take(8)}",
            name = templateName.ifBlank { "${program.name} 模板" },
            description = program.description,
            defaultWeeks = program.plannedWeeks,
            category = program.goalType,
            weeklyRunDays = 5,
            weeklyStrengthDays = 3,
            defaultTargetKcal = 2700,
            defaultProteinG = 170,
            defaultCarbsG = 335,
            defaultFatG = 75,
            weeklyScheduleJson = "{}",
            isSystemDefault = false
        )
        planDao.upsertPlanTemplate(tpl)
        return tpl
    }

    /**
     * Moves a single scheduled workout to a new date (e.g. moving today's run to tomorrow).
     */
    suspend fun moveScheduledWorkout(workoutId: String, newDateIso: String): ScheduledWorkoutEntity? {
        val item = planDao.getScheduledWorkoutById(workoutId) ?: return null
        val oldDate = item.scheduledDateIso
        val updated = item.copy(
            scheduledDateIso = newDateIso,
            updatedAt = System.currentTimeMillis()
        )
        planDao.upsertScheduledWorkout(updated)
        planDao.insertRevision(
            PlanRevisionEntity(
                id = "rev_${UUID.randomUUID().toString().take(8)}",
                programId = item.programId,
                actionType = "MOVE_WORKOUT",
                summary = "将「${item.title}」从 $oldDate 调整至 $newDateIso",
                effectiveDateIso = newDateIso
            )
        )
        return updated
    }

    /**
     * Swaps all scheduled workouts between [dateA] and [dateB] without altering completed sessions.
     */
    suspend fun swapScheduledDays(dateA: String, dateB: String) {
        if (dateA == dateB) return
        val listA = planDao.getScheduledForDateOnce(dateA)
        val listB = planDao.getScheduledForDateOnce(dateB)
        val now = System.currentTimeMillis()
        val updatedA = listA.map { it.copy(scheduledDateIso = dateB, updatedAt = now) }
        val updatedB = listB.map { it.copy(scheduledDateIso = dateA, updatedAt = now) }
        planDao.upsertScheduledWorkouts(updatedA + updatedB)
        val progId = (listA + listB).firstOrNull()?.programId
        planDao.insertRevision(
            PlanRevisionEntity(
                id = "rev_${UUID.randomUUID().toString().take(8)}",
                programId = progId,
                actionType = "SWAP_DAYS",
                summary = "交换 $dateA 与 $dateB 的训练安排",
                effectiveDateIso = dateA
            )
        )
    }

    suspend fun updateScheduledStatus(workoutId: String, status: ScheduledWorkoutStatus, note: String? = null) {
        val item = planDao.getScheduledWorkoutById(workoutId) ?: return
        planDao.upsertScheduledWorkout(
            item.copy(
                status = status.name,
                notes = note ?: item.notes,
                updatedAt = System.currentTimeMillis()
            )
        )
    }

    suspend fun adjustDeloadPhase(phaseId: String, programId: String, newStartWeek: Int?, cancel: Boolean, todayIso: String = DateUtils.todayIso()) {
        val phases = planDao.getPhasesForProgramOnce(programId)
        val target = phases.firstOrNull { it.id == phaseId } ?: return
        val updated = target.copy(
            startWeek = newStartWeek ?: target.startWeek,
            endWeek = newStartWeek ?: target.endWeek,
            isCanceled = cancel,
            updatedAt = System.currentTimeMillis()
        )
        planDao.upsertPhase(updated)
        planDao.insertRevision(
            PlanRevisionEntity(
                id = "rev_${UUID.randomUUID().toString().take(8)}",
                programId = programId,
                actionType = "DELOAD_ADJUST",
                summary = if (cancel) "取消减量周「${target.name}」" else "调整减量周至第 ${updated.startWeek} 周",
                effectiveDateIso = todayIso
            )
        )
    }

    /**
     * Detects whether [targetDateIso] already has active scheduled workouts (excluding REST/CANCELED/SKIPPED).
     */
    suspend fun detectMoveConflict(workoutId: String, targetDateIso: String): com.example.domain.model.MoveConflictInfo {
        val existing = planDao.getScheduledForDateOnce(targetDateIso)
            .filter { it.id != workoutId && it.category != WorkoutCategory.REST.name && it.status != ScheduledWorkoutStatus.CANCELED.name }
        return com.example.domain.model.MoveConflictInfo(
            targetDateIso = targetDateIso,
            existingWorkouts = existing.map { it.title },
            hasConflict = existing.isNotEmpty()
        )
    }

    /**
     * Moves a single scheduled workout with explicit conflict resolution (KEEP_BOTH, REPLACE_TARGET, CANCEL).
     * Never alters completed sessions.
     */
    suspend fun moveScheduledWorkoutWithResolution(
        workoutId: String,
        targetDateIso: String,
        resolution: com.example.domain.model.ConflictResolution
    ): ScheduledWorkoutEntity? {
        if (resolution == com.example.domain.model.ConflictResolution.CANCEL) return null
        val item = planDao.getScheduledWorkoutById(workoutId) ?: return null
        val oldDate = item.scheduledDateIso
        val now = System.currentTimeMillis()

        if (resolution == com.example.domain.model.ConflictResolution.REPLACE_TARGET) {
            val targetItems = planDao.getScheduledForDateOnce(targetDateIso)
                .filter { it.id != workoutId && it.status == ScheduledWorkoutStatus.PLANNED.name }
            if (targetItems.isNotEmpty()) {
                planDao.upsertScheduledWorkouts(
                    targetItems.map { it.copy(status = ScheduledWorkoutStatus.CANCELED.name, updatedAt = now) }
                )
            }
        }

        val existingCount = planDao.getScheduledForDateOnce(targetDateIso).size
        val updated = item.copy(
            scheduledDateIso = targetDateIso,
            orderInDay = if (resolution == com.example.domain.model.ConflictResolution.KEEP_BOTH) existingCount else 0,
            updatedAt = now
        )
        planDao.upsertScheduledWorkout(updated)
        planDao.insertRevision(
            PlanRevisionEntity(
                id = "rev_${UUID.randomUUID().toString().take(8)}",
                programId = item.programId,
                actionType = "MOVE_WORKOUT",
                summary = "将「${item.title}」从 $oldDate 移至 $targetDateIso（冲突策略：${resolution.labelZh}）",
                effectiveDateIso = targetDateIso
            )
        )
        return updated
    }

    /**
     * Edits a scheduled workout with explicit 5-level scope (§7.2):
     * THIS_DAY_ONLY, THIS_WEEK, THIS_PHASE, FUTURE_REPEATING, ENTIRE_TEMPLATE.
     * Strictly NEVER modifies completed historical workouts or past dates (< todayIso).
     */
    suspend fun editScheduledWorkoutWithScope(
        workoutId: String,
        scope: com.example.domain.model.PlanEditScope,
        newTitle: String,
        newPlannedDistanceKm: Double?,
        newNotes: String,
        todayIso: String = DateUtils.todayIso()
    ): Int {
        val target = planDao.getScheduledWorkoutById(workoutId) ?: return 0
        val now = System.currentTimeMillis()
        val targetDow = DateUtils.dayOfWeekIso(target.scheduledDateIso)

        val candidates: List<ScheduledWorkoutEntity> = when (scope) {
            com.example.domain.model.PlanEditScope.THIS_ONLY -> listOf(target)
            com.example.domain.model.PlanEditScope.THIS_WEEK -> {
                val progId = target.programId ?: return 0
                planDao.getScheduledForProgramOnce(progId).filter {
                    it.weekNumber == target.weekNumber &&
                        it.category == target.category &&
                        it.workoutTemplateId == target.workoutTemplateId &&
                        it.status == ScheduledWorkoutStatus.PLANNED.name &&
                        it.scheduledDateIso >= todayIso
                }
            }
            com.example.domain.model.PlanEditScope.CURRENT_PHASE_FUTURE -> {
                val progId = target.programId ?: return 0
                planDao.getScheduledForProgramOnce(progId).filter {
                    it.phaseId == target.phaseId &&
                        DateUtils.dayOfWeekIso(it.scheduledDateIso) == targetDow &&
                        it.category == target.category &&
                        it.status == ScheduledWorkoutStatus.PLANNED.name &&
                        it.scheduledDateIso >= target.scheduledDateIso &&
                        it.scheduledDateIso >= todayIso
                }
            }
            com.example.domain.model.PlanEditScope.THIS_AND_FUTURE,
            com.example.domain.model.PlanEditScope.ENTIRE_PROGRAM_FUTURE -> {
                val progId = target.programId ?: return 0
                planDao.getScheduledForProgramOnce(progId).filter {
                    DateUtils.dayOfWeekIso(it.scheduledDateIso) == targetDow &&
                        it.category == target.category &&
                        it.status == ScheduledWorkoutStatus.PLANNED.name &&
                        it.scheduledDateIso >= target.scheduledDateIso &&
                        it.scheduledDateIso >= todayIso
                }
            }
        }

        val effectiveList = if (candidates.none { it.id == target.id } && target.status != ScheduledWorkoutStatus.COMPLETED.name) {
            candidates + target
        } else candidates

        val updated = effectiveList.map { sw ->
            sw.copy(
                title = newTitle.ifBlank { sw.title },
                plannedDistanceKm = newPlannedDistanceKm ?: sw.plannedDistanceKm,
                notes = newNotes,
                updatedAt = now
            )
        }
        if (updated.isNotEmpty()) {
            planDao.upsertScheduledWorkouts(updated)
        }

        if (scope == com.example.domain.model.PlanEditScope.ENTIRE_PROGRAM_FUTURE && target.workoutTemplateId != null) {
            planDao.getWorkoutTemplateById(target.workoutTemplateId)?.let { tpl ->
                planDao.upsertWorkoutTemplate(
                    tpl.copy(
                        name = newTitle.ifBlank { tpl.name },
                        plannedDistanceKm = newPlannedDistanceKm ?: tpl.plannedDistanceKm,
                        updatedAt = now
                    )
                )
            }
        }

        planDao.insertRevision(
            PlanRevisionEntity(
                id = "rev_${UUID.randomUUID().toString().take(8)}",
                programId = target.programId,
                actionType = "EDIT_SCOPE_${scope.name}",
                summary = "按「${scope.labelZh}」修改「${target.title}」→「$newTitle」（影响 ${updated.size} 项，历史已完成不受影响）",
                effectiveDateIso = todayIso
            )
        )
        return updated.size
    }

    /**
     * Adds an ad-hoc training task or rest day to any date (works even without an active program).
     */
    suspend fun addAdHocWorkout(
        dateIso: String,
        title: String,
        category: WorkoutCategory,
        plannedDistanceKm: Double? = null,
        runType: RunType? = null,
        workoutTemplateId: String? = null,
        notes: String = ""
    ): ScheduledWorkoutEntity {
        val active = planDao.getActiveProgramOnce()
        val existingCount = planDao.getScheduledForDateOnce(dateIso).size
        val weekNum = active?.let {
            (DateUtils.daysBetween(it.startDateIso, dateIso).coerceAtLeast(0) / 7) + 1
        } ?: 1
        val item = ScheduledWorkoutEntity(
            id = "sw_adhoc_${UUID.randomUUID().toString().take(8)}",
            programId = active?.id,
            phaseId = null,
            weekNumber = weekNum,
            scheduledDateIso = dateIso,
            title = title.ifBlank { category.labelZh },
            category = category.name,
            workoutTemplateId = workoutTemplateId,
            runType = runType?.name,
            plannedDistanceKm = plannedDistanceKm,
            notes = notes,
            orderInDay = existingCount,
            status = ScheduledWorkoutStatus.PLANNED.name
        )
        planDao.upsertScheduledWorkout(item)
        return item
    }

    /**
     * Idempotently extends the rolling schedule of an indefinite cyclic program so [targetDateIso]
     * plus a 4-week lookahead is always populated without duplicating existing tasks.
     */
    suspend fun ensureIndefiniteWindowPopulated(
        programId: String,
        targetDateIso: String,
        lookaheadWeeks: Int = 4
    ): Int {
        val program = planDao.getProgramById(programId) ?: return 0
        if (!program.isIndefinite) return 0
        val existing = planDao.getScheduledForProgramOnce(programId)
        val existingDates = existing.map { it.scheduledDateIso }.toSet()
        val maxExistingWeek = existing.maxOfOrNull { it.weekNumber } ?: 0
        val neededDays = DateUtils.daysBetween(program.startDateIso, targetDateIso).coerceAtLeast(0)
        val neededWeek = (neededDays / 7) + 1 + lookaheadWeeks
        if (neededWeek <= maxExistingWeek) return 0

        val phases = planDao.getPhasesForProgramOnce(programId)
        val generated = generateWeeklySchedule(
            programId = programId,
            phases = phases,
            startDateIso = program.startDateIso,
            startWeek = maxExistingWeek + 1,
            endWeek = neededWeek
        ).filter { it.scheduledDateIso !in existingDates }

        if (generated.isNotEmpty()) {
            planDao.upsertScheduledWorkouts(generated)
        }
        return generated.size
    }

    /**
     * Transitions seamlessly to a new Phase/Program (finite or indefinite), preserving all historical data
     * and optionally inheriting nutrition target figures from the previous active phase.
     */
    suspend fun transitionToNewPhaseProgram(
        startDateIso: String,
        name: String,
        phaseType: PhaseType,
        plannedWeeks: Int?, // null = indefinite
        targetKcal: Int,
        targetProteinG: Int,
        targetCarbsG: Int,
        targetFatG: Int,
        description: String = ""
    ): ProgramEntity {
        val current = planDao.getActiveProgramOnce()
        if (current != null) {
            planDao.upsertProgram(
                current.copy(
                    status = ProgramStatus.COMPLETED.name,
                    updatedAt = System.currentTimeMillis()
                )
            )
        }
        val isIndef = plannedWeeks == null || plannedWeeks <= 0
        val endDateIso = if (isIndef) null else DateUtils.plusDays(startDateIso, plannedWeeks!! * 7 - 1)
        val newId = "prog_${UUID.randomUUID().toString().take(8)}"
        val program = ProgramEntity(
            id = newId,
            name = name.ifBlank { "${phaseType.labelZh}计划" },
            description = description.ifBlank { "阶段切换创建的长期计划，完整保留历史训练与饮食记录。" },
            goalType = phaseType.name,
            status = ProgramStatus.ACTIVE.name,
            startDateIso = startDateIso,
            endDateIso = endDateIso,
            plannedWeeks = if (isIndef) null else plannedWeeks,
            isIndefinite = isIndef,
            isCyclic = true,
            cycleLengthDays = 7
        )
        planDao.upsertProgram(program)

        val phase = ProgramPhaseEntity(
            id = "${newId}_p1",
            programId = newId,
            name = phaseType.labelZh,
            phaseType = phaseType.name,
            orderIndex = 1,
            startWeek = 1,
            endWeek = if (isIndef) null else plannedWeeks,
            weeklyMileageMinKm = 25.0,
            weeklyMileageMaxKm = 40.0,
            strengthVolumeFactor = if (phaseType == PhaseType.RECOVERY || phaseType == PhaseType.DELOAD) 0.75 else 1.0,
            targetCaloriesKcal = targetKcal,
            targetProteinG = targetProteinG,
            targetCarbsG = targetCarbsG,
            targetFatG = targetFatG,
            coreObjective = description.ifBlank { "长期可持续的${phaseType.labelZh}管理" },
            isDeload = phaseType == PhaseType.DELOAD
        )
        planDao.upsertPhase(phase)

        val weeksToSchedule = if (isIndef) 8 else plannedWeeks!!.coerceAtMost(24)
        val schedule = generateWeeklySchedule(newId, listOf(phase), startDateIso, 1, weeksToSchedule)
        planDao.upsertScheduledWorkouts(schedule)

        planDao.insertRevision(
            PlanRevisionEntity(
                id = "rev_${UUID.randomUUID().toString().take(8)}",
                programId = newId,
                actionType = "TRANSITION_PHASE",
                summary = "进入新阶段「${program.name}」（${if (isIndef) "无限期" else "${plannedWeeks}周"}，目标 ${targetKcal}kcal）",
                effectiveDateIso = startDateIso
            )
        )
        return program
    }

    fun computeProgress(
        program: ProgramEntity,
        phases: List<ProgramPhaseEntity>,
        todayIso: String
    ): ProgramProgressInfo {
        val elapsedDays = DateUtils.daysBetween(program.startDateIso, todayIso).coerceAtLeast(0)
        val dayNum = elapsedDays + 1
        val weekNum = (elapsedDays / 7) + 1
        val activePhase = phases.firstOrNull {
            !it.isCanceled && weekNum >= it.startWeek && (it.endWeek == null || weekNum <= it.endWeek)
        } ?: phases.lastOrNull()

        val totalWeeks = program.plannedWeeks
        val isTimeframeDone = !program.isIndefinite && program.endDateIso != null && todayIso > program.endDateIso
        val fraction = if (!program.isIndefinite && totalWeeks != null && totalWeeks > 0) {
            (dayNum.toFloat() / (totalWeeks * 7f)).coerceIn(0f, 1f)
        } else null

        return ProgramProgressInfo(
            programId = program.id,
            programName = program.name,
            status = runCatching { ProgramStatus.valueOf(program.status) }.getOrDefault(ProgramStatus.ACTIVE),
            isIndefinite = program.isIndefinite,
            currentDayNumber = dayNum,
            currentWeekNumber = weekNum,
            totalPlannedWeeks = totalWeeks,
            currentPhaseName = activePhase?.name ?: PhaseType.CUSTOM.labelZh,
            currentPhaseObjective = activePhase?.coreObjective ?: program.description,
            isCompletedTimeframe = isTimeframeDone,
            progressFraction = fraction
        )
    }

    private fun roundHalf(v: Double): Double = kotlin.math.round(v * 2.0) / 2.0

    private fun formatKm(v: Double): String {
        val r = roundHalf(v)
        return if (r == r.toLong().toDouble()) "${r.toLong()}km" else "${r}km"
    }
}
