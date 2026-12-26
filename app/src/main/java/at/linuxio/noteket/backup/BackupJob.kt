package at.linuxio.noteket.backup

import android.app.job.JobInfo
import android.app.job.JobParameters
import android.app.job.JobScheduler
import android.app.job.JobService
import android.content.ComponentName
import android.content.Context
import at.linuxio.noteket.App
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch

/** When backups are looked after. */
object Jobs {
    private const val PERIODIC = 1
    private const val SOON = 2

    /** Looks every few hours whether a backup is due; the phone chooses a good moment. */
    fun schedule(context: Context) {
        val jobs = context.getSystemService(JobScheduler::class.java)
        if (jobs.getPendingJob(PERIODIC) != null) return
        jobs.schedule(
            JobInfo.Builder(PERIODIC, ComponentName(context, BackupJob::class.java))
                .setPeriodic(6 * 3600_000L)
                .setRequiresBatteryNotLow(true)
                .setPersisted(true)
                .build(),
        )
    }

    /** When the user leaves the app: some phones never run what is periodic. */
    fun soon(context: Context) {
        context.getSystemService(JobScheduler::class.java).schedule(
            JobInfo.Builder(SOON, ComponentName(context, BackupJob::class.java)).setMinimumLatency(1000).setOverrideDeadline(60_000).build(),
        )
    }
}

class BackupJob : JobService() {
    private var work: Job? = null

    override fun onStartJob(params: JobParameters): Boolean {
        val app = application as App
        work = app.scope.launch {
            val ok = app.backup.runIfDue()
            if (!ok) app.notices.backupTrouble()
            // the periodic one comes again by itself
            jobFinished(params, false)
        }
        return true
    }

    override fun onStopJob(params: JobParameters): Boolean {
        work?.cancel()
        return true
    }
}
