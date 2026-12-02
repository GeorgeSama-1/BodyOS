package com.example.data.ingestion

import com.garmin.fit.DateTime
import com.garmin.fit.Decode
import com.garmin.fit.Event
import com.garmin.fit.EventMesg
import com.garmin.fit.EventType
import com.garmin.fit.FileIdMesg
import com.garmin.fit.Fit
import com.garmin.fit.FitRuntimeException
import com.garmin.fit.LapMesg
import com.garmin.fit.Manufacturer
import com.garmin.fit.MesgBroadcaster
import com.garmin.fit.RecordMesg
import com.garmin.fit.SessionMesg
import com.garmin.fit.Sport
import com.garmin.fit.SubSport
import java.io.ByteArrayInputStream
import java.util.TimeZone
import kotlin.math.abs
import kotlin.math.roundToInt

/**
 * Official Garmin FIT SDK (com.garmin:fit) wrapper for binary `.fit` files exported from
 * COROS, Garmin, Suunto, Polar, etc.
 *
 * Design guarantees:
 * - Bounded input size (MAX_FIT_BYTES = 25 MB) to protect memory on mobile devices.
 * - Strictly separates timerDurationSec, elapsedDurationSec, and movingDurationSec.
 * - Unknown / developer fields never crash decoding.
 * - Missing sensor fields remain `null` (never coerced to 0).
 * - GPS coordinates stay strictly in `CanonicalRunningDetail.gpsTrackLocal` (local-only).
 * - Never writes directly to Room DAOs; emits `CanonicalWorkoutRecord` for `ImportRepository`.
 */
class FitFileParser {

    companion object {
        const val MAX_FIT_BYTES = 25 * 1024 * 1024 // 25 MB safety limit
        private const val SEMICIRCLES_TO_DEGREES = 180.0 / 2147483648.0
        private const val MAX_SERIES_POINTS = 240
        private const val MAX_GPS_POINTS = 600
    }

    data class FitParseOutput(
        val records: List<CanonicalWorkoutRecord>,
        val warnings: List<String> = emptyList()
    )

