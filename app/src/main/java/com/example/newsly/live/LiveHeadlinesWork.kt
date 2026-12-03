package com.example.newsly.live

import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.ExistingWorkPolicy
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import com.example.newsly.NewsApplication
import com.example.newsly.data.Settings
import java.util.concurrent.TimeUnit

/** Fetches fresh stories for the live headline. Runs every half hour, and on demand. */
class LiveHeadlinesWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {
    override suspend fun doWork(): Result {
        val container = (applicationContext as NewsApplication).container
        val settings = container.appSettings.settings.value
        if (!settings.liveHeadlines) {
            LiveHeadlines.clear(applicationContext)
            return Result.success()
        }
        LiveHeadlines.refresh(applicationContext, container.newsRepository, container.locationProvider, container.storyImageFinder, settings)
        return Result.success()
    }
}

/** Starts, updates and stops the live headline to match the user's settings. */
object LiveHeadlinesSchedule {
    private const val PERIODIC = "live-headlines"
    private const val NOW = "live-headlines-now"

    private val online = Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build()

    /** Called whenever the live headline settings change (and once at app start). */
    fun sync(context: Context, settings: Settings) {
        val work = WorkManager.getInstance(context)
        if (!settings.liveHeadlines) {
            work.cancelUniqueWork(PERIODIC)
            work.cancelUniqueWork(NOW)
            LiveHeadlines.clear(context)
            return
        }
        work.enqueueUniquePeriodicWork(
            PERIODIC,
            ExistingPeriodicWorkPolicy.KEEP,
            PeriodicWorkRequestBuilder<LiveHeadlinesWorker>(30, TimeUnit.MINUTES).setConstraints(online).build(),
        )
        refreshNow(context)
    }

    fun refreshNow(context: Context) {
        WorkManager.getInstance(context).enqueueUniqueWork(
            NOW,
            ExistingWorkPolicy.REPLACE,
            OneTimeWorkRequestBuilder<LiveHeadlinesWorker>().setConstraints(online).build(),
        )
    }
}

/** Handles the notification's Next and Refresh buttons. Not exported: only our own PendingIntents reach it. */
class LiveHeadlinesReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        when (intent.action) {
            ACTION_NEXT -> LiveHeadlines.next(context)
            ACTION_REFRESH -> LiveHeadlinesSchedule.refreshNow(context)
        }
    }

    companion object {
        const val ACTION_NEXT = "com.example.newsly.live.NEXT"
        const val ACTION_REFRESH = "com.example.newsly.live.REFRESH"

        fun pendingIntent(context: Context, action: String): PendingIntent = PendingIntent.getBroadcast(
            context,
            action.hashCode(),
            Intent(context, LiveHeadlinesReceiver::class.java).setAction(action),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
    }
}
