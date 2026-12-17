package com.litera.app.data.backup

import android.content.Context
import androidx.work.BackoffPolicy
import androidx.work.Constraints
import androidx.work.ExistingWorkPolicy
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.OutOfQuotaPolicy
import androidx.work.WorkManager
import androidx.work.workDataOf
import dagger.hilt.android.qualifiers.ApplicationContext
import java.util.concurrent.TimeUnit
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class BackupScheduler @Inject constructor(
    @ApplicationContext private val context: Context
) {
    private val workManager by lazy { WorkManager.getInstance(context) }

    fun scheduleAppOpenBackup() {
        val request = OneTimeWorkRequestBuilder<BackupWorker>()
            .setInputData(workDataOf(BackupWorker.KEY_IS_APP_OPEN to true))
            .setBackoffCriteria(BackoffPolicy.EXPONENTIAL, 15, TimeUnit.SECONDS)
            .build()
        workManager.enqueueUniqueWork(
            WORK_BACKUP_QUEUE,
            ExistingWorkPolicy.KEEP,
            request
        )
    }

    /**
     * Debounce de 10 secondes sur une file unique pour éviter les écritures concurrentes du master.
     */
    fun scheduleIncrementalBackup() {
        val request = OneTimeWorkRequestBuilder<BackupWorker>()
            .setInitialDelay(10, TimeUnit.SECONDS)
            .setBackoffCriteria(BackoffPolicy.EXPONENTIAL, 15, TimeUnit.SECONDS)
            .build()
        workManager.enqueueUniqueWork(
            WORK_BACKUP_QUEUE,
            ExistingWorkPolicy.REPLACE,
            request
        )
    }

    fun triggerManualBackupNow(forceOverwrite: Boolean = false) {
        val request = OneTimeWorkRequestBuilder<BackupWorker>()
            .setInputData(workDataOf(BackupWorker.KEY_FORCE_OVERWRITE to forceOverwrite))
            .setExpedited(OutOfQuotaPolicy.RUN_AS_NON_EXPEDITED_WORK_REQUEST)
            .build()
        workManager.enqueueUniqueWork(
            WORK_BACKUP_QUEUE,
            ExistingWorkPolicy.REPLACE,
            request
        )
    }

    fun schedulePendingDriveRetry() {
        val constraints = Constraints.Builder()
            .setRequiredNetworkType(NetworkType.CONNECTED)
            .build()
        val request = OneTimeWorkRequestBuilder<BackupWorker>()
            .setConstraints(constraints)
            .setInputData(workDataOf(BackupWorker.KEY_RETRY_PENDING_DRIVE to true))
            .setBackoffCriteria(BackoffPolicy.EXPONENTIAL, 30, TimeUnit.SECONDS)
            .build()
        workManager.enqueueUniqueWork(
            WORK_DRIVE_RETRY,
            ExistingWorkPolicy.REPLACE,
            request
        )
    }

    fun cancelPendingDriveWork() {
        workManager.cancelUniqueWork(WORK_DRIVE_RETRY)
    }

    companion object {
        private const val WORK_BACKUP_QUEUE = "litera_backup_sync_queue"
        private const val WORK_DRIVE_RETRY = "litera_drive_pending_retry"
    }
}