    fun parse(
        fileName: String,
        bytes: ByteArray,
        hrZoneBounds: List<IntRange>? = null
    ): Result<FitParseOutput> = runCatching {
        if (bytes.isEmpty()) {
            throw IllegalArgumentException("FIT 文件为空")
        }
        if (bytes.size > MAX_FIT_BYTES) {
            throw IllegalArgumentException("FIT 文件超过 25MB 大小限制")
        }

        val decode = Decode()
        val isIntegrityValid = runCatching {
            decode.checkFileIntegrity(ByteArrayInputStream(bytes))
        }.getOrElse { ex ->
            throw IllegalArgumentException("FIT 文件头或校验和损坏: ${ex.message ?: "格式无效"}")
        }

        val warnings = mutableListOf<String>()
        if (!isIntegrityValid) {
            // Some third-party watches write truncated CRC tails; still attempt tolerant decode and warn user
            warnings += "FIT CRC 校验未完全通过，已尝试容错解析"
        }

        val fileHash = DataNormalizer.sha256Hex(bytes)
        val broadcaster = MesgBroadcaster(decode)

        var manufacturerName: String? = null
        var productName: String? = null
        var fileSerialNumber: Long? = null
        var fileTimeCreatedMs: Long? = null

        val sessions = mutableListOf<SessionMesg>()
        val laps = mutableListOf<LapMesg>()
        val rawRecords = mutableListOf<RawFitSample>()
        val rawPauseTimestamps = mutableListOf<Pair<Long, Long>>()
        var firstTimestampMs: Long? = null
        var activePauseStartMs: Long? = null
        var developerFieldCount = 0

        broadcaster.addListener { mesg: FileIdMesg ->
            mesg.manufacturer?.let { mfr ->
                manufacturerName = resolveManufacturerName(mfr)
            }
            mesg.productName?.takeIf { it.isNotBlank() }?.let { productName = it }
                ?: mesg.garminProduct?.let { productName = "Product #$it" }
            mesg.serialNumber?.let { fileSerialNumber = it }
            mesg.timeCreated?.let { fileTimeCreatedMs = fitDateTimeToEpochMs(it) }
        }

        broadcaster.addListener { mesg: SessionMesg ->
            sessions += mesg
            developerFieldCount += mesg.developerFields.count()
        }

        broadcaster.addListener { mesg: LapMesg ->
            laps += mesg
        }

        broadcaster.addListener { mesg: EventMesg ->
            if (mesg.event == Event.TIMER) {
                val tsMs = mesg.timestamp?.let { fitDateTimeToEpochMs(it) } ?: return@addListener
                when (mesg.eventType) {
                    EventType.STOP, EventType.STOP_ALL -> {
                        if (activePauseStartMs == null) activePauseStartMs = tsMs
                    }
                    EventType.START -> {
                        val startPause = activePauseStartMs
                        if (startPause != null && tsMs > startPause) {
                            rawPauseTimestamps += startPause to tsMs
                        }
                        activePauseStartMs = null
                    }
                    else -> Unit
                }
            }
        }

        broadcaster.addListener { mesg: RecordMesg ->
            val tsMs = mesg.timestamp?.let { fitDateTimeToEpochMs(it) }
            if (tsMs != null && firstTimestampMs == null) {
                firstTimestampMs = tsMs
            }
            val elapsedSec = if (tsMs != null && firstTimestampMs != null) {
                ((tsMs - firstTimestampMs!!) / 1000L).toInt().coerceAtLeast(0)
            } else {
                rawRecords.size
            }

            val speedMps = mesg.enhancedSpeed?.toDouble()
                ?: mesg.speed?.toDouble()
            val altitudeM = mesg.enhancedAltitude?.toDouble()
                ?: mesg.altitude?.toDouble()
            val lat = mesg.positionLat?.takeIf { it != Fit.SINT32_INVALID }?.let { it * SEMICIRCLES_TO_DEGREES }
            val lon = mesg.positionLong?.takeIf { it != Fit.SINT32_INVALID }?.let { it * SEMICIRCLES_TO_DEGREES }
            val hr = mesg.heartRate?.toInt()?.takeIf { it in 30..240 }
            val cadenceSpm = mesg.cadence?.toInt()?.takeIf { it > 0 }?.let { rawCad ->
                val frac = mesg.fractionalCadence?.toDouble() ?: 0.0
                val combined = rawCad + frac
                // FIT running cadence is strides/cycles per minute (half of SPM)
                if (combined in 40.0..130.0) (combined * 2.0).roundToInt() else combined.roundToInt()
            }
            val powerW = mesg.power?.takeIf { it in 20..2000 }
            val distM = mesg.distance?.toDouble()?.takeIf { it.isFinite() && it >= 0.0 }

            rawRecords += RawFitSample(
                elapsedSec = elapsedSec,
                distanceMeters = distM,
                speedMps = speedMps?.takeIf { it.isFinite() && it > 0.05 && it < 15.0 },
                hrBpm = hr,
                cadenceSpm = cadenceSpm,
                powerWatts = powerW,
                altitudeM = altitudeM?.takeIf { it.isFinite() && it in -500.0..9000.0 },
                lat = lat?.takeIf { it in -90.0..90.0 },
                lon = lon?.takeIf { it in -180.0..180.0 }
            )
            developerFieldCount += mesg.developerFields.count()
        }

        try {
            decode.read(ByteArrayInputStream(bytes), broadcaster, broadcaster)
        } catch (ex: FitRuntimeException) {
            if (sessions.isEmpty() && rawRecords.isEmpty()) {
                throw IllegalArgumentException("FIT 文件解析失败或已截断: ${ex.message ?: "损坏的二进制流"}")
            } else {
                warnings += "FIT 文件尾部不完整，已保留已解析的部分数据"
            }
        }

        if (sessions.isEmpty() && rawRecords.size < 2) {
            throw IllegalArgumentException("FIT 文件中未找到有效的运动会话或轨迹数据")
        }

        val tzOffsetSec = TimeZone.getDefault().rawOffset / 1000
        val deviceLabel = listOfNotNull(manufacturerName, productName)
            .joinToString(" ")
            .ifBlank { null }
        val baseTimeForPauses = sessions.firstOrNull()?.startTime?.let { fitDateTimeToEpochMs(it) }
            ?: firstTimestampMs
            ?: fileTimeCreatedMs
            ?: 0L
        val pauseEvents = rawPauseTimestamps.map { (pStart, pEnd) ->
            PauseEventPoint(
                startOffsetSec = ((pStart - baseTimeForPauses) / 1000L).toInt().coerceAtLeast(0),
                endOffsetSec = ((pEnd - baseTimeForPauses) / 1000L).toInt().coerceAtLeast(0),
                eventType = "PAUSE"
            )
        }

        val workoutRecords = if (sessions.isNotEmpty()) {
            sessions.mapIndexed { idx, session ->
                buildWorkoutFromSession(
                    session = session,
                    sessionIndex = idx,
                    fileName = fileName,
                    fileHash = fileHash,
                    fileSerialNumber = fileSerialNumber,
                    fileTimeCreatedMs = fileTimeCreatedMs,
                    deviceLabel = deviceLabel,
                    manufacturerName = manufacturerName,
                    tzOffsetSec = tzOffsetSec,
                    laps = if (sessions.size == 1) laps else emptyList(),
                    samples = if (sessions.size == 1) rawRecords else emptyList(),
                    pauseEvents = if (sessions.size == 1) pauseEvents else emptyList(),
                    hrZoneBounds = hrZoneBounds,
                    warnings = warnings
                )
            }
        } else {
            listOf(
                buildWorkoutFromRecordsOnly(
                    fileName = fileName,
                    fileHash = fileHash,
                    fileTimeCreatedMs = fileTimeCreatedMs ?: firstTimestampMs,
                    deviceLabel = deviceLabel,
                    manufacturerName = manufacturerName,
                    tzOffsetSec = tzOffsetSec,
                    laps = laps,
                    samples = rawRecords,
                    pauseEvents = pauseEvents,
                    hrZoneBounds = hrZoneBounds,
                    warnings = warnings + "FIT 文件缺少 Session 摘要，已从采样记录自动汇总"
                )
            )
        }

        FitParseOutput(records = workoutRecords, warnings = warnings)
    }

