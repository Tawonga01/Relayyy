package org.busrelay;

import android.app.job.JobInfo;
import android.app.job.JobParameters;
import android.app.job.JobScheduler;
import android.app.job.JobService;
import android.content.ComponentName;
import android.content.Context;

/**
 * Persisted wake-up for deferred outbox messages.
 * Uses a DIFFERENT job ID from the active sending worker, so adjusting
 * a retry deadline never interrupts an HTTP request already in progress.
 */
public final class DeliveryRetryJob extends JobService {
    private static final int JOB_ID = 61074;

    static void schedule(Context context, long nextDueAtMs) {
        if (!RelayConfig.enabled(context) || nextDueAtMs < 0) return;
        JobScheduler js = (JobScheduler) context.getSystemService(Context.JOB_SCHEDULER_SERVICE);
        if (js == null) return;
        long existingAt = RelayConfig.prefs(context).getLong(
            "delivery_retry_job_at", Long.MAX_VALUE);
        if (js.getPendingJob(JOB_ID) != null && existingAt <= nextDueAtMs)
            return; // Do not postpone an earlier scheduled retry.
        long delay = Math.max(1_000L, nextDueAtMs - System.currentTimeMillis());
        JobInfo job = new JobInfo.Builder(JOB_ID,
            new ComponentName(context, DeliveryRetryJob.class))
            .setRequiredNetworkType(JobInfo.NETWORK_TYPE_ANY)
            .setMinimumLatency(delay)
            .setPersisted(true)
            .build();
        // Changes to THIS job never stop the delivery job (a different ID).
        try {
            if (js.schedule(job) == JobScheduler.RESULT_SUCCESS) {
                RelayConfig.prefs(context).edit()
                    .putLong("delivery_retry_job_at", nextDueAtMs).apply();
            }
        } catch (RuntimeException ignored) {
            // Periodic recovery and the foreground watchdog are fallback wakeups.
        }
    }

    @Override public boolean onStartJob(JobParameters params) {
        RelayConfig.prefs(this).edit()
            .remove("delivery_retry_job_at").apply();
        if (RelayConfig.enabled(this)) DeliveryJob.schedule(this);
        return false;
    }

    @Override public boolean onStopJob(JobParameters params) {
        return false;
    }
}
