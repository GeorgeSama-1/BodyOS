package com.example.data.healthconnect

import android.content.Context
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import com.example.BodyOsApplication
import java.util.concurrent.TimeUnit

/**
 * Optional periodic WorkManager background sync for Health Connect.
 * Runs silently only when Health Connect is available and permissions were already granted by the user.
 */
class HealthConnectSyncWorker(
    appContext: Context,
    workerParams: WorkerParameters
) : CoroutineWorker(appContext, workerParams) {

    override suspend fun doWork(): Result {
        return runCatching {
            val app = applicationContext as? BodyOsApplication ?: return Result.success()
            val manager = app.container.healthConnectSyncManager
            if (manager.checkAvailability() != HealthConnectAvailability.AVAILABLE) {
                return Result.success()
            }
            val granted = manager.getGrantedPermissions()
            if (granted.isEmpty()) {
                return Result.success()
            }
            manager.syncAll()
            Result.success()
        }.getOrElse {
            Result.retry()
        }
    }

    companion object {
        private const val WORK_NAME = "bodyos_health_connect_periodic_sync"

        fun schedulePeriodicSync(context: Context, intervalHours: Long = 6L) {
            val request = PeriodicWorkRequestBuilder<HealthConnectSyncWorker>(
                intervalHours.coerceAtLeast(1L),
                TimeUnit.HOURS
            ).build()
            WorkManager.getInstance(context).enqueueUniquePeriodicWork(
                WORK_NAME,
                ExistingPeriodicWorkPolicy.UPDATE,
                request
            )
        }

        fun cancelPeriodicSync(context: Context) {
            WorkManager.getInstance(context).cancelUniqueWork(WORK_NAME)
        }
    }
}