    private fun buildWorkoutFromSession(
        session: SessionMesg,
        sessionIndex: Int,
        fileName: String,
        fileHash: String,
        fileSerialNumber: Long?,
        fileTimeCreatedMs: Long?,
        deviceLabel: String?,
        manufacturerName: String?,
        tzOffsetSec: Int,
        laps: List<LapMesg>,
        samples: List<RawFitSample>,
        pauseEvents: List<PauseEventPoint>,
        hrZoneBounds: List<IntRange>?,
        warnings: List<String>
    ): CanonicalWorkoutRecord {
        val startMs = session.startTime?.let { fitDateTimeToEpochMs(it) } ?: fileTimeCreatedMs
        val timerSec = session.totalTimerTime?.toDouble()?.takeIf { it.isFinite() && it > 0 }?.roundToInt()
        val elapsedSec = session.totalElapsedTime?.toDouble()?.takeIf { it.isFinite() && it > 0 }?.roundToInt()
        val movingSec = session.totalMovingTime?.toDouble()?.takeIf { it.isFinite() && it > 0 }?.roundToInt()
        val endMs = session.timestamp?.let { fitDateTimeToEpochMs(it) }
            ?: if (startMs != null && (elapsedSec ?: timerSec) != null) {
                startMs + ((elapsedSec ?: timerSec!!) * 1000L)
            } else null

        val distanceM = session.totalDistance?.toDouble()?.takeIf { it.isFinite() && it > 0 }
            ?: samples.mapNotNull { it.distanceMeters }.maxOrNull()
            ?: computeHaversineDistanceMeters(samples)

        val avgSpeedMps = session.enhancedAvgSpeed?.toDouble()
            ?: session.avgSpeed?.toDouble()

        val avgHr = session.avgHeartRate?.toInt()?.takeIf { it in 30..240 }
            ?: samples.mapNotNull { it.hrBpm }.takeIf { it.isNotEmpty() }?.average()?.roundToInt()
        val maxHr = session.maxHeartRate?.toInt()?.takeIf { it in 30..250 }
            ?: samples.mapNotNull { it.hrBpm }.maxOrNull()

        // FIT running cadence is in cycles/strides per minute (1 cycle = 2 steps)
        val rawSessionCadence = session.avgRunningCadence?.toInt()?.takeIf { it > 0 }
            ?: session.avgCadence?.toInt()?.takeIf { it > 0 }
        val cadenceSpm = rawSessionCadence?.let { rawCad ->
            val frac = session.avgFractionalCadence?.toDouble() ?: 0.0
            val combined = rawCad + frac
            if (combined in 40.0..130.0) (combined * 2.0).roundToInt() else combined.roundToInt()
        } ?: samples.mapNotNull { it.cadenceSpm }.takeIf { it.isNotEmpty() }?.average()?.roundToInt()

        val avgPower = session.avgPower?.takeIf { it in 20..1500 }
            ?: samples.mapNotNull { it.powerWatts }.takeIf { it.isNotEmpty() }?.average()?.roundToInt()
        val maxPower = session.maxPower?.takeIf { it in 20..2500 }
            ?: samples.mapNotNull { it.powerWatts }.maxOrNull()

        val elevGain = session.totalAscent?.takeIf { it >= 0 }
        val elevLoss = session.totalDescent?.takeIf { it >= 0 }
        val calories = session.totalCalories?.takeIf { it > 0 }

        val sportType = mapSportType(session.sport, session.subSport)
        val dateIso = startMs?.let { DataNormalizer.epochToLocalDateIso(it, tzOffsetSec) }
            ?: com.example.domain.engine.DateUtils.todayIso()

        val detail = buildDetail(samples, laps, pauseEvents, startMs, hrZoneBounds)
        val extId = buildString {
            append("fit:")
            append(fileSerialNumber ?: "dev")
            append(":")
            append(startMs ?: fileHash.take(12))
            if (sessionIndex > 0) append(":$sessionIndex")
        }

        val cleanTitle = buildString {
            append(
                when (sportType) {
                    "TRAIL_RUNNING" -> "越野跑"
                    "TREADMILL" -> "跑步机训练"
                    else -> "户外跑步"
                }
            )
            if (!manufacturerName.isNullOrBlank()) append(" ($manufacturerName FIT)")
        }

        return CanonicalWorkoutRecord(
            source = "FIT_IMPORT",
            sourceApp = manufacturerName,
            sourceDevice = deviceLabel,
            externalRecordId = extId,
            fileHash = fileHash,
            sportType = sportType,
            title = cleanTitle,
            dateIso = dateIso,
            startTimeEpochMs = startMs,
            endTimeEpochMs = endMs,
            timezoneOffsetSec = tzOffsetSec,
            distanceMeters = distanceM,
            timerDurationSec = timerSec,
            elapsedDurationSec = elapsedSec,
            movingDurationSec = movingSec,
            avgSpeedMps = avgSpeedMps,
            avgHrBpm = avgHr,
            maxHrBpm = maxHr,
            cadenceRaw = cadenceSpm,
            cadenceUnit = "SPM",
            avgPowerWatts = avgPower,
            maxPowerWatts = maxPower,
            elevationGainM = elevGain,
            elevationLossM = elevLoss,
            deviceCaloriesKcal = calories,
            notes = "FIT 导入 · 文件: $fileName",
            detail = detail,
            rawFileName = fileName,
            warnings = warnings
        )
    }

