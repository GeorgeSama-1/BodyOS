package com.example.data.importexport

import com.example.data.ingestion.CanonicalRunningDetail
import com.example.data.ingestion.CanonicalWorkoutRecord
import com.example.data.ingestion.DataNormalizer
import com.example.data.ingestion.FitFileParser
import com.example.data.ingestion.ImportBatchPreview
import com.example.data.ingestion.ImportCommitSummary
import com.example.data.ingestion.ImportRepository
import com.example.data.ingestion.LocalGpsPoint
import com.example.data.ingestion.RunningLapPoint
import com.example.data.ingestion.TelemetryPoint
import com.example.data.local.dao.RunningDao
import com.example.domain.engine.DateUtils
import java.nio.charset.StandardCharsets
import java.text.SimpleDateFormat
import java.util.Locale
import java.util.TimeZone
import kotlin.math.asin
import kotlin.math.cos
import kotlin.math.pow
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlin.math.sqrt

data class FileImportReport(
    val importedCount: Int,
    val mergedCount: Int = 0,
    val skippedDuplicates: Int,
    val conflictCount: Int = 0,
    val batchId: String? = null,
    val format: String,
    val summary: String
)

data class ParsedFilePayload(
    val fileName: String,
    val format: String,
    val records: List<CanonicalWorkoutRecord>,
    val warnings: List<String> = emptyList()
)

/**
 * Unified offline workout file parser & coordinator supporting FIT (binary), GPX, TCX, and COROS/generic CSV.
 * Parsers NEVER write directly to business tables — all commits route through [ImportRepository].
 */
