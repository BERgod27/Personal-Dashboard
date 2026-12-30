package com.bergod27.day

import android.app.job.JobInfo
import android.app.job.JobParameters
import android.app.job.JobScheduler
import android.app.job.JobService
import android.content.ComponentName
import android.content.Context
import kotlinx.coroutines.launch

/**
 * Sends changes that were still waiting when the app was left. Android runs it when there is a
 * connection and keeps the app awake for it, which matters because the free server can take a
 * minute to answer.
 */
class SendJob : JobService() {
    override fun onStartJob(params: JobParameters): Boolean {
        val app = application as DayApp
        app.scope.launch { jobFinished(params, !app.dashboard.sendWaiting()) }   // true: try again later
        return true
    }

    /** The connection is gone: try again later. */
    override fun onStopJob(params: JobParameters) = true

    companion object {
        fun schedule(context: Context) {
            val job = JobInfo.Builder(1, ComponentName(context, SendJob::class.java)).setRequiredNetworkType(JobInfo.NETWORK_TYPE_ANY).build()
            context.getSystemService(JobScheduler::class.java).schedule(job)
        }
    }
}
