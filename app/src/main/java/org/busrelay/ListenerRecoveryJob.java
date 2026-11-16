package org.busrelay;

import android.app.job.JobInfo;
import android.app.job.JobParameters;
import android.app.job.JobScheduler;
import android.app.job.JobService;
import android.content.ComponentName;
import android.content.Context;

/**
 * Periodic safety net for a notification listener that an OEM may disconnect.
 * JobScheduler is inexact and may defer this during Doze; the disconnect callback
 * still tries an immediate rebind.
 */
public final class ListenerRecoveryJob extends JobService {
    private static final int JOB_ID = 61072;
    private static final long INTERVAL_MS = 15L * 60 * 1000;

    static void schedule(Context context) {
        JobScheduler scheduler =
            (JobScheduler) context.getSystemService(Context.JOB_SCHEDULER_SERVICE);
        if (scheduler == null) return;
        if (!RelayConfig.enabled(context)) {
            scheduler.cancel(JOB_ID);
            return;
        }
        if (scheduler.getPendingJob(JOB_ID) != null) return;
        JobInfo job = new JobInfo.Builder(
            JOB_ID, new ComponentName(context, ListenerRecoveryJob.class))
            .setPeriodic(INTERVAL_MS)
            .setPersisted(true)
            .build();
        scheduler.schedule(job);
    }

    @Override public boolean onStartJob(JobParameters params) {
        if (!RelayConfig.enabled(this)) return false;
        // Also recheck still-visible notifications if Android stopped callbacks.
        BusNotificationListener.recoverOrScan(this);
        try (OutboxDb db = new OutboxDb(getApplicationContext())) {
            if (db.count() > 0) DeliveryJob.schedule(this);
        } catch (RuntimeException ignored) {
            // A future job and the next notification may retry delivery.
        }
        return false;
    }

    @Override public boolean onStopJob(JobParameters params) {
        return false;
    }
}
