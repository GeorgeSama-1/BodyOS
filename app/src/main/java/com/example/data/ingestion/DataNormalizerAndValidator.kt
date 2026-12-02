package com.example.data.ingestion

import com.example.domain.engine.DateUtils
import java.security.MessageDigest
import kotlin.math.roundToInt

/**
 * Normalizes units across FIT, TCX, GPX, CSV, Health Connect, and Manual inputs into strict internal standards:
 * - Cadence: standardizes running cadence to SPM (steps per minute); if source reports CYCLES_PER_MIN (e.g. FIT single-foot),
 *   converts to SPM = cycles * 2 and records cadenceUnit = "SPM".
 * - Duration: strictly separates timerDurationSec, elapsedDurationSec, and movingDurationSec.
 * - Unknown metrics remain null (never coerced to 0).
 */
object DataNormalizer {

    fun normalizeWorkout(raw: CanonicalWorkoutRecord): CanonicalWorkoutRecord {
        val normalizedCadence = when {
            raw.cadenceRaw == null || raw.cadenceRaw <= 0 -> null
            raw.cadenceUnit.equals("CYCLES_PER_MIN", ignoreCase = true) -> {
                if (raw.cadenceRaw in 40..130) raw.cadenceRaw * 2 else raw.cadenceRaw
            }
            // Defensive normalization for FIT files where single-foot cadence (e.g. 85-95) is unlabeled
            raw.source == "FIT_IMPORT" && raw.cadenceRaw in 50..115 -> raw.cadenceRaw * 2
            else -> raw.cadenceRaw
        }

        val cleanTimer = raw.timerDurationSec?.takeIf { it > 0 }
        val cleanElapsed = raw.elapsedDurationSec?.takeIf { it > 0 }
        val cleanMoving = raw.movingDurationSec?.takeIf { it > 0 }

        val effectiveDuration = cleanTimer ?: cleanMoving ?: cleanElapsed
        val cleanSpeed = raw.avgSpeedMps?.takeIf { it.isFinite() && it > 0.1 && it < 15.0 }
            ?: if (raw.distanceMeters > 0 && effectiveDuration != null && effectiveDuration > 0) {
                raw.distanceMeters / effectiveDuration.toDouble()
            } else null

        val inferredRunType = if (raw.runType.isBlank() || raw.runType == "EASY") {
            inferRunType(raw.distanceMeters / 1000.0, raw.avgHrBpm)
        } else raw.runType

        val safeDateIso = raw.dateIso.ifBlank {
            raw.startTimeEpochMs?.let { epochToLocalDateIso(it, raw.timezoneOffsetSec) } ?: DateUtils.todayIso()
        }

        return raw.copy(
            dateIso = safeDateIso,
            runType = inferredRunType,
            timerDurationSec = cleanTimer,
            elapsedDurationSec = cleanElapsed,
            movingDurationSec = cleanMoving,
            avgSpeedMps = cleanSpeed,
            avgHrBpm = raw.avgHrBpm?.takeIf { it in 30..240 },
            maxHrBpm = raw.maxHrBpm?.takeIf { it in 30..250 },
            cadenceRaw = normalizedCadence?.takeIf { it in 80..260 },
            cadenceUnit = "SPM",
            avgPowerWatts = raw.avgPowerWatts?.takeIf { it in 20..1500 },
            maxPowerWatts = raw.maxPowerWatts?.takeIf { it in 20..2500 },
            elevationGainM = raw.elevationGainM?.takeIf { it >= 0 && it < 15000 },
            elevationLossM = raw.elevationLossM?.takeIf { it >= 0 && it < 15000 },
            deviceCaloriesKcal = raw.deviceCaloriesKcal?.takeIf { it in 1..20000 },
            rpe = raw.rpe?.takeIf { it.isFinite() && it in 1.0..10.0 }
        )
    }

    fun normalizeBodyMetric(raw: CanonicalBodyMetricRecord): CanonicalBodyMetricRecord {
        return raw.copy(
            dateIso = raw.dateIso.ifBlank { DateUtils.todayIso() },
            weightKg = raw.weightKg?.takeIf { it.isFinite() && it in 25.0..300.0 }?.let { (it * 100.0).roundToInt() / 100.0 },
            restingHrBpm = raw.restingHrBpm?.takeIf { it in 25..180 },
            sleepHours = raw.sleepHours?.takeIf { it.isFinite() && it in 0.25..24.0 }?.let { (it * 100.0).roundToInt() / 100.0 },
            dailySteps = raw.dailySteps?.takeIf { it in 0..200_000 }
        )
    }

