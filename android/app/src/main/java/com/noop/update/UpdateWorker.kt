package com.noop.update

import android.content.Context
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.NetworkType
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import com.noop.BuildConfig
import com.noop.ui.NoopPrefs
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** Runs the daily update check for someone who has not opened the app, so a new version reaches them as a notification. */
class UpdateWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {

    override suspend fun doWork(): Result {
        // Nothing goes to the network during first run. The main thread, because the inbox is what the pages draw from.
        if (NoopPrefs.of(applicationContext).getBoolean(NoopPrefs.KEY_ONBOARDED, false)) {
            withContext(Dispatchers.Main) { UpdateWatch.runIfDue(applicationContext, BuildConfig.VERSION_NAME, notify = true) }
        }
        return Result.success()
    }

    companion object {
        private const val WORK = "meridian.update"

        /** Wakes more often than the check may run ([UpdateAvailability.CHECK_INTERVAL_MS]): a wake a minute early would skip a whole day. */
        fun ensureScheduled(context: Context) {
            val request = PeriodicWorkRequestBuilder<UpdateWorker>(6, TimeUnit.HOURS)
                .setConstraints(Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build()).build()
            runCatching { WorkManager.getInstance(context).enqueueUniquePeriodicWork(WORK, ExistingPeriodicWorkPolicy.KEEP, request) }
        }
    }
}
