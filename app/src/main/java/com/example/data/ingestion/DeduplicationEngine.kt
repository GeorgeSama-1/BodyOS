package com.example.data.ingestion

import com.example.data.local.entity.ExternalSourceLinkEntity
import com.example.data.local.entity.RunningSessionDetailEntity
import com.example.data.local.entity.RunningSessionEntity
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.sin
import kotlin.math.sqrt

data class DeduplicationConfig(
    val strongStartTimeToleranceMs: Long = 5 * 60_000L,      // ±5 min
    val candidateStartTimeToleranceMs: Long = 15 * 60_000L,  // ±15 min
    val strongDistanceRatioTolerance: Double = 0.03,         // ±3%
    val candidateDistanceRatioTolerance: Double = 0.08,      // ±8%
    val strongDurationRatioTolerance: Double = 0.05,         // ±5%
    val candidateDurationRatioTolerance: Double = 0.12,      // ±12%
    val strongGpsStartDistanceM: Double = 150.0,
    val autoMergeScoreThreshold: Double = 0.80,
    val conflictScoreThreshold: Double = 0.50
)

sealed class DeduplicationDecision {
    data object NewRecord : DeduplicationDecision()
    data class ExactMatch(
        val existingRun: RunningSessionEntity,
        val matchedLink: ExternalSourceLinkEntity?,
        val reason: String
    ) : DeduplicationDecision()

    data class Tombstoned(val reason: String) : DeduplicationDecision()

    data class HighConfidenceCrossSourceMatch(
        val existingRun: RunningSessionEntity,
        val score: Double,
        val reason: String
    ) : DeduplicationDecision()

    data class UncertainConflict(
        val existingRun: RunningSessionEntity,
        val score: Double,
        val reason: String
    ) : DeduplicationDecision()
}

/**
 * Deterministic multi-source deduplication engine.
 * - Never matches solely by dateIso (prevents false merging of two separate runs on the same day!).
 * - Distinguishes exact idempotency (externalRecordId / fileHash), high-confidence cross-source merges
 *   (e.g. COROS FIT + Health Connect), and uncertain conflicts (routed to user conflict queue).
 */
