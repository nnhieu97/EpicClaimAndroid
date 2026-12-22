package com.epicclaim.app.worker

import android.content.Context
import androidx.work.CoroutineWorker
import androidx.work.WorkerParameters
import com.epicclaim.app.data.RunSummary
import com.epicclaim.app.epic.EpicFreeGamesClient
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

object ClaimRunCoordinator {
    private val runMutex = Mutex()

    suspend fun executeRun(context: Context): RunSummary {
        return runMutex.withLock {
            EpicFreeGamesClient(context.applicationContext).runClaimCycle()
        }
    }
}

class ClaimWorker(
    appContext: Context,
    params: WorkerParameters
) : CoroutineWorker(appContext, params) {

    override suspend fun doWork(): Result {
        ClaimRunCoordinator.executeRun(applicationContext)
        return Result.success()
    }
}