    private fun buildWorkoutFromRecordsOnly(
        fileName: String,
        fileHash: String,
        fileTimeCreatedMs: Long?,
        deviceLabel: String?,
        manufacturerName: String?,
        tzOffsetSec: Int,
        laps: List<LapMesg>,
        samples: List<RawFitSample>,
        pauseEvents: List<PauseEventPoint>,
        hrZoneBounds: List<IntRange>?,
        warnings: List<String>
    ): CanonicalWorkoutRecord {
        val distanceM = samples.mapNotNull { it.distanceMeters }.maxOrNull()
            ?: computeHaversineDistanceMeters(samples)
        val elapsedSec = samples.maxOfOrNull { it.elapsedSec }?.coerceAtLeast(1) ?: 1
        val pauseTotal = pauseEvents.sumOf { ((it.endOffsetSec ?: it.startOffsetSec) - it.startOffsetSec).coerceAtLeast(0) }
        val timerSec = (elapsedSec - pauseTotal).coerceAtLeast(1)
        val dateIso = fileTimeCreatedMs?.let { DataNormalizer.epochToLocalDateIso(it, tzOffsetSec) }
            ?: com.example.domain.engine.DateUtils.todayIso()

        val avgHr = samples.mapNotNull { it.hrBpm }.takeIf { it.isNotEmpty() }?.average()?.roundToInt()
        val maxHr = samples.mapNotNull { it.hrBpm }.maxOrNull()
        val avgCad = samples.mapNotNull { it.cadenceSpm }.takeIf { it.isNotEmpty() }?.average()?.roundToInt()
        val avgPwr = samples.mapNotNull { it.powerWatts }.takeIf { it.isNotEmpty() }?.average()?.roundToInt()
        val maxPwr = samples.mapNotNull { it.powerWatts }.maxOrNull()
        val (elevGain, elevLoss) = computeElevationDeltas(samples)

        return CanonicalWorkoutRecord(
            source = "FIT_IMPORT",
            sourceApp = manufacturerName,
            sourceDevice = deviceLabel,
            externalRecordId = "fit:rec:${fileTimeCreatedMs ?: fileHash.take(12)}",
            fileHash = fileHash,
            sportType = "RUNNING",
            title = "FIT 跑步导入",
            dateIso = dateIso,
            startTimeEpochMs = fileTimeCreatedMs,
            endTimeEpochMs = fileTimeCreatedMs?.plus(elapsedSec * 1000L),
            timezoneOffsetSec = tzOffsetSec,
            distanceMeters = distanceM,
            timerDurationSec = timerSec,
            elapsedDurationSec = elapsedSec,
            movingDurationSec = timerSec,
            avgHrBpm = avgHr,
            maxHrBpm = maxHr,
            cadenceRaw = avgCad,
            cadenceUnit = "SPM",
            avgPowerWatts = avgPwr,
            maxPowerWatts = maxPwr,
            elevationGainM = elevGain,
            elevationLossM = elevLoss,
            notes = "FIT 采样记录汇总 · 文件: $fileName",
            detail = buildDetail(samples, laps, pauseEvents, fileTimeCreatedMs, hrZoneBounds),
            rawFileName = fileName,
            warnings = warnings
        )
    }

