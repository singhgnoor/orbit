package com.gurnoor.orbit.backup

import android.content.Context
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import com.gurnoor.orbit.container
import java.util.concurrent.TimeUnit

/** Weekly local backup while charging (ORBIT_3_SPEC §3.3). Silent: no notification either way. */
class BackupWorker(ctx: Context, params: WorkerParameters) : CoroutineWorker(ctx, params) {
    override suspend fun doWork(): Result {
        val backup = applicationContext.container.backup
        val st = backup.current()
        if (!st.setUp) return Result.success()
        // WorkManager can run a periodic job early after a reschedule; a week is the rhythm.
        val last = st.lastBackupAt
        if (last != null && System.currentTimeMillis() - last.toEpochMilli() < TimeUnit.DAYS.toMillis(6)) return Result.success()
        return when (backup.backUpNow()) {
            is BackupManager.Result.Done, BackupManager.Result.NotSetUp, BackupManager.Result.FolderGone -> Result.success()
            is BackupManager.Result.Failed -> if (runAttemptCount < 3) Result.retry() else Result.success()
        }
    }

    companion object {
        private const val NAME = "orbit-weekly-backup"
        fun schedule(ctx: Context) {
            val req = PeriodicWorkRequestBuilder<BackupWorker>(1, TimeUnit.DAYS)
                .setConstraints(Constraints.Builder().setRequiresCharging(true).build())
                .build()
            WorkManager.getInstance(ctx).enqueueUniquePeriodicWork(NAME, ExistingPeriodicWorkPolicy.UPDATE, req)
        }
    }
}
