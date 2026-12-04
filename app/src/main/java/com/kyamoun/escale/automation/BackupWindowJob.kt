package com.kyamoun.escale.automation

import android.app.job.JobInfo
import android.app.job.JobParameters
import android.app.job.JobScheduler
import android.app.job.JobService
import android.content.ComponentName
import android.content.Context
import android.util.Log
import com.kyamoun.escale.awaitAppServices
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * Android runs this at most once a day, when the phone is charging, on an unmetered network, idle and not low
 * on battery. Charging keeps Doze away, so backup apps can upload while the VPN is on.
 */
internal object BackupWindowSchedule {
    /** Widget refresh jobs use positive app widget ids; this id stays clear of them. */
    const val JOB_ID = -0x4553_0001
    private const val DAY_MS = 24 * 60 * 60_000L

    /** Rescheduling a periodic job restarts its period, so an existing job is left as it is. */
    fun sync(context: Context, wanted: Boolean) {
        val jobs = context.getSystemService(JobScheduler::class.java) ?: return
        val pending = jobs.getPendingJob(JOB_ID)
        if (!wanted) {
            if (pending != null) jobs.cancel(JOB_ID)
            return
        }
        if (pending != null) return
        val job = JobInfo.Builder(JOB_ID, ComponentName(context, BackupWindowJob::class.java))
            .setRequiresCharging(true)
            .setRequiresDeviceIdle(true)
            .setRequiresBatteryNotLow(true)
            .setRequiredNetworkType(JobInfo.NETWORK_TYPE_UNMETERED)
            .setPeriodic(DAY_MS)
            .setPersisted(true)
            .build()
        if (jobs.schedule(job) != JobScheduler.RESULT_SUCCESS) Log.w("Escale", "Could not schedule the backup window")
    }
}

class BackupWindowJob : JobService() {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private var running: Job? = null

    override fun onStartJob(params: JobParameters): Boolean {
        running = scope.launch {
            try {
                withContext(Dispatchers.IO) { awaitAppServices().automation.backupWindow() }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (failure: Exception) {
                Log.w("Escale", "Could not open the backup window", failure)
            } finally {
                if (isActive) jobFinished(params, false)
            }
        }
        return true
    }

    /** The command is already with the VPN app and the turn-off alarm is set; nothing to undo. */
    override fun onStopJob(params: JobParameters): Boolean {
        running?.cancel()
        return false
    }

    override fun onDestroy() {
        scope.cancel()
        super.onDestroy()
    }
}
