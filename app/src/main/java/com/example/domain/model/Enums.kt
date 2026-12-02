package com.example.domain.model

enum class ThemeMode(val labelZh: String) {
    DARK("深色模式"),
    LIGHT("浅色模式"),
    SYSTEM("跟随系统")
}

enum class WeightUnit(val symbol: String) {
    KG("kg"),
    LB("lb")
}

enum class DistanceUnit(val symbol: String) {
    KM("km"),
    MI("mi")
}

enum class ProgramStatus(val labelZh: String) {
    ACTIVE("进行中"),
    PAUSED("已暂停"),
    COMPLETED("已完成"),
    ARCHIVED("已归档")
}

enum class PhaseType(val labelZh: String) {
    ADAPTATION("适应期"),
    STEADY_CUT("稳定减脂期"),
    DELOAD("减量期"),
    CONTINUED_CUT("持续减脂期"),
    EVALUATION("评估期"),
    FAT_LOSS("减脂期"),
    MUSCLE_GAIN("增肌期"),
    MAINTENANCE("体重维持期"),
    RACE_PREP("跑步备赛期"),
    STRENGTH("力量提升期"),
    RECOVERY("恢复期"),
    CUSTOM("自定义阶段")
}

enum class WorkoutCategory(val labelZh: String) {
    STRENGTH("力量训练"),
    RUNNING("跑步训练"),
    REST("休息日")
}

enum class ScheduledWorkoutStatus(val labelZh: String) {
    PLANNED("已计划"),
    IN_PROGRESS("进行中"),
    COMPLETED("已完成"),
    SKIPPED("已跳过"),
    CANCELED("已取消"),
    MADE_UP("已补做")
}

enum class PlanEditScope(val labelZh: String, val descriptionZh: String) {
    THIS_ONLY("仅修改本次任务", "只影响这一天，不改变未来任何重复安排"),
    THIS_WEEK("修改本周任务", "修改当前自然周内的同类任务"),
    THIS_AND_FUTURE("修改本次及未来重复任务", "修改今天及以后同一模板的未完成任务"),
    CURRENT_PHASE_FUTURE("修改当前阶段未来任务", "仅修改当前阶段内未执行的同类任务"),
    ENTIRE_PROGRAM_FUTURE("修改整个计划未来任务", "修改当前计划所有后续未执行同类任务")
}

enum class ConflictResolution(val labelZh: String) {
    KEEP_BOTH("合并保留两项"),
    REPLACE_TARGET("替换目标日原任务"),
    CANCEL("取消移动")
}

enum class SessionStatus(val labelZh: String) {
    IN_PROGRESS("进行中"),
    PAUSED("已暂停"),
    COMPLETED("已完成"),
    DISCARDED("已放弃")
}

enum class SessionCompletionTag(val labelZh: String) {
    PLANNED_COMPLETED("按计划完成"),
    ADAPTIVE_COMPLETED("自适应调整后完成"),
    PARTIAL_COMPLETED("部分完成"),
    RECOVERY_SESSION("恢复性训练"),
    ENDED_EARLY("提前结束"),
    SKIPPED("跳过"),
    CANCELED("已取消")
}

enum class WeightMeasureType(val labelZh: String) {
    BARBELL_TOTAL("杠铃总重"),
    DUMBBELL_SINGLE("单只哑铃"),
    DUMBBELL_PAIR_TOTAL("双侧哑铃总重"),
    MACHINE_STACK("器械配重"),
    BODYWEIGHT("自重"),
    BODYWEIGHT_PLUS("自重+负重"),
    BODYWEIGHT_ASSISTED("自重-辅助"),
    NO_WEIGHT("无负重"),
    TIMED("时间型(秒)")
}

enum class FatigueLevel(val labelZh: String, val score: Int) {
    GOOD("状态良好", 1),
    NORMAL("状态一般", 2),
    FATIGUED("比较疲劳", 3),
    SEVERE("非常疲劳", 4)
}

enum class RunType(val labelZh: String) {
    RECOVERY("恢复跑"),
    EASY("轻松跑"),
    STEADY("稳态跑"),
    LONG_SLOW("长距离慢跑"),
    LACTATE_THRESHOLD("乳酸阈跑"),
    INTERVAL("间歇跑"),
    RACE("比赛"),
    CUSTOM("自定义")
}

enum class HrZoneModel(val labelZh: String) {
    MAX_HR_PERCENT("最大心率百分比"),
    HRR_KARVONEN("储备心率法"),
    LTHR_PERCENT("乳酸阈心率法"),
    CUSTOM("用户自定义")
}

enum class MealType(val labelZh: String) {
    BREAKFAST("早餐"),
    LUNCH("午餐"),
    DINNER("晚餐"),
    SNACK("加餐"),
    PRE_WORKOUT("训练前"),
    POST_WORKOUT("训练后"),
    CUSTOM("自定义")
}

enum class NutritionLogCompleteness(val labelZh: String) {
    UNLOGGED("尚未记录"),
    PARTIAL("部分记录"),
    COMPLETE("已完整记录"),
    CONFIRMED_ZERO("确认实际零摄入")
}

enum class TrainingDayType(val labelZh: String) {
    REST_DAY("休息日"),
    SINGLE_SESSION("单项训练日"),
    DOUBLE_SESSION("双项训练日"),
    LONG_RUN("长距离跑步日")
}