    private fun buildDetail(
        samples: List<RawFitSample>,
        laps: List<LapMesg>,
        pauseEvents: List<PauseEventPoint>,
        sessionStartMs: Long?,
        hrZoneBounds: List<IntRange>?
    ): CanonicalRunningDetail {
        val lapPoints = laps.mapIndexedNotNull { idx, lap ->
            val distM = lap.totalDistance?.toDouble()?.takeIf { it.isFinite() && it >= 0 } ?: 0.0
            val timerSec = lap.totalTimerTime?.toDouble()?.takeIf { it.isFinite() && it > 0 }?.roundToInt() ?: return@mapIndexedNotNull null
            val elapsedSec = lap.totalElapsedTime?.toDouble()?.takeIf { it.isFinite() && it > 0 }?.roundToInt()
            val startOff = if (lap.startTime != null && sessionStartMs != null) {
                ((fitDateTimeToEpochMs(lap.startTime) - sessionStartMs) / 1000L).toInt().coerceAtLeast(0)
            } else 0
            val pace = if (distM >= 50.0) (timerSec / (distM / 1000.0)).roundToInt() else null
            val cad = lap.avgRunningCadence?.toInt()?.takeIf { it > 0 }?.let { if (it in 40..130) it * 2 else it }
            RunningLapPoint(
                lapIndex = idx + 1,
                startOffsetSec = startOff,
                timerDurationSec = timerSec,
                elapsedDurationSec = elapsedSec,
                distanceMeters = distM,
                avgPaceSecPerKm = pace,
                avgHrBpm = lap.avgHeartRate?.toInt()?.takeIf { it in 30..240 },
                maxHrBpm = lap.maxHeartRate?.toInt()?.takeIf { it in 30..250 },
                avgCadenceSpm = cad,
                avgPowerWatts = lap.avgPower?.takeIf { it in 20..1500 },
                elevationGainM = lap.totalAscent?.takeIf { it >= 0 }
            )
        }

        val splits = computeKmSplits(samples, lapPoints)
        val hrSeries = downsample(samples.mapNotNull { s -> s.hrBpm?.let { TelemetryPoint(s.elapsedSec, it.toDouble()) } }, MAX_SERIES_POINTS)
        val paceSeries = downsample(
            samples.mapNotNull { s ->
                val spd = s.speedMps ?: return@mapNotNull null
                if (spd < 0.4) return@mapNotNull null
                val paceSec = (1000.0 / spd).coerceIn(120.0, 1200.0)
                TelemetryPoint(s.elapsedSec, paceSec)
            },
            MAX_SERIES_POINTS
        )
        val cadenceSeries = downsample(samples.mapNotNull { s -> s.cadenceSpm?.let { TelemetryPoint(s.elapsedSec, it.toDouble()) } }, MAX_SERIES_POINTS)
        val powerSeries = downsample(samples.mapNotNull { s -> s.powerWatts?.let { TelemetryPoint(s.elapsedSec, it.toDouble()) } }, MAX_SERIES_POINTS)
        val elevSeries = downsample(samples.mapNotNull { s -> s.altitudeM?.let { TelemetryPoint(s.elapsedSec, it) } }, MAX_SERIES_POINTS)

        val gpsAll = samples.mapNotNull { s ->
            if (s.lat != null && s.lon != null) LocalGpsPoint(s.elapsedSec, s.lat, s.lon, s.altitudeM) else null
        }
        val gpsDownsampled = downsampleList(gpsAll, MAX_GPS_POINTS)

        val hrZoneSeconds = computeHrZoneSeconds(samples, hrZoneBounds)

        return CanonicalRunningDetail(
            splits = splits,
            laps = lapPoints,
            hrSeries = hrSeries,
            paceSeries = paceSeries,
            cadenceSeries = cadenceSeries,
            powerSeries = powerSeries,
            elevationSeries = elevSeries,
            pauseEvents = pauseEvents,
            hrZoneSeconds = hrZoneSeconds,
            gpsTrackLocal = gpsDownsampled,
            startLat = gpsAll.firstOrNull()?.lat,
            startLon = gpsAll.firstOrNull()?.lon
        )
    }

