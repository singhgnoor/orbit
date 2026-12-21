package com.gurnoor.orbit.wellbeing

import android.content.Context
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import com.gurnoor.orbit.container
import java.util.concurrent.TimeUnit

/** Every 6 hours: copy usage events out before Android forgets them (§8.2). */
class UsageWorker(ctx: Context, params: WorkerParameters) : CoroutineWorker(ctx, params) {
    override suspend fun doWork(): Result {
        val w = applicationContext.container.wellbeing
        if (w.hasAccess()) runCatching { w.collect(); w.refreshLabels() }
        return Result.success()
    }

    companion object {
        fun schedule(ctx: Context) {
            WorkManager.getInstance(ctx).enqueueUniquePeriodicWork(
                "orbit-usage-collect", ExistingPeriodicWorkPolicy.UPDATE,
                PeriodicWorkRequestBuilder<UsageWorker>(6, TimeUnit.HOURS).build(),
            )
        }
    }
}
