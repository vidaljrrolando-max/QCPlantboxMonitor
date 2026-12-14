package com.dpos.qcplantbox.sync

import android.content.Context
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingWorkPolicy
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import com.dpos.qcplantbox.data.repository.PlantBoxRepository

class SyncWorker(
    appContext: Context,
    params: WorkerParameters
) : CoroutineWorker(appContext, params) {

    override suspend fun doWork(): Result {
        val repository = PlantBoxRepository.getInstance(applicationContext)
        return when (repository.syncNow()) {
            is PlantBoxRepository.SyncOutcome.Success -> Result.success()
            is PlantBoxRepository.SyncOutcome.RevokedWiped,
            is PlantBoxRepository.SyncOutcome.NotAuthenticated,
            is PlantBoxRepository.SyncOutcome.PendingApproval -> Result.success()
            is PlantBoxRepository.SyncOutcome.Error -> Result.retry()
        }
    }

    companion object {
        private const val UNIQUE_SYNC_WORK = "qc_plantbox_auto_sync"

        fun enqueue(context: Context) {
            val constraints = Constraints.Builder()
                .setRequiredNetworkType(NetworkType.CONNECTED)
                .build()

            val request = OneTimeWorkRequestBuilder<SyncWorker>()
                .setConstraints(constraints)
                .build()

            WorkManager.getInstance(context).enqueueUniqueWork(
                UNIQUE_SYNC_WORK,
                ExistingWorkPolicy.REPLACE,
                request
            )
        }
    }
}