    private fun computeKmSplits(
        samples: List<RawFitSample>,
        fallbackLaps: List<RunningLapPoint>
    ): List<RunningSplitPoint> {
        val withDist = samples.filter { it.distanceMeters != null }
        if (withDist.size < 2) {
            return fallbackLaps.filter { it.distanceMeters >= 200.0 }.mapIndexed { idx, lap ->
                RunningSplitPoint(
                    kmIndex = idx + 1,
                    distanceMeters = lap.distanceMeters,
                    durationSec = lap.timerDurationSec,
                    paceSecPerKm = lap.avgPaceSecPerKm ?: (lap.timerDurationSec / (lap.distanceMeters / 1000.0)).roundToInt(),
                    avgHrBpm = lap.avgHrBpm,
                    avgCadenceSpm = lap.avgCadenceSpm,
                    avgPowerWatts = lap.avgPowerWatts,
                    elevationDeltaM = lap.elevationGainM
                )
            }
        }

        val splits = mutableListOf<RunningSplitPoint>()
        var kmIdx = 1
        var splitStartDist = withDist.first().distanceMeters ?: 0.0
        var splitStartSec = withDist.first().elapsedSec
        var splitStartElev = withDist.first().altitudeM
        val hrBucket = mutableListOf<Int>()
        val cadBucket = mutableListOf<Int>()
        val pwrBucket = mutableListOf<Int>()

        for (i in 1 until withDist.size) {
            val s = withDist[i]
            s.hrBpm?.let { hrBucket += it }
            s.cadenceSpm?.let { cadBucket += it }
            s.powerWatts?.let { pwrBucket += it }
            val dist = s.distanceMeters ?: continue
            val deltaDist = dist - splitStartDist
            if (deltaDist >= 1000.0) {
                val dur = (s.elapsedSec - splitStartSec).coerceAtLeast(1)
                val pace = (dur / (deltaDist / 1000.0)).roundToInt()
                val elevDelta = if (splitStartElev != null && s.altitudeM != null) (s.altitudeM - splitStartElev).roundToInt() else null
                splits += RunningSplitPoint(
                    kmIndex = kmIdx++,
                    distanceMeters = deltaDist,
                    durationSec = dur,
                    paceSecPerKm = pace,
                    avgHrBpm = hrBucket.takeIf { it.isNotEmpty() }?.average()?.roundToInt(),
                    avgCadenceSpm = cadBucket.takeIf { it.isNotEmpty() }?.average()?.roundToInt(),
                    avgPowerWatts = pwrBucket.takeIf { it.isNotEmpty() }?.average()?.roundToInt(),
                    elevationDeltaM = elevDelta
                )
                splitStartDist = dist
                splitStartSec = s.elapsedSec
                splitStartElev = s.altitudeM
                hrBucket.clear()
                cadBucket.clear()
                pwrBucket.clear()
            }
        }

        val last = withDist.last()
        val remDist = (last.distanceMeters ?: splitStartDist) - splitStartDist
        if (remDist >= 100.0) {
            val dur = (last.elapsedSec - splitStartSec).coerceAtLeast(1)
            val pace = (dur / (remDist / 1000.0)).roundToInt()
            val elevDelta = if (splitStartElev != null && last.altitudeM != null) (last.altitudeM - splitStartElev).roundToInt() else null
            splits += RunningSplitPoint(
                kmIndex = kmIdx,
                distanceMeters = remDist,
                durationSec = dur,
                paceSecPerKm = pace,
                avgHrBpm = hrBucket.takeIf { it.isNotEmpty() }?.average()?.roundToInt(),
                avgCadenceSpm = cadBucket.takeIf { it.isNotEmpty() }?.average()?.roundToInt(),
                avgPowerWatts = pwrBucket.takeIf { it.isNotEmpty() }?.average()?.roundToInt(),
                elevationDeltaM = elevDelta
            )
        }
        return splits
    }

