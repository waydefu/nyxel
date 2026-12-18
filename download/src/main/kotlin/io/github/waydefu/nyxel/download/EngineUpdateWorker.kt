package io.github.waydefu.nyxel.download

import android.content.Context
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.ListenableWorker
import androidx.work.NetworkType
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerFactory
import androidx.work.WorkerParameters
import io.github.waydefu.nyxel.core.AppLog
import io.github.waydefu.nyxel.core.EngineUpdate
import io.github.waydefu.nyxel.core.MediaEngine
import io.github.waydefu.nyxel.core.Outcome
import java.util.concurrent.TimeUnit

/** SPEC §7: yt-dlp is checked and updated once a week in the background; the settings page has the manual button. */
object EngineUpdates {
    const val WORK_NAME = "engine-update-weekly"
    const val MAX_ATTEMPTS = 3
    const val INITIAL_DELAY_MINUTES = 2L

    /** Idempotent (KEEP): call on every start; brief initial delay avoids contending with the first share probe. */
    fun schedule(work: WorkManager) {
        val request = PeriodicWorkRequestBuilder<EngineUpdateWorker>(7, TimeUnit.DAYS)
            .setInitialDelay(INITIAL_DELAY_MINUTES, TimeUnit.MINUTES)
            .setConstraints(
                Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).setRequiresBatteryNotLow(true).build(),
            )
            .build()
        work.enqueueUniquePeriodicWork(WORK_NAME, ExistingPeriodicWorkPolicy.KEEP, request)
    }
}

enum class UpdateStep { DONE, RETRY }

/** Logs the outcome. A retryable failure (network) is retried with WorkManager's backoff a few times; else next week. */
fun engineUpdateStep(result: Outcome<EngineUpdate>, attempt: Int, log: AppLog): UpdateStep = when (result) {
    is Outcome.Ok -> {
        val u = result.value
        log.info(TAG, if (u.changed) "weekly update: ${u.from ?: "?"} -> ${u.to}" else "weekly update: already ${u.to}")
        UpdateStep.DONE
    }
    is Outcome.Err -> {
        val f = result.failure
        val retry = f.retryable && attempt + 1 < EngineUpdates.MAX_ATTEMPTS
        log.error(TAG, "weekly update failed (attempt ${attempt + 1}): ${f.kind} ${f.detail.orEmpty()}".trimEnd())
        if (retry) UpdateStep.RETRY else UpdateStep.DONE
    }
}

private const val TAG = "EngineUpdate"

class EngineUpdateWorker(
    context: Context,
    params: WorkerParameters,
    private val engine: MediaEngine,
    private val log: AppLog,
) : CoroutineWorker(context, params) {
    override suspend fun doWork(): Result = when (engineUpdateStep(engine.update(), runAttemptCount, log)) {
        UpdateStep.DONE -> Result.success()
        UpdateStep.RETRY -> Result.retry()
    }
}

/** Combine with [DownloadWorkerFactory] in a `DelegatingWorkerFactory`; [engine] is read only when the work runs. */
class EngineUpdateWorkerFactory(private val engine: () -> MediaEngine, private val log: AppLog) : WorkerFactory() {
    override fun createWorker(appContext: Context, workerClassName: String, workerParameters: WorkerParameters): ListenableWorker? =
        if (workerClassName == EngineUpdateWorker::class.java.name) EngineUpdateWorker(appContext, workerParameters, engine(), log)
        else null
}
