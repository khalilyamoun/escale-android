package com.kyamoun.badboud.widget

import android.app.job.JobInfo
import android.app.job.JobParameters
import android.app.job.JobScheduler
import android.app.job.JobService
import android.content.BroadcastReceiver
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.os.PersistableBundle
import android.os.SystemClock
import android.util.Log
import com.kyamoun.badboud.awaitAppServices
import com.kyamoun.badboud.domain.WidgetKind
import com.kyamoun.badboud.domain.allowWidgetRefresh
import kotlinx.coroutines.*

private const val SETUP = "setup"
private fun isStatusWidget(context: Context, id: Int, setup: String): Boolean {
    val binding = WidgetStore(context).get(id) ?: return false
    return binding.setupId == setup && binding.kind == WidgetKind.Status && widgetKind(context, id) == binding.kind
}

class WidgetRefreshReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val (id, setup) = WidgetIntents.refreshTarget(context, intent) ?: return
        if (!isStatusWidget(context, id, setup)) return
        // Receiver callbacks in this process are serialized on the main thread.
        val rate = context.getSharedPreferences("widget_refresh", Context.MODE_PRIVATE)
        val now = SystemClock.elapsedRealtime()
        val last = rate.getLong(setup, -1).takeIf { it >= 0 }
        if (!allowWidgetRefresh(now, last)) return
        val scheduler = context.getSystemService(JobScheduler::class.java)
        val job = JobInfo.Builder(id, ComponentName(context, WidgetRefreshJob::class.java))
            .setOverrideDeadline(0).setExtras(PersistableBundle().apply { putString(SETUP, setup) }).build()
        if (scheduler.schedule(job) == JobScheduler.RESULT_SUCCESS) rate.edit().putLong(setup, now).apply()
    }
}

/** User-initiated work. A setup's checks can outlast the BroadcastReceiver delivery window. */
class WidgetRefreshJob : JobService() {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val running = mutableMapOf<Int, Job>()

    override fun onStartJob(params: JobParameters): Boolean {
        val setupId = params.extras.getString(SETUP) ?: return false
        running[params.jobId] = scope.launch {
            try {
                withContext(Dispatchers.IO) {
                    val app = awaitAppServices()
                    if (app.configStore.recoveryRequired.value || !isStatusWidget(this@WidgetRefreshJob, params.jobId, setupId)) return@withContext
                    val setup = app.configStore.config.value.setups.find { it.id == setupId } ?: return@withContext
                    coroutineScope {
                        launch { app.healthChecker.refresh(setup.id, setup.checks) }
                        launch { app.probes.refresh(setup.id, requireActive = false) }
                    }
                    app.widgets.update()
                }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (failure: Exception) {
                Log.w("Badboud", "Could not refresh widget status", failure)
            } finally {
                if (isActive) {
                    running.remove(params.jobId)
                    jobFinished(params, false)
                }
            }
        }
        return true
    }

    override fun onStopJob(params: JobParameters): Boolean {
        running.remove(params.jobId)?.cancel()
        return false
    }

    override fun onDestroy() {
        scope.cancel()
        super.onDestroy()
    }
}