    private fun computeHrZoneSeconds(
        samples: List<RawFitSample>,
        customBounds: List<IntRange>?
    ): Map<String, Int> {
        val withHr = samples.filter { it.hrBpm != null }
        if (withHr.size < 2) return emptyMap()
        val bounds = customBounds?.takeIf { it.size == 5 } ?: listOf(
            0..135,
            136..151,
            152..164,
            165..175,
            176..250
        )
        val totals = IntArray(5)
        for (i in 1 until withHr.size) {
            val dt = (withHr[i].elapsedSec - withHr[i - 1].elapsedSec).coerceIn(1, 30)
            val hr = withHr[i].hrBpm ?: continue
            val zoneIdx = bounds.indexOfFirst { hr in it }.let { if (it >= 0) it else if (hr < bounds.first().first) 0 else 4 }
            totals[zoneIdx] += dt
        }
        return mapOf(
            "Z1" to totals[0],
            "Z2" to totals[1],
            "Z3" to totals[2],
            "Z4" to totals[3],
            "Z5" to totals[4]
        )
    }

    private fun computeHaversineDistanceMeters(samples: List<RawFitSample>): Double {
        var total = 0.0
        var prevLat: Double? = null
        var prevLon: Double? = null
        for (s in samples) {
            if (s.lat != null && s.lon != null) {
                if (prevLat != null && prevLon != null) {
                    val dLat = Math.toRadians(s.lat - prevLat)
                    val dLon = Math.toRadians(s.lon - prevLon)
                    val a = kotlin.math.sin(dLat / 2) * kotlin.math.sin(dLat / 2) +
                        kotlin.math.cos(Math.toRadians(prevLat)) * kotlin.math.cos(Math.toRadians(s.lat)) *
                        kotlin.math.sin(dLon / 2) * kotlin.math.sin(dLon / 2)
                    val d = 6371000.0 * 2 * kotlin.math.atan2(kotlin.math.sqrt(a), kotlin.math.sqrt(1 - a))
                    if (d.isFinite() && d < 200.0) total += d
                }
                prevLat = s.lat
                prevLon = s.lon
            }
        }
        return total
    }

