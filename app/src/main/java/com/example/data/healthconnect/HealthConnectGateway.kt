package com.example.data.healthconnect

import com.example.data.ingestion.CanonicalBodyMetricRecord
import com.example.data.ingestion.CanonicalWorkoutRecord

enum class HealthConnectAvailability(val labelZh: String) {
    AVAILABLE("可用"),
    UPDATE_REQUIRED("需要更新 Health Connect"),
    NOT_INSTALLED("未安装 Health Connect"),
    NOT_SUPPORTED("当前设备或系统版本不支持")
}

enum class HealthConnectDataType(
    val cursorKey: String,
    val labelZh: String,
    val permissionString: String
) {
    EXERCISE("HC_EXERCISE", "运动与跑步记录", "android.permission.health.READ_EXERCISE"),
    STEPS("HC_STEPS", "每日步数（系统聚合去重）", "android.permission.health.READ_STEPS"),
    SLEEP("HC_SLEEP", "睡眠时长", "android.permission.health.READ_SLEEP"),
    RESTING_HR("HC_RESTING_HR", "静息心率", "android.permission.health.READ_RESTING_HEART_RATE"),
    WEIGHT("HC_WEIGHT", "体重记录", "android.permission.health.READ_WEIGHT")
}

data class HcFullReadResult(
    val workouts: List<CanonicalWorkoutRecord> = emptyList(),
    val bodyMetrics: List<CanonicalBodyMetricRecord> = emptyList()
)

data class HcChangesPage(
    val workouts: List<CanonicalWorkoutRecord> = emptyList(),
    val bodyMetrics: List<CanonicalBodyMetricRecord> = emptyList(),
    val deletedRecordIds: List<String> = emptyList(),
    val nextChangesToken: String? = null,
    val hasMore: Boolean = false,
    val changesTokenExpired: Boolean = false
)

/**
 * Abstraction over AndroidX HealthConnectClient so incremental sync, pagination,
 * token expiration, partial permissions, and deletions can be exhaustively verified in JVM/Robolectric tests.
 */
interface HealthConnectGateway {
    fun checkAvailability(): HealthConnectAvailability
    suspend fun getGrantedPermissions(): Set<String>
    fun allReadPermissions(): Set<String>
    suspend fun getChangesToken(type: HealthConnectDataType): String?
    suspend fun getChanges(type: HealthConnectDataType, token: String): HcChangesPage
    suspend fun readFullWindow(
        type: HealthConnectDataType,
        startEpochMs: Long,
        endEpochMs: Long
    ): HcFullReadResult
}
