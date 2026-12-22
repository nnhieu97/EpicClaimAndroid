package com.epicclaim.app.worker

import android.content.Context
import androidx.work.BackoffPolicy
import androidx.work.Constraints
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.ExistingWorkPolicy
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import com.epicclaim.app.data.AppSettings
import java.util.concurrent.TimeUnit

object WorkScheduler {
    private const val PERIODIC_WORK_NAME = "epicclaim_periodic_claim"
    private const val IMMEDIATE_WORK_NAME = "epicclaim_immediate_claim"

    fun syncSchedule(context: Context, settings: AppSettings) {
        val wm = WorkManager.getInstance(context.applicationContext)
        if (!settings.scheduleEnabled) {
            wm.cancelUniqueWork(PERIODIC_WORK_NAME)
            return
        }

        val constraints = Constraints.Builder()
            .setRequiredNetworkType(NetworkType.CONNECTED)
            .build()

        val intervalHours = settings.scheduleIntervalHours.coerceIn(6, 24).toLong()

        val request = PeriodicWorkRequestBuilder<ClaimWorker>(
            intervalHours,
            TimeUnit.HOURS,
            30,
            TimeUnit.MINUTES
        )
            .setConstraints(constraints)
            .setBackoffCriteria(BackoffPolicy.EXPONENTIAL, 15, TimeUnit.MINUTES)
            .build()

        wm.enqueueUniquePeriodicWork(
            PERIODIC_WORK_NAME,
            ExistingPeriodicWorkPolicy.UPDATE,
            request
        )
    }

    fun triggerImmediateWork(context: Context) {
        val wm = WorkManager.getInstance(context.applicationContext)
        val request = OneTimeWorkRequestBuilder<ClaimWorker>()
            .setConstraints(
                Constraints.Builder()
                    .setRequiredNetworkType(NetworkType.CONNECTED)
                    .build()
            )
            .build()
        wm.enqueueUniqueWork(
            IMMEDIATE_WORK_NAME,
            ExistingWorkPolicy.KEEP,
            request
        )
    }
}
