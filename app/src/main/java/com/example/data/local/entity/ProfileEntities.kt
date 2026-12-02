package com.example.data.local.entity

import androidx.room.Entity
import androidx.room.PrimaryKey
import com.squareup.moshi.JsonClass

@JsonClass(generateAdapter = true)
@Entity(tableName = "user_profiles")
data class UserProfileEntity(
    @PrimaryKey val id: String = "default_profile",
    val displayName: String = "BodyOS 用户",
    val gender: String = "男性",
    val age: Int = 30,
    val heightCm: Double = 178.0,
    val currentWeightKg: Double = 80.0,
    val initialWaistCm: Double? = null,
    val initialNeckCm: Double? = null,
    val initialBodyFatPct: Double? = null,
    val currentGoalSummary: String = "全身减脂，同时保留肌肉和运动能力",
    val stage1TargetWeightKg: Double? = 77.0,
    val stage2TargetWeightKg: Double? = 75.0,
    val estimatedBmrKcal: Int = 1768,
    // Running baseline metrics (mutable historical benchmarks, nullable when unknown)
    val vo2Max: Double? = 59.0,
    val runningScore: Double? = 91.8,
    val lactateThresholdPaceSecPerKm: Int? = 236, // 3'56"/km
    val lactateThresholdHrBpm: Int? = 175,
    val restingHrBpm: Int? = 47,
    val measuredMaxHrBpm: Int? = 189,
    val halfMarathonPbSec: Int? = 5160, // 1h26m
    val routineRunPaceSecPerKm: Int? = 295, // 4'55"/km
    val routineRunAvgHrBpm: Int? = 155,
    val monthlyRunMileageKm: Double? = 160.0,
    val weeklyRunFrequencyTarget: Int? = 5,
    // Lifestyle habits
    val nonRunningDailySteps: Int? = 3000,
    val dailySleepHoursTarget: Double? = 7.0,
    val weeklyStrengthTarget: Int? = 3,
    val recentInjuries: String = "无",
    val upcomingRacePlans: String = "无",
    val dataSource: String = "SEED_DEFAULT",
    val createdAt: Long = System.currentTimeMillis(),
    val updatedAt: Long = System.currentTimeMillis()
)

@JsonClass(generateAdapter = true)
@Entity(tableName = "goals")
data class GoalEntity(
    @PrimaryKey val id: String,
    val title: String,
    val category: String, // WEIGHT, STRENGTH, RUNNING, HABIT, CUSTOM
    val targetValue: Double? = null,
    val currentValue: Double? = null,
    val unit: String = "",
    val targetDateIso: String? = null,
    val notes: String = "",
    val isActive: Boolean = true,
    val isArchived: Boolean = false,
    val dataSource: String = "SEED_DEFAULT",
    val createdAt: Long = System.currentTimeMillis(),
    val updatedAt: Long = System.currentTimeMillis()
)

@JsonClass(generateAdapter = true)
@Entity(tableName = "app_settings")
data class AppSettingsEntity(
    @PrimaryKey val id: String = "default_settings",
    val themeMode: String = "DARK", // DARK, LIGHT, SYSTEM
    val weightUnit: String = "KG",
    val distanceUnit: String = "KM",
    val carbCyclingEnabled: Boolean = true,
    val defaultRestSeconds: Int = 120,
    val activeHrZoneModel: String = "LTHR_PERCENT",
    val adaptivePromptBeforeWorkout: Boolean = true,
    val visibleTrendChartsCsv: String = "weight,waist,calories,protein,strength,running,recovery",
    val onboardingCompleted: Boolean = false,
    val todayModuleOrderCsv: String = "program,nutrition,quick_actions,weight_trend,suggestion,workouts,recovery",
    val hiddenTodayModulesCsv: String = "",
    val weekStartDayOfWeek: Int = 1, // 1=Mon .. 7=Sun
    val reviewDayOfWeek: Int = 7, // 1=Mon .. 7=Sun
    val weightIncrementKg: Double = 2.5,
    val secondaryMuscleWeight: Double = 0.5,
    val updatedAt: Long = System.currentTimeMillis()
)
