package com.king.buddy.work

import android.content.Context
import androidx.glance.appwidget.updateAll
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import com.king.buddy.BuddyApplication
import com.king.buddy.widget.BuddyWidget
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.util.concurrent.TimeUnit

/** Every ~15 minutes: let the buddy get hungry/sleepy even when the app is closed, then refresh the widget. */
class NeedsWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {
    override suspend fun doWork(): Result {
        val graph = (applicationContext as BuddyApplication).graphOrNull ?: return Result.success()
        withContext(Dispatchers.Main) {
            val now = System.currentTimeMillis()
            graph.engine.tickNeeds(now)
            graph.engine.checkHabits(now) // habit reminders also come while the app is closed
        }
        runCatching { BuddyWidget().updateAll(applicationContext) }
        return Result.success()
    }

    companion object {
        fun schedule(context: Context) {
            val req = PeriodicWorkRequestBuilder<NeedsWorker>(15, TimeUnit.MINUTES).build()
            WorkManager.getInstance(context).enqueueUniquePeriodicWork("buddy-needs", ExistingPeriodicWorkPolicy.KEEP, req)
        }
    }
}
