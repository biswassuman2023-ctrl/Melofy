package com.opentune.app.data.offline

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.job.JobInfo
import android.app.job.JobParameters
import android.app.job.JobScheduler
import android.app.job.JobService
import android.content.ComponentName
import android.content.Context
import android.os.Build
import android.util.Log
import androidx.core.app.NotificationCompat
import com.opentune.app.R
import com.opentune.app.core.common.dispatcher.MainDispatcher
import dagger.hilt.android.AndroidEntryPoint
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch

/**
 * Plans [DownloadJobService] with Android's own scheduler, which waits for the right connection and
 * goes on after Melofy has been closed. From Android 14 what the user has just asked for runs as
 * their own transfer, which isn't cut off after ten minutes.
 */
class JobDownloadScheduler @Inject constructor(@param:ApplicationContext private val context: Context) : DownloadScheduler {

    override fun schedule(now: Boolean, onMobile: Boolean) {
        val jobs = context.getSystemService(JobScheduler::class.java) ?: return
        val network = if (onMobile) JobInfo.NETWORK_TYPE_ANY else JobInfo.NETWORK_TYPE_UNMETERED
        @Suppress("DEPRECATION") // The type is all that is asked for here.
        if (!now && jobs.getPendingJob(JOB_ID)?.networkType == network) return
        val planned = now && Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE && tryToSchedule(jobs, network, asTransfer = true)
        if (!planned && !tryToSchedule(jobs, network, asTransfer = false)) Log.w(TAG, "Android didn't take the download job")
    }

    /** Android refuses a transfer when Melofy isn't on screen; an ordinary job is always taken. */
    private fun tryToSchedule(jobs: JobScheduler, network: Int, asTransfer: Boolean): Boolean = try {
        val job = JobInfo.Builder(JOB_ID, ComponentName(context, DownloadJobService::class.java)).setRequiredNetworkType(network)
        if (asTransfer && Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) job.setUserInitiated(true)
        jobs.schedule(job.build()) == JobScheduler.RESULT_SUCCESS
    } catch (e: IllegalArgumentException) {
        false.also { Log.w(TAG, "The download job was refused", e) }
    } catch (e: SecurityException) {
        false.also { Log.w(TAG, "The download job was refused", e) }
    }

    private companion object {
        const val TAG = "MelofyDownloads"
        const val JOB_ID = 7
    }
}

/** Runs the waiting downloads for as long as Android allows; what is left is planned again. */
@AndroidEntryPoint
class DownloadJobService : JobService() {

    @Inject
    lateinit var runner: DownloadRunner

    @Inject
    @MainDispatcher
    lateinit var main: CoroutineDispatcher

    private val scope by lazy { CoroutineScope(SupervisorJob() + main) }
    private var running: Job? = null

    override fun onStartJob(params: JobParameters): Boolean {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE && params.isUserInitiatedJob) {
            setNotification(params, NOTIFICATION_ID, notification(), JOB_END_NOTIFICATION_POLICY_REMOVE)
        }
        running = scope.launch { jobFinished(params, runner.run() == DownloadRunner.Ended.LATER) }
        return true
    }

    override fun onStopJob(params: JobParameters): Boolean {
        val unfinished = running?.isActive == true
        running?.cancel()
        return unfinished
    }

    override fun onDestroy() {
        scope.cancel()
        super.onDestroy()
    }

    private fun notification(): Notification {
        getSystemService(NotificationManager::class.java).createNotificationChannel(
            NotificationChannel(CHANNEL, getString(R.string.downloads_title), NotificationManager.IMPORTANCE_LOW),
        )
        return NotificationCompat.Builder(this, CHANNEL)
            .setSmallIcon(R.drawable.ic_notification)
            .setContentTitle(getString(R.string.downloads_running))
            .setProgress(0, 0, true)
            .setOngoing(true)
            .build()
    }

    private companion object {
        const val CHANNEL = "downloads"
        const val NOTIFICATION_ID = 7001
    }
}
