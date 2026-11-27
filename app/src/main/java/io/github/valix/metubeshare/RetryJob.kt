package io.github.valix.metubeshare

import android.app.job.JobParameters
import android.app.job.JobService

/** Runs when on unmetered Wi-Fi; resends queued links, backs off and retries while any are left. */
class RetryJob : JobService() {
    override fun onStartJob(params: JobParameters): Boolean {
        Thread {
            MeTube.flushQueue(applicationContext)
            jobFinished(params, MeTube.queue(applicationContext).isNotEmpty())
        }.start()
        return true
    }

    override fun onStopJob(params: JobParameters) = true
}
