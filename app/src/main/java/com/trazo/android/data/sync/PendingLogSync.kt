package com.trazo.android.data.sync

import android.content.Context
import com.trazo.android.diagnostics.Diagnostics
import androidx.work.BackoffPolicy
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingWorkPolicy
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import com.trazo.android.TrazoApp
import java.util.concurrent.TimeUnit

/** Asks the system to deliver the queued workout logs later, without the app being open. */
interface SyncScheduler {
    fun schedule()
    fun cancel()

    object None : SyncScheduler {
        override fun schedule() = Unit
        override fun cancel() = Unit
    }
}

class WorkManagerSyncScheduler(context: Context) : SyncScheduler {
    private val workManager = WorkManager.getInstance(context.applicationContext)

    /** Runs as soon as there is a connection; if the server cannot be reached the system retries with growing delays. */
    override fun schedule() {
        val request = OneTimeWorkRequestBuilder<PendingLogSyncWorker>()
            .setConstraints(Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build())
            .setBackoffCriteria(BackoffPolicy.EXPONENTIAL, BACKOFF_SECONDS, TimeUnit.SECONDS)
            .build()
        // KEEP: a run already waiting (or backing off) will also send the log that was just queued.
        workManager.enqueueUniqueWork(UNIQUE_NAME, ExistingWorkPolicy.KEEP, request)
    }

    override fun cancel() { workManager.cancelUniqueWork(UNIQUE_NAME) }

    private companion object {
        const val UNIQUE_NAME = "pending-log-sync"
        const val BACKOFF_SECONDS = 30L
    }
}

/** Asks the system to deliver a research consent that could not be sent, as soon as there is a connection. */
class WorkManagerResearchScheduler(context: Context) : SyncScheduler {
    private val workManager by lazy { WorkManager.getInstance(context.applicationContext) }

    override fun schedule() {
        val request = OneTimeWorkRequestBuilder<ResearchConsentSyncWorker>()
            .setConstraints(Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build())
            .setBackoffCriteria(BackoffPolicy.EXPONENTIAL, 30L, TimeUnit.SECONDS)
            .build()
        // APPEND_OR_REPLACE: a run that is just ending may have missed this one.
        workManager.enqueueUniqueWork(UNIQUE_NAME, ExistingWorkPolicy.APPEND_OR_REPLACE, request)
    }

    override fun cancel() { workManager.cancelUniqueWork(UNIQUE_NAME) }

    private companion object { const val UNIQUE_NAME = "research-consent-sync" }
}

class ResearchConsentSyncWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {
    override suspend fun doWork(): Result = try {
        if ((applicationContext as TrazoApp).container.researchPrompt.sync()) Result.success() else Result.retry()
    } catch (e: kotlinx.coroutines.CancellationException) {
        throw e
    } catch (e: Exception) {
        Diagnostics.report(e)
        // It stays pending; try again a few times, then wait for the next start.
        if (runAttemptCount < 5) Result.retry() else Result.failure()
    }
}

/** Delivers the queued workout logs. Retries while some are still waiting, so a log is never left behind. */
class PendingLogSyncWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {
    override suspend fun doWork(): Result {
        return try {
            val plans = (applicationContext as TrazoApp).container.plans
            plans.flushPending()
            if (plans.pendingCount.value == 0) Result.success() else Result.retry()
        } catch (e: kotlinx.coroutines.CancellationException) {
            throw e
        } catch (e: Exception) {
            Diagnostics.report(e)
            // The logs stay queued; try again a few times, then wait for the next start or the next manual send.
            if (runAttemptCount < 5) Result.retry() else Result.failure()
        }
    }
}
