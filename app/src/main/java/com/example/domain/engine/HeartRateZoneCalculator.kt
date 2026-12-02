package com.example.domain.engine

import com.example.data.local.entity.HeartRateZoneConfigEntity
import com.example.domain.model.HrZoneBand
import com.example.domain.model.HrZoneModel
import com.example.domain.model.RunPaceReference
import com.example.domain.model.RunType
import kotlin.math.roundToInt

object HeartRateZoneCalculator {

    val defaultPaceReferences: List<RunPaceReference> = listOf(
        RunPaceReference(RunType.RECOVERY, "5:40～6:20/km", "125～140 bpm", 340, 380, 125, 140),
        RunPaceReference(RunType.EASY, "5:15～5:50/km", "135～150 bpm", 315, 350, 135, 150),
        RunPaceReference(RunType.LONG_SLOW, "5:15～5:50/km", "135～150 bpm", 315, 350, 135, 150),
        RunPaceReference(RunType.STEADY, "4:35～4:55/km", "150～165 bpm", 275, 295, 150, 165),
        RunPaceReference(RunType.LACTATE_THRESHOLD, "3:56～4:10/km", "168～175 bpm", 236, 250, 168, 175)
    )

    fun buildDefaultConfigs(
        maxHr: Int = 189,
        restingHr: Int = 47,
        lthr: Int = 175
    ): List<HeartRateZoneConfigEntity> {
        return listOf(
            computeMaxHrPercentConfig(maxHr),
            computeHrrKarvonenConfig(maxHr, restingHr),
            computeLthrPercentConfig(lthr, maxHr),
            HeartRateZoneConfigEntity(
                modelType = HrZoneModel.CUSTOM.name,
                z1MinBpm = 120, z1MaxBpm = 135,
                z2MinBpm = 136, z2MaxBpm = 150,
                z3MinBpm = 151, z3MaxBpm = 165,
                z4MinBpm = 166, z4MaxBpm = 176,
                z5MinBpm = 177, z5MaxBpm = maxHr,
                referenceMaxHr = maxHr,
                referenceRestingHr = restingHr,
                referenceLthr = lthr
            )
        )
    }

    fun computeMaxHrPercentConfig(maxHr: Int): HeartRateZoneConfigEntity {
        fun pct(p: Double) = (maxHr * p).roundToInt()
        return HeartRateZoneConfigEntity(
            modelType = HrZoneModel.MAX_HR_PERCENT.name,
            z1MinBpm = pct(0.50), z1MaxBpm = pct(0.60),
            z2MinBpm = pct(0.60) + 1, z2MaxBpm = pct(0.70),
            z3MinBpm = pct(0.70) + 1, z3MaxBpm = pct(0.80),
            z4MinBpm = pct(0.80) + 1, z4MaxBpm = pct(0.90),
            z5MinBpm = pct(0.90) + 1, z5MaxBpm = maxHr,
            referenceMaxHr = maxHr
        )
    }

    fun computeHrrKarvonenConfig(maxHr: Int, restingHr: Int): HeartRateZoneConfigEntity {
        val hrr = (maxHr - restingHr).coerceAtLeast(30)
        fun karvonen(p: Double) = (restingHr + hrr * p).roundToInt()
        return HeartRateZoneConfigEntity(
            modelType = HrZoneModel.HRR_KARVONEN.name,
            z1MinBpm = karvonen(0.50), z1MaxBpm = karvonen(0.60),
            z2MinBpm = karvonen(0.60) + 1, z2MaxBpm = karvonen(0.70),
            z3MinBpm = karvonen(0.70) + 1, z3MaxBpm = karvonen(0.80),
            z4MinBpm = karvonen(0.80) + 1, z4MaxBpm = karvonen(0.90),
            z5MinBpm = karvonen(0.90) + 1, z5MaxBpm = maxHr,
            referenceMaxHr = maxHr,
            referenceRestingHr = restingHr
        )
    }

    fun computeLthrPercentConfig(lthr: Int, maxHr: Int): HeartRateZoneConfigEntity {
        fun pct(p: Double) = (lthr * p).roundToInt()
        val z1Max = pct(0.81)
        val z2Max = pct(0.89)
        val z3Max = pct(0.93)
        val z4Max = pct(0.99)
        return HeartRateZoneConfigEntity(
            modelType = HrZoneModel.LTHR_PERCENT.name,
            z1MinBpm = pct(0.68), z1MaxBpm = z1Max,
            z2MinBpm = z1Max + 1, z2MaxBpm = z2Max,
            z3MinBpm = z2Max + 1, z3MaxBpm = z3Max,
            z4MinBpm = z3Max + 1, z4MaxBpm = z4Max,
            z5MinBpm = z4Max + 1, z5MaxBpm = maxOf(maxHr, lthr + 10),
            referenceMaxHr = maxHr,
            referenceLthr = lthr
        )
    }

    fun toBands(config: HeartRateZoneConfigEntity): List<HrZoneBand> = listOf(
        HrZoneBand(1, "Z1 恢复区间", config.z1MinBpm, config.z1MaxBpm, "促进循环与主动恢复"),
        HrZoneBand(2, "Z2 有氧耐力", config.z2MinBpm, config.z2MaxBpm, "脂肪氧化与基础耐力"),
        HrZoneBand(3, "Z3 节奏稳态", config.z3MinBpm, config.z3MaxBpm, "有氧效率与巡航配速"),
        HrZoneBand(4, "Z4 乳酸阈值", config.z4MinBpm, config.z4MaxBpm, "提升乳酸清除与半马耐力"),
        HrZoneBand(5, "Z5 最大摄氧", config.z5MinBpm, config.z5MaxBpm, "VO2 Max 与高强度间歇")
    )

    fun estimateRunCalories(weightKg: Double, distanceKm: Double): Int {
        // Standard running energy cost approximation ~ 1.0 kcal/kg/km (reference only, never auto-added to daily intake target)
        return (weightKg * distanceKm * 1.036).roundToInt().coerceAtLeast(0)
    }
}
