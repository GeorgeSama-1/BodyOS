package com.example.data.healthconnect

import android.content.Context
import android.os.Build
import androidx.annotation.RequiresApi
import androidx.health.connect.client.HealthConnectClient
import androidx.health.connect.client.changes.DeletionChange
import androidx.health.connect.client.changes.UpsertionChange
import androidx.health.connect.client.permission.HealthPermission
import androidx.health.connect.client.records.ActiveCaloriesBurnedRecord
import androidx.health.connect.client.records.DistanceRecord
import androidx.health.connect.client.records.ExerciseSessionRecord
import androidx.health.connect.client.records.HeartRateRecord
import androidx.health.connect.client.records.Record
import androidx.health.connect.client.records.RestingHeartRateRecord
import androidx.health.connect.client.records.SleepSessionRecord
import androidx.health.connect.client.records.SpeedRecord
import androidx.health.connect.client.records.StepsRecord
import androidx.health.connect.client.records.WeightRecord
import androidx.health.connect.client.request.AggregateRequest
import androidx.health.connect.client.request.ChangesTokenRequest
import androidx.health.connect.client.request.ReadRecordsRequest
import androidx.health.connect.client.time.TimeRangeFilter
import com.example.data.ingestion.CanonicalBodyMetricRecord
import com.example.data.ingestion.CanonicalWorkoutRecord
import com.example.data.ingestion.DataNormalizer
import java.time.Instant
import java.time.ZoneId
import kotlin.math.roundToInt
import kotlin.reflect.KClass

/**
 * Production AndroidX Health Connect client wrapper.
 * Strictly guarded by API level (Android 8.0+ / SDK 26+ for java.time & SDK 28+ for Health Connect)
 * so the app keeps minSdk=24 cleanly without crashes on older devices.
 */
