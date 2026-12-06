package dev.browse.browser.filter

import android.content.Context
import android.util.Log
import androidx.work.BackoffPolicy
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.NetworkType
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkRequest
import androidx.work.WorkerParameters
import dev.browse.browser.data.SettingsRepository
import java.util.concurrent.TimeUnit

/**
 * The weekly filter-list refresh, as a WorkManager job.
 *
 * A browser that filters with month-old rules is filtering what the ads looked like a month ago,
 * but pulling four lists every launch is exactly the kind of quiet background traffic this app
 * otherwise refuses to make. A schedule the user turns on is the compromise, and WorkManager is
 * what makes it a real one: it owns the wake-up, waits for a network, batches the job with the
 * rest of the system's maintenance, and keeps the process alive while the download runs — none of
 * which a bare `AlarmManager` broadcast can promise, since that receiver returns before the
 * transfer finishes.
 *
 * The job itself does nothing clever: it calls the same [FilterLists.refreshNow] the settings
 * dialog calls, so a scheduled refresh cannot land a different set of rules than a manual one.
 */
class FilterRefreshWorker(
    context: Context,
    params: WorkerParameters,
) : CoroutineWorker(context, params) {

    override suspend fun doWork(): Result {
        val context = applicationContext
        // The user may have turned the schedule off after this job was enqueued; a cancel race
        // must not download anything.
        val enabled = runCatching { SettingsRepository(context).current.scheduledFilterRefresh }
            .getOrDefault(false)
        if (!enabled) return Result.success()

        val outcome = runCatching { FilterLists.refreshNow(context) }.getOrElse { error ->
            Log.w(TAG, "The scheduled filter refresh failed", error)
            return Result.retry()
        }
        // "Nothing downloaded" is the ordinary offline case, so it is worth another attempt with
        // backoff rather than a seven-day wait; the lists themselves are untouched either way.
        return if (outcome.error == null) Result.success() else Result.retry()
    }

    companion object {
        private const val TAG = "FilterRefreshWorker"

        /** Unique work name; one schedule exists at a time, whichever entry point enqueued it. */
        const val UNIQUE_NAME = "browse.filter.refresh"
    }
}

/** Owns the periodic job's lifetime: enqueue when the setting is on, cancel when it is off. */
object FilterRefreshSchedule {

    /** How often the lists are pulled when the schedule is on. */
    const val INTERVAL_DAYS = 7L

    /**
     * Brings the schedule in line with [enabled].
     *
     * Called at app start and from the settings switch, so the copy of the setting and the state
     * of the job cannot drift apart — a schedule that outlived its switch, or a switch with no
     * schedule behind it, is the failure mode here. `UPDATE` keeps the existing period when the
     * job is already enqueued instead of resetting the clock on every launch.
     */
    fun sync(context: Context, enabled: Boolean) {
        val application = context.applicationContext
        val manager = runCatching { WorkManager.getInstance(application) }.getOrNull() ?: return
        if (!enabled) {
            manager.cancelUniqueWork(FilterRefreshWorker.UNIQUE_NAME)
            return
        }
        val request = PeriodicWorkRequestBuilder<FilterRefreshWorker>(INTERVAL_DAYS, TimeUnit.DAYS)
            .setConstraints(
                Constraints.Builder()
                    .setRequiredNetworkType(NetworkType.CONNECTED)
                    .build()
            )
            // The first run a week out: turning the schedule on is not a request to download
            // now, and the dialog has its own "Refresh now" for that.
            .setInitialDelay(INTERVAL_DAYS, TimeUnit.DAYS)
            .setBackoffCriteria(
                BackoffPolicy.EXPONENTIAL,
                WorkRequest.MIN_BACKOFF_MILLIS,
                TimeUnit.MILLISECONDS,
            )
            .build()
        runCatching {
            manager.enqueueUniquePeriodicWork(
                FilterRefreshWorker.UNIQUE_NAME,
                ExistingPeriodicWorkPolicy.UPDATE,
                request,
            )
        }.onFailure { error -> Log.w("FilterRefreshSchedule", "Could not schedule", error) }
    }
}