    fun sha256Hex(bytes: ByteArray): String {
        val digest = MessageDigest.getInstance("SHA-256").digest(bytes)
        return digest.joinToString("") { "%02x".format(it) }
    }

    fun buildStableDedupKey(record: CanonicalWorkoutRecord): String {
        val dur = record.timerDurationSec ?: record.movingDurationSec ?: record.elapsedDurationSec ?: 0
        val distBucket = (record.distanceMeters / 50.0).roundToInt()
        val timeBucket = record.startTimeEpochMs?.let { it / 60_000L } ?: 0L
        return "${record.source}_${record.dateIso}_${timeBucket}_${distBucket}_${dur / 10}"
    }

    fun epochToLocalDateIso(epochMs: Long, tzOffsetSec: Int?): String {
        val adjustedMs = epochMs + ((tzOffsetSec ?: 0) * 1000L)
        val daysSinceEpoch = Math.floorDiv(adjustedMs, 86_400_000L)
        return DateUtils.fromEpochDay(daysSinceEpoch)
    }

    private fun inferRunType(distanceKm: Double, avgHr: Int?): String = when {
        distanceKm >= 16.0 -> "LONG_SLOW"
        avgHr != null && avgHr >= 170 -> "LACTATE_THRESHOLD"
        avgHr != null && avgHr < 142 -> "RECOVERY"
        else -> "EASY"
    }
}

object DataValidator {

    fun validateWorkout(raw: CanonicalWorkoutRecord): ValidationResult<CanonicalWorkoutRecord> {
        val normalized = DataNormalizer.normalizeWorkout(raw)
        val errors = mutableListOf<String>()
        val warnings = normalized.warnings.toMutableList()

        if (!normalized.distanceMeters.isFinite() || normalized.distanceMeters < 50.0) {
            errors += "有效距离过短（需至少 50 米）或距离无效"
        }
        if (normalized.distanceMeters > 350_000.0) {
            errors += "单次跑步距离超过合理上限（350 km）"
        }

        val primaryDur = normalized.timerDurationSec
            ?: normalized.movingDurationSec
            ?: normalized.elapsedDurationSec
            ?: 0
        if (primaryDur < 30) {
            errors += "有效运动时长不足 30 秒"
        }
        if (primaryDur > 48 * 3600) {
            errors += "单次运动时长超过 48 小时合理上限"
        }

        if (normalized.distanceMeters >= 50.0 && primaryDur >= 30) {
            val paceSecPerKm = (primaryDur / (normalized.distanceMeters / 1000.0)).roundToInt()
            if (paceSecPerKm < 90 || paceSecPerKm > 3600) {
                warnings += "配速异常 (${paceSecPerKm} 秒/km)，请核对原始文件单位"
            }
        }

        if (normalized.avgHrBpm != null && normalized.maxHrBpm != null && normalized.avgHrBpm > normalized.maxHrBpm) {
            warnings += "平均心率高于最大心率，已保留原始记录待复核"
        }
        if (normalized.startTimeEpochMs != null && normalized.endTimeEpochMs != null &&
            normalized.endTimeEpochMs < normalized.startTimeEpochMs
        ) {
            warnings += "结束时间早于开始时间，已忽略异常结束时间戳"
        }

        return if (errors.isEmpty()) {
            ValidationResult(isValid = true, normalized = normalized, warnings = warnings)
        } else {
            ValidationResult(isValid = false, normalized = null, errors = errors, warnings = warnings)
        }
    }

    fun validateBodyMetric(raw: CanonicalBodyMetricRecord): ValidationResult<CanonicalBodyMetricRecord> {
        val normalized = DataNormalizer.normalizeBodyMetric(raw)
        val hasAnyValue = normalized.weightKg != null ||
            normalized.restingHrBpm != null ||
            normalized.sleepHours != null ||
            normalized.dailySteps != null
        return if (hasAnyValue) {
            ValidationResult(isValid = true, normalized = normalized)
        } else {
            ValidationResult(isValid = false, errors = listOf("未包含有效的身体或恢复指标"))
        }
    }
}