    private fun computeElevationDeltas(samples: List<RawFitSample>): Pair<Int?, Int?> {
        val elevs = samples.mapNotNull { it.altitudeM }
        if (elevs.size < 2) return null to null
        var gain = 0.0
        var loss = 0.0
        for (i in 1 until elevs.size) {
            val delta = elevs[i] - elevs[i - 1]
            if (abs(delta) < 30.0) {
                if (delta > 0) gain += delta else loss += -delta
            }
        }
        return gain.roundToInt() to loss.roundToInt()
    }

    private fun downsample(points: List<TelemetryPoint>, maxPoints: Int): List<TelemetryPoint> =
        downsampleList(points, maxPoints)

    private fun <T> downsampleList(points: List<T>, maxPoints: Int): List<T> {
        if (points.size <= maxPoints) return points
        val step = (points.size - 1).toDouble() / (maxPoints - 1).toDouble()
        return (0 until maxPoints).map { idx ->
            points[(idx * step).roundToInt().coerceIn(0, points.lastIndex)]
        }
    }

    private fun fitDateTimeToEpochMs(dt: DateTime): Long = dt.date.time

    private fun mapSportType(sport: Sport?, subSport: SubSport?): String = when {
        subSport == SubSport.TRAIL -> "TRAIL_RUNNING"
        subSport == SubSport.TREADMILL || subSport == SubSport.INDOOR_RUNNING -> "TREADMILL"
        sport == Sport.RUNNING || sport == null -> "RUNNING"
        else -> sport.name
    }

    private fun resolveManufacturerName(manufacturerId: Int): String = when (manufacturerId) {
        Manufacturer.GARMIN -> "Garmin"
        Manufacturer.COROS -> "COROS"
        Manufacturer.SUUNTO -> "Suunto"
        Manufacturer.POLAR_ELECTRO -> "Polar"
        Manufacturer.WAHOO_FITNESS -> "Wahoo"
        Manufacturer.HUAWEI -> "Huawei"
        255 -> "Development"
        else -> "Device #$manufacturerId"
    }

    private data class RawFitSample(
        val elapsedSec: Int,
        val distanceMeters: Double?,
        val speedMps: Double?,
        val hrBpm: Int?,
        val cadenceSpm: Int?,
        val powerWatts: Int?,
        val altitudeM: Double?,
        val lat: Double?,
        val lon: Double?
    )
}