class WorkoutFileImporter(
    private val runningDao: RunningDao? = null,
    private val importRepository: ImportRepository? = null,
    private val fitFileParser: FitFileParser = FitFileParser()
) {

    fun detectFormat(fileName: String, bytes: ByteArray): String {
        val lower = fileName.lowercase(Locale.US)
        if (lower.endsWith(".fit") || isFitBinaryHeader(bytes)) return "FIT"
        if (lower.endsWith(".gpx")) return "GPX"
        if (lower.endsWith(".tcx")) return "TCX"
        if (lower.endsWith(".csv")) return "CSV"
        val head = bytes.copyOfRange(0, minOf(bytes.size, 512)).toString(StandardCharsets.UTF_8)
        return when {
            head.contains("<gpx", ignoreCase = true) -> "GPX"
            head.contains("<TrainingCenterDatabase", ignoreCase = true) -> "TCX"
            else -> "CSV"
        }
    }

    fun isFitBinaryHeader(bytes: ByteArray): Boolean {
        if (bytes.size < 12) return false
        return bytes[8] == '.'.code.toByte() &&
            bytes[9] == 'F'.code.toByte() &&
            bytes[10] == 'I'.code.toByte() &&
            bytes[11] == 'T'.code.toByte()
    }

    /**
     * Parses a single binary or text workout file into standardized [CanonicalWorkoutRecord] list.
     * Pure read-only operation (safe to run on Dispatchers.IO for preview).
     */
    fun parseBytes(fileName: String, bytes: ByteArray): Result<ParsedFilePayload> = runCatching {
        if (bytes.isEmpty()) throw IllegalArgumentException("文件内容为空")
        if (bytes.size > FitFileParser.MAX_FIT_BYTES) {
            throw IllegalArgumentException("文件超过 25MB 大小限制")
        }
        val format = detectFormat(fileName, bytes)
        val fileHash = DataNormalizer.sha256Hex(bytes)
        when (format) {
            "FIT" -> {
                val out = fitFileParser.parse(fileName, bytes).getOrThrow()
                ParsedFilePayload(fileName, "FIT", out.records, out.warnings)
            }
            "GPX" -> {
                val xml = bytes.toString(StandardCharsets.UTF_8)
                val recs = parseGpxCanonical(xml, fileName, fileHash)
                if (recs.isEmpty()) throw IllegalArgumentException("GPX 文件中未找到有效轨迹点")
                ParsedFilePayload(fileName, "GPX", recs)
            }
            "TCX" -> {
                val xml = bytes.toString(StandardCharsets.UTF_8)
                val recs = parseTcxCanonical(xml, fileName, fileHash)
                if (recs.isEmpty()) throw IllegalArgumentException("TCX 文件中未找到有效运动记录")
                ParsedFilePayload(fileName, "TCX", recs)
            }
            else -> {
                val csv = bytes.toString(StandardCharsets.UTF_8)
                val recs = parseCsvCanonical(csv, fileName, fileHash)
                if (recs.isEmpty()) throw IllegalArgumentException("CSV 文件中未识别到有效跑步记录（需包含日期与距离列）")
                ParsedFilePayload(fileName, "CSV", recs)
            }
        }
    }

    /**
     * Parses multiple files and generates a dry-run preview via [ImportRepository] before writing to Room.
     */
    suspend fun previewFiles(files: List<Pair<String, ByteArray>>): ImportBatchPreview {
        val repo = importRepository ?: error("ImportRepository is required for previewFiles")
        val allRecords = mutableListOf<CanonicalWorkoutRecord>()
        val parseErrors = mutableListOf<String>()
        for ((name, bytes) in files) {
            parseBytes(name, bytes)
                .onSuccess { allRecords += it.records }
                .onFailure { parseErrors += "$name: ${it.message ?: "解析失败"}" }
        }
        return repo.previewWorkoutRecords(allRecords, parseErrors)
    }

    suspend fun commitPreview(preview: ImportBatchPreview): ImportCommitSummary {
        val repo = importRepository ?: error("ImportRepository is required for commitPreview")
        val records = preview.items.map { it.record }
        val fileNames = preview.items.map { it.fileName }.distinct()
        val batchSource = if (preview.items.map { it.record.source }.distinct().size == 1) {
            preview.items.first().record.source
        } else {
            "BATCH_FILE_IMPORT"
        }
        return repo.commitWorkoutRecords(records, batchSource, fileNames)
    }

    suspend fun importBytes(fileName: String, bytes: ByteArray): Result<FileImportReport> = runCatching {
        val repo = importRepository ?: error("ImportRepository is required for importBytes")
        val parsed = parseBytes(fileName, bytes).getOrThrow()
        val summary = repo.commitWorkoutRecords(
            records = parsed.records,
            batchSource = parsed.records.firstOrNull()?.source ?: "FILE_IMPORT",
            fileNames = listOf(fileName)
        )
        FileImportReport(
            importedCount = summary.importedCount,
            mergedCount = summary.mergedCount,
            skippedDuplicates = summary.skippedCount,
            conflictCount = summary.conflictCount,
            batchId = summary.batchId,
            format = parsed.format,
            summary = buildReportSummary(parsed.format, summary)
        )
    }

    /**
     * Backwards-compatible text import API for GPX/TCX/CSV.
     */
    suspend fun importContent(
        fileName: String,
        rawText: String,
        userWeightKg: Double = 80.0
    ): Result<FileImportReport> = runCatching {
        val bytes = rawText.toByteArray(StandardCharsets.UTF_8)
        if (importRepository != null) {
            return@runCatching importBytes(fileName, bytes).getOrThrow()
        }
        // Fallback path only if constructed in legacy unit tests without ImportRepository
        val dao = runningDao ?: error("Neither ImportRepository nor RunningDao was provided")
        val parsed = parseBytes(fileName, bytes).getOrThrow()
        var imported = 0
        var skipped = 0
        for (rec in parsed.records) {
            val norm = DataNormalizer.normalizeWorkout(rec)
            val key = DataNormalizer.buildStableDedupKey(norm)
            if (dao.getRunByDedupKey(key) != null) {
                skipped++
            } else {
                val distKm = (norm.distanceMeters / 10.0).roundToInt() / 100.0
                val dur = norm.timerDurationSec ?: norm.elapsedDurationSec ?: 60
                dao.upsertRun(
                    com.example.data.local.entity.RunningSessionEntity(
                        id = "run_imp_${java.util.UUID.randomUUID().toString().take(8)}",
                        dateIso = norm.dateIso,
                        title = norm.title,
                        runType = norm.runType,
                        distanceKm = distKm,
                        durationSec = dur,
                        avgPaceSecPerKm = (dur / distKm.coerceAtLeast(0.01)).roundToInt(),
                        avgHrBpm = norm.avgHrBpm,
                        maxHrBpm = norm.maxHrBpm,
                        elevationGainM = norm.elevationGainM,
                        estimatedCaloriesKcal = (userWeightKg * distKm * 1.036).roundToInt(),
                        notes = norm.notes,
                        dataSource = norm.source,
                        externalRecordId = norm.externalRecordId,
                        dedupKey = key,
                        importedAt = System.currentTimeMillis(),
                        startTimeEpochMs = norm.startTimeEpochMs,
                        endTimeEpochMs = norm.endTimeEpochMs,
                        timerDurationSec = norm.timerDurationSec,
                        elapsedDurationSec = norm.elapsedDurationSec,
                        rawFileHash = norm.fileHash
                    )
                )
                imported++
            }
        }
        FileImportReport(
            importedCount = imported,
            skippedDuplicates = skipped,
            format = parsed.format,
            summary = "[${parsed.format}] 成功导入 $imported 条跑步记录" + if (skipped > 0) "（跳过 $skipped 条重复记录）" else ""
        )
    }

    internal fun parseGpxCanonical(xml: String, fileName: String, fileHash: String): List<CanonicalWorkoutRecord> {
        val trkptRegex = Regex("<trkpt[^>]*lat=\"([\\d.\\-]+)\"[^>]*lon=\"([\\d.\\-]+)\"[^>]*>(.*?)</trkpt>", setOf(RegexOption.DOT_MATCHES_ALL, RegexOption.IGNORE_CASE))
        val timeRegex = Regex("<time>([^<]+)</time>", RegexOption.IGNORE_CASE)
        val hrRegex = Regex("<(?:[a-z0-9_]+:)?hr>(\\d+)</(?:[a-z0-9_]+:)?hr>", RegexOption.IGNORE_CASE)
        val cadRegex = Regex("<(?:[a-z0-9_]+:)?cad>(\\d+)</(?:[a-z0-9_]+:)?cad>", RegexOption.IGNORE_CASE)
        val eleRegex = Regex("<ele>([\\d.\\-]+)</ele>", RegexOption.IGNORE_CASE)
        val nameRegex = Regex("<name>([^<]+)</name>", RegexOption.IGNORE_CASE)

        val points = trkptRegex.findAll(xml).toList()
        if (points.size < 2) return emptyList()

        var totalDistM = 0.0
        var prevLat: Double? = null
        var prevLon: Double? = null
        var prevEle: Double? = null
        var elevGain = 0.0
        var elevLoss = 0.0
        val hrs = mutableListOf<Int>()
        val cads = mutableListOf<Int>()
        val hrSeries = mutableListOf<TelemetryPoint>()
        val elevSeries = mutableListOf<TelemetryPoint>()
        val gpsTrack = mutableListOf<LocalGpsPoint>()
        var firstTime: String? = null
        var lastTime: String? = null
        var firstEpochMs: Long? = null

        for ((idx, match) in points.withIndex()) {
            val lat = match.groupValues[1].toDoubleOrNull() ?: continue
            val lon = match.groupValues[2].toDoubleOrNull() ?: continue
            val body = match.groupValues[3]
            if (prevLat != null && prevLon != null) {
                totalDistM += haversineKm(prevLat, prevLon, lat, lon) * 1000.0
            }
            prevLat = lat
            prevLon = lon

            val tsStr = timeRegex.find(body)?.groupValues?.get(1)
            val tsMs = tsStr?.let { parseIsoTimestampMs(it) }
            if (tsStr != null) {
                if (firstTime == null) firstTime = tsStr
                lastTime = tsStr
            }
            if (tsMs != null && firstEpochMs == null) firstEpochMs = tsMs
            val elapsedSec = if (tsMs != null && firstEpochMs != null) {
                ((tsMs - firstEpochMs) / 1000L).toInt().coerceAtLeast(0)
            } else idx

            val ele = eleRegex.find(body)?.groupValues?.get(1)?.toDoubleOrNull()
            if (ele != null) {
                if (prevEle != null) {
                    val d = ele - prevEle!!
                    if (d > 0) elevGain += d else elevLoss += -d
                }
                prevEle = ele
                elevSeries += TelemetryPoint(elapsedSec, ele)
            }
            hrRegex.find(body)?.groupValues?.get(1)?.toIntOrNull()?.let { hr ->
                hrs += hr
                hrSeries += TelemetryPoint(elapsedSec, hr.toDouble())
            }
            cadRegex.find(body)?.groupValues?.get(1)?.toIntOrNull()?.let { cad ->
                cads += if (cad in 40..130) cad * 2 else cad
            }
            gpsTrack += LocalGpsPoint(elapsedSec, lat, lon, ele)
        }

        if (totalDistM < 50.0) return emptyList()
        val dateIso = extractIsoDate(firstTime) ?: DateUtils.todayIso()
        val elapsedSec = parseIsoDurationSec(firstTime, lastTime).coerceAtLeast(60)
        val title = nameRegex.find(xml)?.groupValues?.get(1)?.trim()?.ifBlank { "GPX 导入跑步" } ?: "GPX 导入跑步"

        return listOf(
            CanonicalWorkoutRecord(
                source = "GPX_IMPORT",
                externalRecordId = firstTime?.let { "gpx:$it" },
                fileHash = fileHash,
                sportType = "RUNNING",
                title = title,
                dateIso = dateIso,
                startTimeEpochMs = firstEpochMs,
                endTimeEpochMs = firstEpochMs?.plus(elapsedSec * 1000L),
                distanceMeters = totalDistM,
                timerDurationSec = elapsedSec,
                elapsedDurationSec = elapsedSec,
                avgHrBpm = hrs.takeIf { it.isNotEmpty() }?.average()?.roundToInt(),
                maxHrBpm = hrs.maxOrNull(),
                cadenceRaw = cads.takeIf { it.isNotEmpty() }?.average()?.roundToInt(),
                cadenceUnit = "SPM",
                elevationGainM = elevGain.roundToInt().takeIf { it > 0 },
                elevationLossM = elevLoss.roundToInt().takeIf { it > 0 },
                notes = "离线 GPX 文件导入 ($fileName)",
                detail = CanonicalRunningDetail(
                    hrSeries = downsamplePoints(hrSeries, 200),
                    elevationSeries = downsamplePoints(elevSeries, 200),
                    gpsTrackLocal = downsamplePoints(gpsTrack, 500),
                    startLat = gpsTrack.firstOrNull()?.lat,
                    startLon = gpsTrack.firstOrNull()?.lon
                ),
                rawFileName = fileName
            )
        )
    }

    internal fun parseTcxCanonical(xml: String, fileName: String, fileHash: String): List<CanonicalWorkoutRecord> {
        val activityRegex = Regex("<Activity[^>]*>(.*?)</Activity>", setOf(RegexOption.DOT_MATCHES_ALL, RegexOption.IGNORE_CASE))
        val lapRegex = Regex("<Lap[^>]*>(.*?)</Lap>", setOf(RegexOption.DOT_MATCHES_ALL, RegexOption.IGNORE_CASE))
        val idRegex = Regex("<Id>([^<]+)</Id>", RegexOption.IGNORE_CASE)
        val distRegex = Regex("<DistanceMeters>([\\d.]+)</DistanceMeters>", RegexOption.IGNORE_CASE)
        val timeRegex = Regex("<TotalTimeSeconds>([\\d.]+)</TotalTimeSeconds>", RegexOption.IGNORE_CASE)
        val calRegex = Regex("<Calories>(\\d+)</Calories>", RegexOption.IGNORE_CASE)
        val avgHrRegex = Regex("<AverageHeartRateBpm>.*?<Value>(\\d+)</Value>.*?</AverageHeartRateBpm>", setOf(RegexOption.DOT_MATCHES_ALL, RegexOption.IGNORE_CASE))
        val maxHrRegex = Regex("<MaximumHeartRateBpm>.*?<Value>(\\d+)</Value>.*?</MaximumHeartRateBpm>", setOf(RegexOption.DOT_MATCHES_ALL, RegexOption.IGNORE_CASE))

        return activityRegex.findAll(xml).mapIndexedNotNull { actIdx, act ->
            val body = act.groupValues[1]
            val extId = idRegex.find(body)?.groupValues?.get(1)?.trim()
            val startEpochMs = extId?.let { parseIsoTimestampMs(it) }
            val dateIso = extractIsoDate(extId) ?: DateUtils.todayIso()

            val lapMatches = lapRegex.findAll(body).toList()
            val lapPoints = mutableListOf<RunningLapPoint>()
            var offsetSec = 0
            lapMatches.forEachIndexed { idx, lm ->
                val lb = lm.groupValues[1]
                val d = distRegex.find(lb)?.groupValues?.get(1)?.toDoubleOrNull() ?: 0.0
                val t = timeRegex.find(lb)?.groupValues?.get(1)?.toDoubleOrNull()?.roundToInt() ?: 0
                val aHr = avgHrRegex.find(lb)?.groupValues?.get(1)?.toIntOrNull()
                val mHr = maxHrRegex.find(lb)?.groupValues?.get(1)?.toIntOrNull()
                if (t > 0) {
                    lapPoints += RunningLapPoint(
                        lapIndex = idx + 1,
                        startOffsetSec = offsetSec,
                        timerDurationSec = t,
                        distanceMeters = d,
                        avgPaceSecPerKm = if (d >= 50.0) (t / (d / 1000.0)).roundToInt() else null,
                        avgHrBpm = aHr,
                        maxHrBpm = mHr
                    )
                    offsetSec += t
                }
            }

            val totalDistM = if (lapPoints.isNotEmpty()) lapPoints.sumOf { it.distanceMeters }
            else distRegex.findAll(body).mapNotNull { it.groupValues[1].toDoubleOrNull() }.sum()
            val totalSec = if (lapPoints.isNotEmpty()) lapPoints.sumOf { it.timerDurationSec }
            else timeRegex.findAll(body).mapNotNull { it.groupValues[1].toDoubleOrNull() }.sum().roundToInt()

            if (totalDistM < 50.0 || totalSec < 30) return@mapIndexedNotNull null

            val avgHr = avgHrRegex.findAll(body).mapNotNull { it.groupValues[1].toIntOrNull() }.toList()
                .takeIf { it.isNotEmpty() }?.average()?.roundToInt()
            val maxHr = maxHrRegex.findAll(body).mapNotNull { it.groupValues[1].toIntOrNull() }.maxOrNull()
            val calories = calRegex.findAll(body).mapNotNull { it.groupValues[1].toIntOrNull() }.sum().takeIf { it > 0 }

            CanonicalWorkoutRecord(
                source = "TCX_IMPORT",
                externalRecordId = extId?.let { "tcx:$it" } ?: "tcx:$fileHash:$actIdx",
                fileHash = if (actIdx == 0) fileHash else "$fileHash#$actIdx",
                sportType = "RUNNING",
                title = "TCX 导入跑步",
                dateIso = dateIso,
                startTimeEpochMs = startEpochMs,
                endTimeEpochMs = startEpochMs?.plus(totalSec * 1000L),
                distanceMeters = totalDistM,
                timerDurationSec = totalSec,
                elapsedDurationSec = totalSec,
                avgHrBpm = avgHr,
                maxHrBpm = maxHr,
                deviceCaloriesKcal = calories,
                notes = "离线 TCX 文件导入 ($fileName)",
                detail = if (lapPoints.isNotEmpty()) CanonicalRunningDetail(laps = lapPoints) else null,
                rawFileName = fileName
            )
        }.toList()
    }

    internal fun parseCsvCanonical(csv: String, fileName: String, fileHash: String): List<CanonicalWorkoutRecord> {
        val lines = csv.lines().map { it.trim() }.filter { it.isNotEmpty() }
        if (lines.size < 2) return emptyList()
        val headers = lines.first().split(",").map { it.trim().trim('"').lowercase(Locale.US) }

        fun findCol(vararg candidates: String): Int =
            headers.indexOfFirst { h -> candidates.any { c -> h.contains(c) } }

        val dateIdx = findCol("date", "日期", "time", "start")
        val distIdx = findCol("distance", "距离", "km")
        val durIdx = findCol("duration", "时长", "moving", "elapsed")
        val hrIdx = findCol("avg_hr", "avg hr", "平均心率", "heart")
        val maxHrIdx = findCol("max_hr", "max hr", "最大心率")
        val cadIdx = findCol("cadence", "步频")
        val elevIdx = findCol("elevation", "爬升", "ascent")
        val titleIdx = findCol("title", "name", "标题", "活动")
        if (dateIdx < 0 || distIdx < 0) return emptyList()

        return lines.drop(1).mapIndexedNotNull { rowIdx, row ->
            val cols = row.split(",").map { it.trim().trim('"') }
            val dateRaw = cols.getOrNull(dateIdx) ?: return@mapIndexedNotNull null
            val dateIso = extractIsoDate(dateRaw) ?: return@mapIndexedNotNull null
            val distKm = cols.getOrNull(distIdx)?.replace("km", "", ignoreCase = true)?.trim()?.toDoubleOrNull()
                ?: return@mapIndexedNotNull null
            if (distKm <= 0.05) return@mapIndexedNotNull null

            val durSec = cols.getOrNull(durIdx)?.let { parseDurationStringToSec(it) } ?: (distKm * 300).roundToInt()
            val avgHr = cols.getOrNull(hrIdx)?.toDoubleOrNull()?.roundToInt()
            val maxHr = cols.getOrNull(maxHrIdx)?.toDoubleOrNull()?.roundToInt()
            val cadence = cols.getOrNull(cadIdx)?.toDoubleOrNull()?.roundToInt()
            val elev = cols.getOrNull(elevIdx)?.toDoubleOrNull()?.roundToInt()
            val title = cols.getOrNull(titleIdx)?.takeIf { it.isNotBlank() } ?: "CSV 导入跑步"

            CanonicalWorkoutRecord(
                source = "CSV_IMPORT",
                externalRecordId = "csv:$dateRaw:${(distKm * 100).roundToInt()}:$durSec",
                fileHash = "$fileHash#$rowIdx",
                sportType = "RUNNING",
                title = title,
                dateIso = dateIso,
                startTimeEpochMs = parseIsoTimestampMs(dateRaw),
                distanceMeters = distKm * 1000.0,
                timerDurationSec = durSec.coerceAtLeast(30),
                elapsedDurationSec = durSec.coerceAtLeast(30),
                avgHrBpm = avgHr,
                maxHrBpm = maxHr,
                cadenceRaw = cadence,
                cadenceUnit = "SPM",
                elevationGainM = elev,
                notes = "离线 CSV 文件导入 ($fileName)",
                rawFileName = fileName
            )
        }
    }

    private fun buildReportSummary(format: String, s: ImportCommitSummary): String {
        val parts = mutableListOf<String>()
        if (s.importedCount > 0) parts += "新增 ${s.importedCount} 条"
        if (s.mergedCount > 0) parts += "跨源合并 ${s.mergedCount} 条"
        if (s.skippedCount > 0) parts += "跳过重复 ${s.skippedCount} 条"
        if (s.conflictCount > 0) parts += "待确认冲突 ${s.conflictCount} 条"
        if (s.failedCount > 0) parts += "无效 ${s.failedCount} 条"
        return "[$format] ${parts.joinToString(" · ").ifBlank { "无变更" }}"
    }

    private fun extractIsoDate(raw: String?): String? {
        if (raw.isNullOrBlank()) return null
        val match = Regex("(\\d{4}-\\d{2}-\\d{2})").find(raw)
        if (match != null && DateUtils.isValidIso(match.groupValues[1])) return match.groupValues[1]
        val slash = Regex("(\\d{4})/(\\d{1,2})/(\\d{1,2})").find(raw) ?: return null
        val y = slash.groupValues[1].toInt()
        val m = slash.groupValues[2].toInt()
        val d = slash.groupValues[3].toInt()
        return "%04d-%02d-%02d".format(Locale.US, y, m, d).takeIf { DateUtils.isValidIso(it) }
    }

    private fun parseIsoTimestampMs(raw: String): Long? {
        val patterns = listOf(
            "yyyy-MM-dd'T'HH:mm:ss'Z'",
            "yyyy-MM-dd'T'HH:mm:ss.SSS'Z'",
            "yyyy-MM-dd'T'HH:mm:ssXXX",
            "yyyy-MM-dd HH:mm:ss"
        )
        for (p in patterns) {
            val parsed = runCatching {
                SimpleDateFormat(p, Locale.US).apply {
                    if (p.endsWith("'Z'")) timeZone = TimeZone.getTimeZone("UTC")
                }.parse(raw.trim())?.time
            }.getOrNull()
            if (parsed != null) return parsed
        }
        return null
    }

    private fun parseDurationStringToSec(raw: String): Int? {
        raw.toIntOrNull()?.let { return it }
        val parts = raw.split(":").mapNotNull { it.trim().toIntOrNull() }
        return when (parts.size) {
            3 -> parts[0] * 3600 + parts[1] * 60 + parts[2]
            2 -> parts[0] * 60 + parts[1]
            else -> null
        }
    }

    private fun parseIsoDurationSec(startIsoTs: String?, endIsoTs: String?): Int {
        if (startIsoTs == null || endIsoTs == null) return 1800
        val t1 = parseIsoTimestampMs(startIsoTs)
        val t2 = parseIsoTimestampMs(endIsoTs)
        if (t1 != null && t2 != null && t2 > t1) return ((t2 - t1) / 1000L).toInt()
        val regex = Regex("T(\\d{2}):(\\d{2}):(\\d{2})")
        val m1 = regex.find(startIsoTs) ?: return 1800
        val m2 = regex.find(endIsoTs) ?: return 1800
        val s1 = m1.groupValues[1].toInt() * 3600 + m1.groupValues[2].toInt() * 60 + m1.groupValues[3].toInt()
        val s2 = m2.groupValues[1].toInt() * 3600 + m2.groupValues[2].toInt() * 60 + m2.groupValues[3].toInt()
        val diff = s2 - s1
        return if (diff > 0) diff else diff + 86400
    }

    private fun haversineKm(lat1: Double, lon1: Double, lat2: Double, lon2: Double): Double {
        val r = 6371.0
        val dLat = Math.toRadians(lat2 - lat1)
        val dLon = Math.toRadians(lon2 - lon1)
        val a = sin(dLat / 2).pow(2) + cos(Math.toRadians(lat1)) * cos(Math.toRadians(lat2)) * sin(dLon / 2).pow(2)
        return 2 * r * asin(sqrt(a.coerceIn(0.0, 1.0)))
    }

    private fun <T> downsamplePoints(list: List<T>, max: Int): List<T> {
        if (list.size <= max) return list
        val step = (list.size - 1).toDouble() / (max - 1).toDouble()
        return (0 until max).map { i -> list[(i * step).roundToInt().coerceIn(0, list.lastIndex)] }
    }
}
