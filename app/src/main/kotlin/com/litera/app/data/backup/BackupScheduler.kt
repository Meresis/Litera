package com.litera.app.data.backup

import android.content.Context
import androidx.work.BackoffPolicy
import androidx.work.ExistingWorkPolicy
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
            WORK_APP_OPEN,
            ExistingWorkPolicy.KEEP,
            request
        )
    }

    /**
     * Debounce de 10 secondes pour éviter les écritures redondantes pendant le Mode Rafale.
     */
    fun scheduleIncrementalBackup() {
        val request = OneTimeWorkRequestBuilder<BackupWorker>()
            .setInitialDelay(10, TimeUnit.SECONDS)
            .setBackoffCriteria(BackoffPolicy.EXPONENTIAL, 15, TimeUnit.SECONDS)
            .build()
        workManager.enqueueUniqueWork(
            WORK_INCREMENTAL,
            ExistingWorkPolicy.REPLACE,
            request
        )
    }

    fun triggerManualBackupNow() {
        val request = OneTimeWorkRequestBuilder<BackupWorker>()
            .setExpedited(OutOfQuotaPolicy.RUN_AS_NON_EXPEDITED_WORK_REQUEST)
            .build()
        workManager.enqueueUniqueWork(
            WORK_MANUAL,
            ExistingWorkPolicy.REPLACE,
            request
        )
    }

    companion object {
        private const val WORK_APP_OPEN = "litera_app_open_backup"
        private const val WORK_INCREMENTAL = "litera_incremental_backup"
        private const val WORK_MANUAL = "litera_manual_backup"
    }
}