class DeduplicationEngine(
    private val config: DeduplicationConfig = DeduplicationConfig()
) {
    fun evaluateWorkout(
        incoming: CanonicalWorkoutRecord,
        existingRuns: List<RunningSessionEntity>,
        existingDetailsByRunId: Map<String, RunningSessionDetailEntity> = emptyMap(),
        exactLinkByExternalId: ExternalSourceLinkEntity? = null,
        exactLinkByFileHash: ExternalSourceLinkEntity? = null,
        isTombstoned: Boolean = false
    ): DeduplicationDecision {
        // 1. Exact link by (source, externalRecordId)
        if (exactLinkByExternalId != null) {
            val matched = existingRuns.firstOrNull { it.id == exactLinkByExternalId.internalEntityId }
            if (matched != null) {
                return DeduplicationDecision.ExactMatch(
                    existingRun = matched,
                    matchedLink = exactLinkByExternalId,
                    reason = "匹配相同外部记录 ID (${exactLinkByExternalId.externalRecordId})"
                )
            }
        }

        // 2. Exact link by fileHash
        if (exactLinkByFileHash != null) {
            val matched = existingRuns.firstOrNull { it.id == exactLinkByFileHash.internalEntityId }
            if (matched != null) {
                return DeduplicationDecision.ExactMatch(
                    existingRun = matched,
                    matchedLink = exactLinkByFileHash,
                    reason = "匹配相同文件哈希 (SHA-256)，避免重复导入"
                )
            }
        }

        // 3. Tombstone check (previously deleted by user)
        if (isTombstoned) {
            return DeduplicationDecision.Tombstoned("该外部记录曾被用户手动删除，自动跳过以防复活")
        }

        // 4. Exact legacy dedupKey check on running_sessions
        val incomingDedupKey = DataNormalizer.buildStableDedupKey(incoming)
        existingRuns.firstOrNull {
            !it.isArchived && (
                (incoming.fileHash != null && it.rawFileHash == incoming.fileHash) ||
                    (incoming.externalRecordId != null && it.externalRecordId == incoming.externalRecordId && it.dataSource == incoming.source) ||
                    (it.dedupKey != null && it.dedupKey == incomingDedupKey)
                )
        }?.let { matched ->
            return DeduplicationDecision.ExactMatch(
                existingRun = matched,
                matchedLink = null,
                reason = "匹配已有记录唯一标识，幂等跳过"
            )
        }

        // 5. Cross-source fuzzy scoring against active runs on same or adjacent date
        val incomingDur = incoming.timerDurationSec
            ?: incoming.movingDurationSec
            ?: incoming.elapsedDurationSec
            ?: 0
        val incomingDistM = incoming.distanceMeters

        var bestRun: RunningSessionEntity? = null
        var bestScore = 0.0
        var bestReason = ""

        for (candidate in existingRuns) {
            if (candidate.isArchived) continue
            val candDistM = candidate.distanceKm * 1000.0
            val candDur = candidate.timerDurationSec ?: candidate.durationSec

            // Fast date filter (must be same date OR startTime within candidateStartTimeToleranceMs)
            val hasBothTimes = incoming.startTimeEpochMs != null && candidate.startTimeEpochMs != null
            val timeDiffMs = if (hasBothTimes) {
                abs(incoming.startTimeEpochMs!! - candidate.startTimeEpochMs!!)
            } else null

            if (hasBothTimes) {
                if (timeDiffMs!! > config.candidateStartTimeToleranceMs) continue
            } else {
                // Without timestamps, require same date AND very close distance + duration (never date-only!)
                if (candidate.dateIso != incoming.dateIso) continue
            }

            val distDiffRatio = if (maxOf(incomingDistM, candDistM) > 0) {
                abs(incomingDistM - candDistM) / maxOf(incomingDistM, candDistM)
            } else 1.0
            if (distDiffRatio > config.candidateDistanceRatioTolerance) continue

            val durDiffRatio = if (maxOf(incomingDur, candDur) > 0) {
                abs(incomingDur - candDur).toDouble() / maxOf(incomingDur, candDur).toDouble()
            } else 1.0
            if (durDiffRatio > config.candidateDurationRatioTolerance) continue

            val reasons = mutableListOf<String>()
            var score = 0.0

            // Time score (weight 0.45 when both have timestamps)
            if (timeDiffMs != null) {
                val timeScore = when {
                    timeDiffMs <= config.strongStartTimeToleranceMs -> {
                        reasons += "开始时间差 ${timeDiffMs / 1000}s"
                        0.45
                    }
                    else -> {
                        reasons += "开始时间差 ${timeDiffMs / 60_000}m"
                        0.25
                    }
                }
                score += timeScore
            } else {
                // Without start timestamps, cap max score so two runs on same day without timestamps
                // require near-identical distance & duration, and still prefer conflict review if uncertain
                reasons += "同日记录(无精确开始时间戳)"
                score += 0.22
            }

            // Distance score (weight 0.30)
            score += if (distDiffRatio <= config.strongDistanceRatioTolerance) {
                reasons += "距离偏差 ${(distDiffRatio * 100).toInt()}%"
                0.30
            } else {
                reasons += "距离偏差 ${(distDiffRatio * 100).toInt()}%"
                0.15
            }

            // Duration score (weight 0.20)
            score += if (durDiffRatio <= config.strongDurationRatioTolerance) {
                reasons += "时长偏差 ${(durDiffRatio * 100).toInt()}%"
                0.20
            } else {
                reasons += "时长偏差 ${(durDiffRatio * 100).toInt()}%"
                0.10
            }

            // Optional GPS start proximity bonus (+0.10) or penalty (-0.25 if >1km apart!)
            val candDetail = existingDetailsByRunId[candidate.id]
            val inLat = incoming.detail?.startLat
            val inLon = incoming.detail?.startLon
            if (inLat != null && inLon != null && candDetail?.startLat != null && candDetail.startLon != null) {
                val geoDistM = haversineMeters(inLat, inLon, candDetail.startLat, candDetail.startLon)
                if (geoDistM <= config.strongGpsStartDistanceM) {
                    score += 0.10
                    reasons += "起点GPS接近(${geoDistM.toInt()}m)"
                } else if (geoDistM > 1500.0) {
                    score -= 0.25
                    reasons += "起点GPS相距较远(${geoDistM.toInt()}m)"
                }
            }

            // Bonus if coming from distinct sources (typical COROS FIT + Health Connect cross-source scenario)
            if (candidate.dataSource != incoming.source && timeDiffMs != null && timeDiffMs <= config.strongStartTimeToleranceMs) {
                score += 0.05
            }

            val clampedScore = score.coerceIn(0.0, 1.0)
            if (clampedScore > bestScore) {
                bestScore = clampedScore
                bestRun = candidate
                bestReason = reasons.joinToString(" · ")
            }
        }

        if (bestRun == null) return DeduplicationDecision.NewRecord

        return when {
            bestScore >= config.autoMergeScoreThreshold -> {
                DeduplicationDecision.HighConfidenceCrossSourceMatch(
                    existingRun = bestRun,
                    score = bestScore,
                    reason = bestReason
                )
            }
            bestScore >= config.conflictScoreThreshold -> {
                DeduplicationDecision.UncertainConflict(
                    existingRun = bestRun,
                    score = bestScore,
                    reason = bestReason
                )
            }
            else -> DeduplicationDecision.NewRecord
        }
    }

    private fun haversineMeters(lat1: Double, lon1: Double, lat2: Double, lon2: Double): Double {
        val r = 6371000.0
        val dLat = Math.toRadians(lat2 - lat1)
        val dLon = Math.toRadians(lon2 - lon1)
        val a = sin(dLat / 2) * sin(dLat / 2) +
            cos(Math.toRadians(lat1)) * cos(Math.toRadians(lat2)) *
            sin(dLon / 2) * sin(dLon / 2)
        return r * 2 * atan2(sqrt(a), sqrt(1 - a))
    }
}
