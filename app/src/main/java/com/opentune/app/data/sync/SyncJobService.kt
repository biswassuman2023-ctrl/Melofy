package com.opentune.app.data.sync

import android.app.job.JobInfo
import android.app.job.JobParameters
import android.app.job.JobScheduler
import android.app.job.JobService
import android.content.ComponentName
import android.content.Context
import android.util.Log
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

/** Android's own scheduler, which waits for a connection even when Melofy has been closed. */
class JobSyncPlanner @Inject constructor(@param:ApplicationContext private val context: Context) : SyncPlanner {

    override fun plan() {
        val jobs = context.getSystemService(JobScheduler::class.java) ?: return
        if (jobs.getPendingJob(JOB_ID) != null) return
        try {
            jobs.schedule(
                JobInfo.Builder(JOB_ID, ComponentName(context, SyncJobService::class.java))
                    .setRequiredNetworkType(JobInfo.NETWORK_TYPE_ANY)
                    .setMinimumLatency(AFTER_MILLIS) // by then Melofy has usually sent it itself
                    .setBackoffCriteria(BACKOFF_MILLIS, JobInfo.BACKOFF_POLICY_EXPONENTIAL)
                    .build(),
            )
        } catch (e: IllegalArgumentException) {
            Log.w(LibrarySyncer.TAG, "The sync job was refused", e)
        }
    }

    private companion object {
        const val JOB_ID = 8
        const val AFTER_MILLIS = 15_000L
        const val BACKOFF_MILLIS = 60_000L
    }
}

@AndroidEntryPoint
class SyncJobService : JobService() {

    @Inject
    internal lateinit var syncer: LibrarySyncer

    @Inject
    @MainDispatcher
    lateinit var main: CoroutineDispatcher

    private val scope by lazy { CoroutineScope(SupervisorJob() + main) }
    private var running: Job? = null

    override fun onStartJob(params: JobParameters): Boolean {
        running = scope.launch { jobFinished(params, !syncer.runOnce()) }
        return true
    }

    /** Cut short anywhere it is harmless: what wasn't confirmed is sent again. */
    override fun onStopJob(params: JobParameters): Boolean {
        val unfinished = running?.isActive == true
        running?.cancel()
        return unfinished
    }

    override fun onDestroy() {
        scope.cancel()
        super.onDestroy()
    }
}