enum class NutritionRuleScope(val labelZh: String) {
    DATE_OVERRIDE("指定日期覆盖"),
    TRAINING_DAY_TYPE("训练日类型规则"),
    DAY_OF_WEEK("星期规则"),
    PHASE_TARGET("当前阶段目标"),
    GLOBAL_DEFAULT("全局默认目标")
}

enum class FoodWeightState(val labelZh: String) {
    RAW("生重"),
    COOKED("熟重"),
    READY_TO_EAT("即食/成品")
}

enum class DataSource(val labelZh: String) {
    MANUAL("手动录入"),
    USER_MANUAL("手动录入"),
    SEED_DEFAULT("初始化基准"),
    HEALTH_CONNECT("Health Connect"),
    FIT_IMPORT("FIT 文件导入"),
    TCX_IMPORT("TCX 文件导入"),
    GPX_IMPORT("GPX 文件导入"),
    CSV_IMPORT("CSV 文件导入"),
    JSON_IMPORT("JSON 文件导入"),
    FILE_IMPORT("文件导入"),
    THIRD_PARTY("第三方同步"),
    DERIVED("系统计算派生"),
    ESTIMATED("估算值"),
    IMPORTED("导入数据")
}

enum class SyncStatus(val labelZh: String) {
    LOCAL_ONLY("仅本地"),
    SYNCED("已同步"),
    PENDING("待同步"),
    CONFLICT("待解决冲突"),
    FAILED("同步失败"),
    DELETED_EXTERNALLY("外部已删除")
}

enum class ConflictQueueStatus(val labelZh: String) {
    PENDING("待处理"),
    MERGED("已合并"),
    KEPT_SEPARATE("保留为两条"),
    IGNORED("已忽略")
}

enum class CadenceUnit(val labelZh: String) {
    SPM("步频(步/分)"),
    CYCLES_PER_MIN("双步周期(周期/分)")
}

enum class RuleLogicOperator(val labelZh: String) {
    AND("且 (全部满足)"),
    OR("或 (任一满足)")
}

enum class RulePriorityTier(val level: Int, val labelZh: String) {
    SAFETY(100, "安全与疼痛保护"),
    USER_EXPLICIT(80, "用户显式指定"),
    DAILY_STATE(60, "当日状态规则"),
    INTER_SET(50, "组间动态调整"),
    BASELINE(30, "动作基础模板"),
    PROGRESSION(20, "常规渐进超负荷")
}

enum class AdaptiveRuleActionType(val labelZh: String) {
    ADJUST_WEIGHT_KG("增减重量(kg)"),
    ADJUST_WEIGHT_PCT("按比例调整重量(%)"),
    ADJUST_SETS("增减组数"),
    ADJUST_REPS("调整目标次数"),
    ADJUST_TARGET_RIR("调整目标RIR"),
    ADJUST_REST_SEC("调整组间休息(秒)"),
    SWITCH_EXERCISE("切换替代动作"),
    SKIP_TO_RECOVERY("降级为恢复/跳过"),
    BLOCK_PROGRESSION("禁止递增负荷"),
    INFO_NOTE("仅提示建议")
}

enum class AiRunStatus(val labelZh: String) {
    RUNNING("运行中"),
    COMPLETED("已完成"),
    CANCELLED("已取消"),
    FAILED("失败"),
    TIMEOUT("超时"),
    TOKEN_LIMIT("达到Token上限")
}

enum class AiProposalStatus(val labelZh: String) {
    PENDING("待确认"),
    ACCEPTED("已接受"),
    ACCEPTED_MODIFIED("修改后接受"),
    REJECTED("已拒绝"),
    DEFERRED("稍后处理"),
    EXPIRED("已过期"),
    REVOKED("已撤销")
}

enum class AiMemoryType(val labelZh: String) {
    USER_PROFILE("档案记忆"),
    USER_PREFERENCE("偏好与约束"),
    WORKING_MEMORY("短期工作记忆"),
    HISTORICAL_SUMMARY("历史总结")
}

enum class SuggestionStatus(val labelZh: String) {
    PENDING("待确认"),
    ACCEPTED("已接受"),
    ACCEPTED_MODIFIED("已修改后接受"),
    REJECTED("已拒绝"),
    EXPIRED("已过期"),
    REVOKED("已撤销")
}

enum class TimeRangeFilter(val labelZh: String, val days: Int) {
    DAYS_7("7天", 7),
    DAYS_30("30天", 30),
    DAYS_90("90天", 90),
    DAYS_180("半年", 180),
    DAYS_365("一年", 365)
}

enum class TodayModuleKey(val key: String, val labelZh: String) {
    PROGRAM("program", "当前计划与阶段"),
    NUTRITION("nutrition", "能量与三大营养素"),
    QUICK_ACTIONS("quick_actions", "快速记录入口"),
    WEIGHT_TREND("weight_trend", "最新体重与7日趋势"),
    SUGGESTION("suggestion", "动态调整建议"),
    WORKOUTS("workouts", "今日训练安排"),
    RECOVERY("recovery", "身体与恢复快照");

    companion object {
        val DEFAULT_ORDER_CSV: String = entries.joinToString(",") { it.key }
        fun fromKey(k: String): TodayModuleKey? = entries.firstOrNull { it.key == k }
    }
}
