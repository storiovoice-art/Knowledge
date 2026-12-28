package de.wissensatlas.app.sync

import android.content.Context
import androidx.work.BackoffPolicy
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.NetworkType
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import de.wissensatlas.app.WissensatlasApp
import de.wissensatlas.app.data.Settings
import kotlinx.coroutines.flow.first
import java.util.concurrent.TimeUnit

class ChannelWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {
    override suspend fun doWork(): Result {
        val outcome = (applicationContext as WissensatlasApp).container.contentSync.run()
        return outcome.toResult(runAttemptCount)
    }
}

class DataSeriesWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {
    override suspend fun doWork(): Result {
        val container = (applicationContext as WissensatlasApp).container
        val state = container.content.state.first { it.loaded }
        val outcomes = state.articles.values.flatMap { it.dataSeries }.distinct().map { container.dataSeries.refresh(it) }
        return outcomes.firstOrNull { it.retry }?.toResult(runAttemptCount) ?: Result.success()
    }
}

private fun SyncOutcome.toResult(attempt: Int) = when {
    ok -> androidx.work.ListenableWorker.Result.success()
    retry && attempt < 4 -> androidx.work.ListenableWorker.Result.retry()
    else -> androidx.work.ListenableWorker.Result.failure()
}

/** Plant nur, was eingerichtet und eingeschaltet ist. */
object SyncSchedule {
    const val CHANNEL = "artikelkanal"
    const val DATA = "kennzahlen"

    fun apply(context: Context, settings: Settings) {
        val manager = WorkManager.getInstance(context)
        val constraints = Constraints.Builder()
            .setRequiredNetworkType(if (settings.wifiOnly) NetworkType.UNMETERED else NetworkType.CONNECTED)
            .setRequiresBatteryNotLow(true)
            .build()
        if (settings.channelUrl.isNotBlank() && settings.autoUpdate) {
            val request = PeriodicWorkRequestBuilder<ChannelWorker>(1, TimeUnit.DAYS)
                .setConstraints(constraints)
                .setBackoffCriteria(BackoffPolicy.EXPONENTIAL, 30, TimeUnit.MINUTES)
                .build()
            manager.enqueueUniquePeriodicWork(CHANNEL, ExistingPeriodicWorkPolicy.UPDATE, request)
        } else {
            manager.cancelUniqueWork(CHANNEL)
        }
        if (settings.refreshData) {
            val request = PeriodicWorkRequestBuilder<DataSeriesWorker>(7, TimeUnit.DAYS)
                .setConstraints(constraints)
                .setBackoffCriteria(BackoffPolicy.EXPONENTIAL, 1, TimeUnit.HOURS)
                .build()
            manager.enqueueUniquePeriodicWork(DATA, ExistingPeriodicWorkPolicy.UPDATE, request)
        } else {
            manager.cancelUniqueWork(DATA)
        }
    }
}
