package com.example.data.ingestion

import com.example.data.local.entity.BodyMeasurementEntity
import com.example.data.local.entity.RunningSessionDetailEntity
import com.example.data.local.entity.RunningSessionEntity
import com.squareup.moshi.Moshi
import com.squareup.moshi.Types
import com.squareup.moshi.kotlin.reflect.KotlinJsonAdapterFactory
import kotlin.math.roundToInt

/**
 * Field-level conflict resolution & user-edit protection engine.
 * Rules:
 * 1. User-modified fields (listed in `userModifiedFieldsCsv`) are NEVER overwritten by subsequent sync/import.
 * 2. Complementary fields from a richer source (e.g. FIT provides cadence/power/splits/laps/elevation/GPS)
 *    fill null/missing slots on an existing record (e.g. Health Connect) while preserving provenance.
 * 3. Source priority for non-user-modified fields:
 *    FIT_IMPORT (100) > TCX_IMPORT (85) > GPX_IMPORT (75) > HEALTH_CONNECT (70) > CSV_IMPORT (60) > MANUAL (50 unless userModified).
 */
class ConflictResolver(
    private val moshi: Moshi = Moshi.Builder().addLast(KotlinJsonAdapterFactory()).build()
) {
    private val mapAdapter = moshi.adapter<Map<String, String>>(
        Types.newParameterizedType(Map::class.java, String::class.java, String::class.java)
    )

    fun sourceRichnessRank(source: String): Int = when (source) {
        "FIT_IMPORT" -> 100
        "TCX_IMPORT" -> 85
        "GPX_IMPORT" -> 75
        "HEALTH_CONNECT" -> 70
        "CSV_IMPORT", "JSON_IMPORT", "FILE_IMPORT" -> 60
        else -> 50
    }

    fun parseModifiedFields(csv: String): Set<String> =
        csv.split(",").map { it.trim() }.filter { it.isNotEmpty() }.toSet()

    fun formatModifiedFields(fields: Set<String>): String =
        fields.map { it.trim() }.filter { it.isNotEmpty() }.sorted().joinToString(",")

    fun mergeRunningSession(
        existing: RunningSessionEntity,
        incoming: CanonicalWorkoutRecord,
        nowMs: Long = System.currentTimeMillis()
    ): RunningSessionEntity {
        val protectedFields = parseModifiedFields(existing.userModifiedFieldsCsv)
        val incomingIsRicher = sourceRichnessRank(incoming.source) >= sourceRichnessRank(existing.dataSource)
        val incomingDistKm = (incoming.distanceMeters / 10.0).roundToInt() / 100.0
        val incomingDurSec = incoming.timerDurationSec
            ?: incoming.movingDurationSec
            ?: incoming.elapsedDurationSec
            ?: existing.durationSec
        val incomingPace = if (incomingDistKm > 0.01 && incomingDurSec > 0) {
            (incomingDurSec / incomingDistKm).roundToInt()
        } else existing.avgPaceSecPerKm

        fun canOverwrite(fieldName: String, currentIsNullOrEmpty: Boolean): Boolean {
            if (fieldName in protectedFields) return false
            if (existing.isUserModified && existing.userModifiedFieldsCsv.isBlank()) {
                // Legacy v3 boolean-only userModified flag protects core fields unless missing
                return currentIsNullOrEmpty
            }
            return currentIsNullOrEmpty || incomingIsRicher
        }

        val mergedDistanceKm = if (canOverwrite("distanceKm", existing.distanceKm <= 0.0) && incomingDistKm > 0.0) {
            incomingDistKm
        } else existing.distanceKm

        val mergedDurationSec = if (canOverwrite("durationSec", existing.durationSec <= 0) && incomingDurSec > 0) {
            incomingDurSec
        } else existing.durationSec

        val mergedPace = if (canOverwrite("avgPaceSecPerKm", existing.avgPaceSecPerKm <= 0) && incomingPace > 0) {
            if (mergedDistanceKm > 0.01) (mergedDurationSec / mergedDistanceKm).roundToInt() else incomingPace
        } else existing.avgPaceSecPerKm

        val mergedTitle = if (canOverwrite("title", existing.title.isBlank() || existing.title == "跑步训练") && incoming.title.isNotBlank()) {
            incoming.title
        } else existing.title

        val mergedRunType = if (canOverwrite("runType", existing.runType.isBlank())) {
            incoming.runType
        } else existing.runType

        val mergedAvgHr = if (incoming.avgHrBpm != null && canOverwrite("avgHrBpm", existing.avgHrBpm == null)) {
            incoming.avgHrBpm
        } else existing.avgHrBpm

        val mergedMaxHr = if (incoming.maxHrBpm != null && canOverwrite("maxHrBpm", existing.maxHrBpm == null)) {
            incoming.maxHrBpm
        } else existing.maxHrBpm

        val mergedCadence = if (incoming.cadenceRaw != null && canOverwrite("cadenceSpm", existing.cadenceSpm == null)) {
            incoming.cadenceRaw
        } else existing.cadenceSpm

        val mergedElevGain = if (incoming.elevationGainM != null && canOverwrite("elevationGainM", existing.elevationGainM == null)) {
            incoming.elevationGainM
        } else existing.elevationGainM

        val mergedElevLoss = if (incoming.elevationLossM != null && canOverwrite("elevationLossM", existing.elevationLossM == null)) {
            incoming.elevationLossM
        } else existing.elevationLossM

        val mergedAvgPower = if (incoming.avgPowerWatts != null && canOverwrite("avgPowerWatts", existing.avgPowerWatts == null)) {
            incoming.avgPowerWatts
        } else existing.avgPowerWatts

        val mergedMaxPower = if (incoming.maxPowerWatts != null && canOverwrite("maxPowerWatts", existing.maxPowerWatts == null)) {
            incoming.maxPowerWatts
        } else existing.maxPowerWatts

        val mergedCalories = if (incoming.deviceCaloriesKcal != null && canOverwrite("deviceCaloriesKcal", existing.deviceCaloriesKcal == null)) {
            incoming.deviceCaloriesKcal
        } else existing.deviceCaloriesKcal

        val mergedRpe = if (incoming.rpe != null && canOverwrite("rpe", existing.rpe == null)) {
            incoming.rpe
        } else existing.rpe

        val mergedNotes = if (incoming.notes.isNotBlank() && canOverwrite("notes", existing.notes.isBlank())) {
            incoming.notes
        } else existing.notes

        return existing.copy(
            title = mergedTitle,
            runType = mergedRunType,
            distanceKm = mergedDistanceKm,
            durationSec = mergedDurationSec,
            avgPaceSecPerKm = mergedPace,
            avgHrBpm = mergedAvgHr,
            maxHrBpm = mergedMaxHr,
            cadenceSpm = mergedCadence,
            elevationGainM = mergedElevGain,
            elevationLossM = mergedElevLoss,
            avgPowerWatts = mergedAvgPower,
            maxPowerWatts = mergedMaxPower,
            deviceCaloriesKcal = mergedCalories,
            estimatedCaloriesKcal = existing.estimatedCaloriesKcal ?: mergedCalories,
            rpe = mergedRpe,
            notes = mergedNotes,
            startTimeEpochMs = existing.startTimeEpochMs ?: incoming.startTimeEpochMs,
            endTimeEpochMs = existing.endTimeEpochMs ?: incoming.endTimeEpochMs,
            timezoneOffsetSec = existing.timezoneOffsetSec ?: incoming.timezoneOffsetSec,
            timerDurationSec = if (incoming.timerDurationSec != null && (existing.timerDurationSec == null || incomingIsRicher)) {
                incoming.timerDurationSec
            } else existing.timerDurationSec,
            elapsedDurationSec = if (incoming.elapsedDurationSec != null && (existing.elapsedDurationSec == null || incomingIsRicher)) {
                incoming.elapsedDurationSec
            } else existing.elapsedDurationSec,
            movingDurationSec = if (incoming.movingDurationSec != null && (existing.movingDurationSec == null || incomingIsRicher)) {
                incoming.movingDurationSec
            } else existing.movingDurationSec,
            dataSource = if (incomingIsRicher) incoming.source else existing.dataSource,
            sourceAppName = existing.sourceAppName ?: incoming.sourceApp,
            sourceDeviceName = if (incoming.sourceDevice != null && (existing.sourceDeviceName == null || incomingIsRicher)) {
                incoming.sourceDevice
            } else existing.sourceDeviceName,
            rawFileHash = existing.rawFileHash ?: incoming.fileHash,
            lastSyncedAt = nowMs,
            syncStatus = "SYNCED",
            updatedAt = nowMs
        )
    }

    fun mergeRunningDetail(
        runId: String,
        existing: RunningSessionDetailEntity?,
        incoming: CanonicalRunningDetail?,
        nowMs: Long = System.currentTimeMillis()
    ): RunningSessionDetailEntity? {
        if (incoming == null) return existing
        val splitJson = moshi.adapter<List<RunningSplitPoint>>(
            Types.newParameterizedType(List::class.java, RunningSplitPoint::class.java)
        ).toJson(incoming.splits)
        val lapJson = moshi.adapter<List<RunningLapPoint>>(
            Types.newParameterizedType(List::class.java, RunningLapPoint::class.java)
        ).toJson(incoming.laps)
        val seriesAdapter = moshi.adapter<List<TelemetryPoint>>(
            Types.newParameterizedType(List::class.java, TelemetryPoint::class.java)
        )
        val pauseAdapter = moshi.adapter<List<PauseEventPoint>>(
            Types.newParameterizedType(List::class.java, PauseEventPoint::class.java)
        )
        val gpsAdapter = moshi.adapter<List<LocalGpsPoint>>(
            Types.newParameterizedType(List::class.java, LocalGpsPoint::class.java)
        )
        val zoneAdapter = moshi.adapter<Map<String, Int>>(
            Types.newParameterizedType(Map::class.java, String::class.java, Integer::class.javaObjectType)
        )

        val hrJson = seriesAdapter.toJson(incoming.hrSeries)
        val paceJson = seriesAdapter.toJson(incoming.paceSeries)
        val cadJson = seriesAdapter.toJson(incoming.cadenceSeries)
        val pwrJson = seriesAdapter.toJson(incoming.powerSeries)
        val elevJson = seriesAdapter.toJson(incoming.elevationSeries)
        val pauseJson = pauseAdapter.toJson(incoming.pauseEvents)
        val zoneJson = zoneAdapter.toJson(incoming.hrZoneSeconds)
        val gpsJson = if (incoming.gpsTrackLocal.isNotEmpty()) gpsAdapter.toJson(incoming.gpsTrackLocal) else null

        if (existing == null) {
            return RunningSessionDetailEntity(
                runningSessionId = runId,
                splitsJson = splitJson,
                lapsJson = lapJson,
                hrSeriesJson = hrJson,
                paceSeriesJson = paceJson,
                cadenceSeriesJson = cadJson,
                powerSeriesJson = pwrJson,
                elevationSeriesJson = elevJson,
                pauseEventsJson = pauseJson,
                hrZoneSecondsJson = zoneJson,
                gpsTrackLocalJson = gpsJson,
                gpsPointCount = incoming.gpsTrackLocal.size,
                hasGpsTrack = incoming.gpsTrackLocal.isNotEmpty(),
                startLat = incoming.startLat,
                startLon = incoming.startLon,
                updatedAt = nowMs
            )
        }

        return existing.copy(
            splitsJson = if (incoming.splits.isNotEmpty()) splitJson else existing.splitsJson,
            lapsJson = if (incoming.laps.isNotEmpty()) lapJson else existing.lapsJson,
            hrSeriesJson = if (incoming.hrSeries.isNotEmpty()) hrJson else existing.hrSeriesJson,
            paceSeriesJson = if (incoming.paceSeries.isNotEmpty()) paceJson else existing.paceSeriesJson,
            cadenceSeriesJson = if (incoming.cadenceSeries.isNotEmpty()) cadJson else existing.cadenceSeriesJson,
            powerSeriesJson = if (incoming.powerSeries.isNotEmpty()) pwrJson else existing.powerSeriesJson,
            elevationSeriesJson = if (incoming.elevationSeries.isNotEmpty()) elevJson else existing.elevationSeriesJson,
            pauseEventsJson = if (incoming.pauseEvents.isNotEmpty()) pauseJson else existing.pauseEventsJson,
            hrZoneSecondsJson = if (incoming.hrZoneSeconds.isNotEmpty()) zoneJson else existing.hrZoneSecondsJson,
            gpsTrackLocalJson = if (incoming.gpsTrackLocal.isNotEmpty()) gpsJson else existing.gpsTrackLocalJson,
            gpsPointCount = if (incoming.gpsTrackLocal.isNotEmpty()) incoming.gpsTrackLocal.size else existing.gpsPointCount,
            hasGpsTrack = existing.hasGpsTrack || incoming.gpsTrackLocal.isNotEmpty(),
            startLat = existing.startLat ?: incoming.startLat,
            startLon = existing.startLon ?: incoming.startLon,
            updatedAt = nowMs
        )
    }

    fun mergeBodyMeasurement(
        existing: BodyMeasurementEntity,
        incoming: CanonicalBodyMetricRecord,
        nowMs: Long = System.currentTimeMillis()
    ): BodyMeasurementEntity {
        val protectedFields = parseModifiedFields(existing.userModifiedFieldsCsv)

        fun canUpdate(fieldName: String, existingVal: Any?): Boolean {
            if (fieldName in protectedFields) return false
            if (existing.isUserModified && existing.userModifiedFieldsCsv.isBlank()) {
                return existingVal == null
            }
            return true
        }

        return existing.copy(
            weightKg = if (incoming.weightKg != null && canUpdate("weightKg", existing.weightKg)) incoming.weightKg else existing.weightKg,
            restingHrBpm = if (incoming.restingHrBpm != null && canUpdate("restingHrBpm", existing.restingHrBpm)) incoming.restingHrBpm else existing.restingHrBpm,
            sleepHours = if (incoming.sleepHours != null && canUpdate("sleepHours", existing.sleepHours)) incoming.sleepHours else existing.sleepHours,
            dailySteps = if (incoming.dailySteps != null && canUpdate("dailySteps", existing.dailySteps)) incoming.dailySteps else existing.dailySteps,
            sourceAppName = existing.sourceAppName ?: incoming.sourceApp,
            sourceDeviceName = existing.sourceDeviceName ?: incoming.sourceDevice,
            lastSyncedAt = nowMs,
            syncStatus = "SYNCED",
            updatedAt = nowMs
        )
    }

    /**
     * Records user-edited fields and snapshots their original imported values into `originalFieldValuesJson`
     * so the user can later restore any single field back to its imported value.
     */
    fun applyUserRunEdit(
        original: RunningSessionEntity,
        edited: RunningSessionEntity,
        nowMs: Long = System.currentTimeMillis()
    ): RunningSessionEntity {
        val modified = parseModifiedFields(original.userModifiedFieldsCsv).toMutableSet()
        val originalsMap = runCatching {
            mapAdapter.fromJson(original.originalFieldValuesJson)?.toMutableMap()
        }.getOrNull() ?: mutableMapOf()

        fun checkField(name: String, oldVal: Any?, newVal: Any?) {
            if (oldVal != newVal) {
                modified += name
                if (!originalsMap.containsKey(name) && oldVal != null) {
                    originalsMap[name] = oldVal.toString()
                }
            }
        }

        checkField("title", original.title, edited.title)
        checkField("runType", original.runType, edited.runType)
        checkField("distanceKm", original.distanceKm, edited.distanceKm)
        checkField("durationSec", original.durationSec, edited.durationSec)
        checkField("avgPaceSecPerKm", original.avgPaceSecPerKm, edited.avgPaceSecPerKm)
        checkField("avgHrBpm", original.avgHrBpm, edited.avgHrBpm)
        checkField("maxHrBpm", original.maxHrBpm, edited.maxHrBpm)
        checkField("cadenceSpm", original.cadenceSpm, edited.cadenceSpm)
        checkField("elevationGainM", original.elevationGainM, edited.elevationGainM)
        checkField("avgPowerWatts", original.avgPowerWatts, edited.avgPowerWatts)
        checkField("rpe", original.rpe, edited.rpe)
        checkField("notes", original.notes, edited.notes)

        return edited.copy(
            isUserModified = modified.isNotEmpty() || original.isUserModified,
            userModifiedFieldsCsv = formatModifiedFields(modified),
            originalFieldValuesJson = mapAdapter.toJson(originalsMap),
            updatedAt = nowMs
        )
    }

    fun restoreOriginalRunField(
        current: RunningSessionEntity,
        fieldName: String,
        nowMs: Long = System.currentTimeMillis()
    ): RunningSessionEntity {
        val originalsMap = runCatching {
            mapAdapter.fromJson(current.originalFieldValuesJson)?.toMutableMap()
        }.getOrNull() ?: return current
        val originalStr = originalsMap[fieldName] ?: return current
        val modified = parseModifiedFields(current.userModifiedFieldsCsv).toMutableSet()
        modified.remove(fieldName)
        originalsMap.remove(fieldName)

        val restored = when (fieldName) {
            "title" -> current.copy(title = originalStr)
            "runType" -> current.copy(runType = originalStr)
            "distanceKm" -> current.copy(distanceKm = originalStr.toDoubleOrNull() ?: current.distanceKm)
            "durationSec" -> current.copy(durationSec = originalStr.toIntOrNull() ?: current.durationSec)
            "avgPaceSecPerKm" -> current.copy(avgPaceSecPerKm = originalStr.toIntOrNull() ?: current.avgPaceSecPerKm)
            "avgHrBpm" -> current.copy(avgHrBpm = originalStr.toIntOrNull())
            "maxHrBpm" -> current.copy(maxHrBpm = originalStr.toIntOrNull())
            "cadenceSpm" -> current.copy(cadenceSpm = originalStr.toIntOrNull())
            "elevationGainM" -> current.copy(elevationGainM = originalStr.toIntOrNull())
            "avgPowerWatts" -> current.copy(avgPowerWatts = originalStr.toIntOrNull())
            "rpe" -> current.copy(rpe = originalStr.toDoubleOrNull())
            "notes" -> current.copy(notes = originalStr)
            else -> current
        }

        return restored.copy(
            isUserModified = modified.isNotEmpty(),
            userModifiedFieldsCsv = formatModifiedFields(modified),
            originalFieldValuesJson = mapAdapter.toJson(originalsMap),
            updatedAt = nowMs
        )
    }
}