class AndroidHealthConnectGateway(
    private val context: Context
) : HealthConnectGateway {

    override fun checkAvailability(): HealthConnectAvailability {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.P) {
            return HealthConnectAvailability.NOT_SUPPORTED
        }
        return runCatching {
            when (HealthConnectClient.getSdkStatus(context)) {
                HealthConnectClient.SDK_AVAILABLE -> HealthConnectAvailability.AVAILABLE
                HealthConnectClient.SDK_UNAVAILABLE_PROVIDER_UPDATE_REQUIRED -> HealthConnectAvailability.UPDATE_REQUIRED
                else -> HealthConnectAvailability.NOT_SUPPORTED
            }
        }.getOrDefault(HealthConnectAvailability.NOT_SUPPORTED)
    }

    override fun allReadPermissions(): Set<String> = setOf(
        HealthPermission.getReadPermission(StepsRecord::class),
        HealthPermission.getReadPermission(SleepSessionRecord::class),
        HealthPermission.getReadPermission(RestingHeartRateRecord::class),
        HealthPermission.getReadPermission(HeartRateRecord::class),
        HealthPermission.getReadPermission(ExerciseSessionRecord::class),
        HealthPermission.getReadPermission(DistanceRecord::class),
        HealthPermission.getReadPermission(SpeedRecord::class),
        HealthPermission.getReadPermission(ActiveCaloriesBurnedRecord::class),
        HealthPermission.getReadPermission(WeightRecord::class)
    )

    override suspend fun getGrantedPermissions(): Set<String> {
        if (checkAvailability() != HealthConnectAvailability.AVAILABLE) return emptySet()
        return runCatching {
            HealthConnectClient.getOrCreate(context).permissionController.getGrantedPermissions()
        }.getOrDefault(emptySet())
    }

    override suspend fun getChangesToken(type: HealthConnectDataType): String? {
        if (checkAvailability() != HealthConnectAvailability.AVAILABLE) return null
        val client = HealthConnectClient.getOrCreate(context)
        val recordTypes: Set<KClass<out Record>> = when (type) {
            HealthConnectDataType.EXERCISE -> setOf(ExerciseSessionRecord::class)
            HealthConnectDataType.STEPS -> setOf(StepsRecord::class)
            HealthConnectDataType.SLEEP -> setOf(SleepSessionRecord::class)
            HealthConnectDataType.RESTING_HR -> setOf(RestingHeartRateRecord::class)
            HealthConnectDataType.WEIGHT -> setOf(WeightRecord::class)
        }
        return client.getChangesToken(ChangesTokenRequest(recordTypes = recordTypes))
    }

    override suspend fun getChanges(type: HealthConnectDataType, token: String): HcChangesPage {
        if (checkAvailability() != HealthConnectAvailability.AVAILABLE || Build.VERSION.SDK_INT < Build.VERSION_CODES.O) {
            return HcChangesPage(nextChangesToken = token)
        }
        return getChangesApi26(type, token)
    }

    override suspend fun readFullWindow(
        type: HealthConnectDataType,
        startEpochMs: Long,
        endEpochMs: Long
    ): HcFullReadResult {
        if (checkAvailability() != HealthConnectAvailability.AVAILABLE || Build.VERSION.SDK_INT < Build.VERSION_CODES.O) {
            return HcFullReadResult()
        }
        return readFullWindowApi26(type, startEpochMs, endEpochMs)
    }

    @RequiresApi(Build.VERSION_CODES.O)
    private suspend fun getChangesApi26(type: HealthConnectDataType, token: String): HcChangesPage {
        val client = HealthConnectClient.getOrCreate(context)
        val response = client.getChanges(token)
        if (response.changesTokenExpired) {
            return HcChangesPage(changesTokenExpired = true)
        }

        val workouts = mutableListOf<CanonicalWorkoutRecord>()
        val bodyMetrics = mutableListOf<CanonicalBodyMetricRecord>()
        val deletedIds = mutableListOf<String>()
        val stepDatesToAggregate = mutableSetOf<String>()

        for (change in response.changes) {
            when (change) {
                is DeletionChange -> deletedIds += change.recordId
                is UpsertionChange -> {
                    when (val rec = change.record) {
                        is ExerciseSessionRecord -> mapExerciseSession(client, rec)?.let { workouts += it }
                        is WeightRecord -> bodyMetrics += mapWeightRecord(rec)
                        is RestingHeartRateRecord -> bodyMetrics += mapRestingHrRecord(rec)
                        is SleepSessionRecord -> bodyMetrics += mapSleepRecord(rec)
                        is StepsRecord -> {
                            val dateIso = instantToDateIso(rec.endTime)
                            stepDatesToAggregate += dateIso
                        }
                    }
                }
            }
        }

        // For changed step days, use Health Connect aggregate() to prevent multi-device double counting
        for (dateIso in stepDatesToAggregate) {
            aggregateStepsForDate(client, dateIso)?.let { bodyMetrics += it }
        }

        return HcChangesPage(
            workouts = workouts,
            bodyMetrics = bodyMetrics,
            deletedRecordIds = deletedIds,
            nextChangesToken = response.nextChangesToken,
            hasMore = response.hasMore,
            changesTokenExpired = false
        )
    }

    @RequiresApi(Build.VERSION_CODES.O)
    private suspend fun readFullWindowApi26(
        type: HealthConnectDataType,
        startEpochMs: Long,
        endEpochMs: Long
    ): HcFullReadResult {
        val client = HealthConnectClient.getOrCreate(context)
        val start = Instant.ofEpochMilli(startEpochMs)
        val end = Instant.ofEpochMilli(endEpochMs)
        val range = TimeRangeFilter.between(start, end)

        return when (type) {
            HealthConnectDataType.EXERCISE -> {
                val res = client.readRecords(ReadRecordsRequest(ExerciseSessionRecord::class, timeRangeFilter = range))
                val workouts = res.records.mapNotNull { mapExerciseSession(client, it) }
                HcFullReadResult(workouts = workouts)
            }
            HealthConnectDataType.WEIGHT -> {
                val res = client.readRecords(ReadRecordsRequest(WeightRecord::class, timeRangeFilter = range))
                HcFullReadResult(bodyMetrics = res.records.map { mapWeightRecord(it) })
            }
            HealthConnectDataType.RESTING_HR -> {
                val res = client.readRecords(ReadRecordsRequest(RestingHeartRateRecord::class, timeRangeFilter = range))
                HcFullReadResult(bodyMetrics = res.records.map { mapRestingHrRecord(it) })
            }
            HealthConnectDataType.SLEEP -> {
                val res = client.readRecords(ReadRecordsRequest(SleepSessionRecord::class, timeRangeFilter = range))
                val byDate = res.records.groupBy { instantToDateIso(it.endTime) }
                val metrics = byDate.map { (dateIso, sessions) ->
                    val totalHours = sessions.sumOf {
                        (it.endTime.toEpochMilli() - it.startTime.toEpochMilli()).coerceAtLeast(0L)
                    } / 3_600_000.0
                    val first = sessions.first()
                    CanonicalBodyMetricRecord(
                        source = "HEALTH_CONNECT",
                        sourceApp = first.metadata.dataOrigin.packageName,
                        externalRecordId = first.metadata.id,
                        dateIso = dateIso,
                        recordedAtEpochMs = first.endTime.toEpochMilli(),
                        sleepHours = (totalHours * 100.0).roundToInt() / 100.0
                    )
                }
                HcFullReadResult(bodyMetrics = metrics)
            }
            HealthConnectDataType.STEPS -> {
                // Aggregate day by day using Health Connect's deduplicated COUNT_TOTAL
                val metrics = mutableListOf<CanonicalBodyMetricRecord>()
                val zone = ZoneId.systemDefault()
                var dayCursor = start.atZone(zone).toLocalDate()
                val endDate = end.atZone(zone).toLocalDate()
                while (!dayCursor.isAfter(endDate)) {
                    val dateIso = dayCursor.toString()
                    aggregateStepsForDate(client, dateIso)?.let { metrics += it }
                    dayCursor = dayCursor.plusDays(1)
                }
                HcFullReadResult(bodyMetrics = metrics)
            }
        }
    }

    @RequiresApi(Build.VERSION_CODES.O)
    private suspend fun aggregateStepsForDate(
        client: HealthConnectClient,
        dateIso: String
    ): CanonicalBodyMetricRecord? {
        return runCatching {
            val zone = ZoneId.systemDefault()
            val localDate = java.time.LocalDate.parse(dateIso)
            val start = localDate.atStartOfDay(zone).toInstant()
            val end = localDate.plusDays(1).atStartOfDay(zone).toInstant()
            val agg = client.aggregate(
                AggregateRequest(
                    metrics = setOf(StepsRecord.COUNT_TOTAL),
                    timeRangeFilter = TimeRangeFilter.between(start, end)
                )
            )
            val totalSteps = agg[StepsRecord.COUNT_TOTAL]?.toInt() ?: return null
            if (totalSteps <= 0) return null
            CanonicalBodyMetricRecord(
                source = "HEALTH_CONNECT",
                sourceApp = "Health Connect Aggregated",
                externalRecordId = "hc_steps_$dateIso",
                dateIso = dateIso,
                recordedAtEpochMs = end.toEpochMilli() - 1000L,
                dailySteps = totalSteps
            )
        }.getOrNull()
    }

    @RequiresApi(Build.VERSION_CODES.O)
    private suspend fun mapExerciseSession(
        client: HealthConnectClient,
        session: ExerciseSessionRecord
    ): CanonicalWorkoutRecord? {
        // Focus on running activities
        val isRun = session.exerciseType == ExerciseSessionRecord.EXERCISE_TYPE_RUNNING ||
            session.exerciseType == ExerciseSessionRecord.EXERCISE_TYPE_RUNNING_TREADMILL
        if (!isRun) return null

        val startMs = session.startTime.toEpochMilli()
        val endMs = session.endTime.toEpochMilli()
        val elapsedSec = ((endMs - startMs) / 1000L).toInt().coerceAtLeast(1)
        val range = TimeRangeFilter.between(session.startTime, session.endTime)

        val distMeters = runCatching {
            client.aggregate(
                AggregateRequest(
                    metrics = setOf(DistanceRecord.DISTANCE_TOTAL),
                    timeRangeFilter = range
                )
            )[DistanceRecord.DISTANCE_TOTAL]?.inMeters
        }.getOrNull() ?: 0.0

        val hrRecords = runCatching {
            client.readRecords(ReadRecordsRequest(HeartRateRecord::class, timeRangeFilter = range)).records
        }.getOrDefault(emptyList())
        val hrSamples = hrRecords.flatMap { it.samples }.map { it.beatsPerMinute.toInt() }.filter { it in 30..240 }
        val avgHr = hrSamples.takeIf { it.isNotEmpty() }?.average()?.roundToInt()
        val maxHr = hrSamples.maxOrNull()

        val calories = runCatching {
            client.aggregate(
                AggregateRequest(
                    metrics = setOf(ActiveCaloriesBurnedRecord.ACTIVE_CALORIES_TOTAL),
                    timeRangeFilter = range
                )
            )[ActiveCaloriesBurnedRecord.ACTIVE_CALORIES_TOTAL]?.inKilocalories?.roundToInt()
        }.getOrNull()

        val speedMps = runCatching {
            client.aggregate(
                AggregateRequest(
                    metrics = setOf(SpeedRecord.SPEED_AVG),
                    timeRangeFilter = range
                )
            )[SpeedRecord.SPEED_AVG]?.inMetersPerSecond
        }.getOrNull()

        val tzOffsetSec = session.startZoneOffset?.totalSeconds
        val dateIso = DataNormalizer.epochToLocalDateIso(startMs, tzOffsetSec)
        val sportType = if (session.exerciseType == ExerciseSessionRecord.EXERCISE_TYPE_RUNNING_TREADMILL) {
            "TREADMILL"
        } else "RUNNING"

        return CanonicalWorkoutRecord(
            source = "HEALTH_CONNECT",
            sourceApp = session.metadata.dataOrigin.packageName,
            sourceDevice = session.metadata.device?.model,
            externalRecordId = session.metadata.id,
            externalVersion = session.metadata.clientRecordVersion.toString(),
            sportType = sportType,
            title = session.title?.takeIf { it.isNotBlank() } ?: "Health Connect 跑步",
            dateIso = dateIso,
            startTimeEpochMs = startMs,
            endTimeEpochMs = endMs,
            timezoneOffsetSec = tzOffsetSec,
            distanceMeters = distMeters,
            timerDurationSec = elapsedSec,
            elapsedDurationSec = elapsedSec,
            avgSpeedMps = speedMps,
            avgHrBpm = avgHr,
            maxHrBpm = maxHr,
            deviceCaloriesKcal = calories,
            notes = session.notes ?: ""
        )
    }

    @RequiresApi(Build.VERSION_CODES.O)
    private fun mapWeightRecord(rec: WeightRecord): CanonicalBodyMetricRecord =
        CanonicalBodyMetricRecord(
            source = "HEALTH_CONNECT",
            sourceApp = rec.metadata.dataOrigin.packageName,
            sourceDevice = rec.metadata.device?.model,
            externalRecordId = rec.metadata.id,
            externalVersion = rec.metadata.clientRecordVersion.toString(),
            dateIso = instantToDateIso(rec.time),
            recordedAtEpochMs = rec.time.toEpochMilli(),
            weightKg = rec.weight.inKilograms
        )

    @RequiresApi(Build.VERSION_CODES.O)
    private fun mapRestingHrRecord(rec: RestingHeartRateRecord): CanonicalBodyMetricRecord =
        CanonicalBodyMetricRecord(
            source = "HEALTH_CONNECT",
            sourceApp = rec.metadata.dataOrigin.packageName,
            sourceDevice = rec.metadata.device?.model,
            externalRecordId = rec.metadata.id,
            externalVersion = rec.metadata.clientRecordVersion.toString(),
            dateIso = instantToDateIso(rec.time),
            recordedAtEpochMs = rec.time.toEpochMilli(),
            restingHrBpm = rec.beatsPerMinute.toInt()
        )

    @RequiresApi(Build.VERSION_CODES.O)
    private fun mapSleepRecord(rec: SleepSessionRecord): CanonicalBodyMetricRecord {
        val hours = (rec.endTime.toEpochMilli() - rec.startTime.toEpochMilli()).coerceAtLeast(0L) / 3_600_000.0
        return CanonicalBodyMetricRecord(
            source = "HEALTH_CONNECT",
            sourceApp = rec.metadata.dataOrigin.packageName,
            sourceDevice = rec.metadata.device?.model,
            externalRecordId = rec.metadata.id,
            externalVersion = rec.metadata.clientRecordVersion.toString(),
            dateIso = instantToDateIso(rec.endTime),
            recordedAtEpochMs = rec.endTime.toEpochMilli(),
            sleepHours = (hours * 100.0).roundToInt() / 100.0
        )
    }

    @RequiresApi(Build.VERSION_CODES.O)
    private fun instantToDateIso(instant: Instant): String =
        instant.atZone(ZoneId.systemDefault()).toLocalDate().toString()
}
