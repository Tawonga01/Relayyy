package org.busrelay;

import android.app.job.JobInfo;
import android.app.job.JobParameters;
import android.app.job.JobScheduler;
import android.app.job.JobService;
import android.app.job.JobWorkItem;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * Durable single queue-drainer. Enqueueing JobWorkItems never replaces an
 * already running delivery job (unlike rescheduling its JobInfo).
 * Every wake-up reads the SQLite outbox, which is the source of truth.
 */
public final class DeliveryJob extends JobService {
    private static final int JOB_ID = 61075;
    private static final int OLD_JOB_ID = 61071;
    private static final int MAX_PER_RUN = 20;
    // Serialize all attempts across JobService restarts inside the same process.
    private static final ExecutorService DELIVERY_WORKER =
        Executors.newSingleThreadExecutor();
    private volatile AtomicBoolean currentStop = new AtomicBoolean(false);

    static void schedule(Context context) {
        if (!RelayConfig.enabled(context)) return;
        JobScheduler scheduler =
            (JobScheduler) context.getSystemService(Context.JOB_SCHEDULER_SERVICE);
        if (scheduler == null) return;
        // v0.6 used a persisted job with ID 61071; remove it rather than
        // mixing its existing JobInfo with v0.7's enqueue-based wakeups.
        scheduler.cancel(OLD_JOB_ID);
        // Do NOT setPersisted here: enqueue+persisted throws before Android 14.
        // The SQLite outbox and the separate persisted retry/recovery jobs
        // supply reboot and process-death durability instead.
        JobInfo info = new JobInfo.Builder(JOB_ID,
            new ComponentName(context, DeliveryJob.class))
            .setRequiredNetworkType(JobInfo.NETWORK_TYPE_ANY)
            .setBackoffCriteria(30_000, JobInfo.BACKOFF_POLICY_EXPONENTIAL)
            .build();
        try {
            int result = scheduler.enqueue(info, new JobWorkItem(new Intent()));
            if (result != JobScheduler.RESULT_SUCCESS) {
                DeliveryRetryJob.schedule(context,
                    System.currentTimeMillis() + 30_000);
            }
        } catch (RuntimeException ex) {
            DeliveryRetryJob.schedule(context,
                System.currentTimeMillis() + 30_000);
        }
    }

    /** Recovery checks avoid enqueueing duplicate wakeups during long outages. */
    static void ensureScheduled(Context context) {
        JobScheduler js = (JobScheduler) context.getSystemService(Context.JOB_SCHEDULER_SERVICE);
        if (js != null && js.getPendingJob(JOB_ID) == null) schedule(context);
    }

    @Override public boolean onStartJob(JobParameters params) {
        if (!RelayConfig.enabled(this)) return false;
        AtomicBoolean cancellation = new AtomicBoolean(false);
        currentStop = cancellation;
        DELIVERY_WORKER.execute(() -> runDelivery(params, cancellation));
        return true;
    }

    private void runDelivery(JobParameters params, AtomicBoolean cancellation) {
        long nextDue = -1;
        try (OutboxDb db = new OutboxDb(getApplicationContext())) {
            int processed = 0;
            while (!cancellation.get() && RelayConfig.enabled(this) &&
                   processed < MAX_PER_RUN) {
                OutboxDb.Item item = db.nextReady(System.currentTimeMillis());
                if (item == null) break;
                processed++;
                PostResult result = post(item.endpoint, item.payload);
                if (!result.ok) {
                    int attempt = item.attempts + 1;
                    long delay = DeliveryRetryPolicy.delayMs(
                        result.status, attempt, result.retryAfterMs);
                    long retryAt = System.currentTimeMillis() + delay;
                    db.failed(item.id, result.status, retryAt);
                    RelayConfig.status(this, "Webhook send failed (HTTP " +
                        result.status + "); retry queued");
                    RelayConfig.prefs(this).edit()
                        .putLong("last_delivery_error_at", System.currentTimeMillis())
                        .apply();
                    // A failed destination is deferred. Continue delivering
                    // ready messages for OTHER endpoints.
                    continue;
                }

                db.delivered(item.id, item.endpoint,
                    SlackWebhookAdapter.isSlackEndpoint(item.endpoint));
                long now = System.currentTimeMillis();
                RelayConfig.prefs(this).edit().putLong("last_delivered_at", now).apply();
                RelayConfig.status(this, "Delivered bus message (HTTP " + result.status + ")");
                if (item.key != null && !db.isPending(item.key)) {
                    BusNotificationListener.clearIfSame(item.key, item.signature);
                }
            }

            nextDue = db.nextDueAt();
        } catch (RuntimeException ex) {
            RelayConfig.status(this, "Delivery worker interrupted; recovery scheduled");
            nextDue = System.currentTimeMillis() + 30_000;
        } finally {
            if (!cancellation.get()) {
                // JobWorkItem's dequeueWork() returning null automatically
                // tells Android this job has finished when work is complete.
                // Do NOT additionally call jobFinished(): that races enqueue()
                // and can discard work arriving during the finish transition.
                try {
                    JobWorkItem work;
                    while ((work = params.dequeueWork()) != null) {
                        params.completeWork(work);
                    }
                } catch (RuntimeException ignored) {
                    DeliveryRetryJob.schedule(this, System.currentTimeMillis() + 30_000);
                }
            }
            if (nextDue >= 0 && RelayConfig.enabled(this)) {
                DeliveryRetryJob.schedule(this,
                    Math.max(System.currentTimeMillis() + 1_000, nextDue));
            }
        }
    }

    @Override public boolean onStopJob(JobParameters params) {
        currentStop.set(true);
        // All captured records remain in SQLite. Android should retry later.
        return RelayConfig.enabled(this);
    }

    static PostResult post(String endpoint, String payload) {
        if (!RelayConfig.validHttps(endpoint)) return new PostResult(false, 0, 0);
        HttpURLConnection connection = null;
        try {
            URL url = new URL(endpoint);
            connection = (HttpURLConnection) url.openConnection();
            connection.setConnectTimeout(10_000);
            connection.setReadTimeout(15_000);
            connection.setInstanceFollowRedirects(false);
            connection.setRequestMethod("POST");
            connection.setDoOutput(true);
            connection.setRequestProperty("Content-Type", "application/json; charset=utf-8");
            connection.setRequestProperty("User-Agent", "BusRelay/0.7");
            String outgoing = SlackWebhookAdapter.prepare(endpoint, payload);
            byte[] data = outgoing.getBytes(StandardCharsets.UTF_8);
            connection.setFixedLengthStreamingMode(data.length);
            try (OutputStream stream = connection.getOutputStream()) {
                stream.write(data);
            }
            int status = connection.getResponseCode();
            long retryAfterMs = 0;
            if (status == 429) {
                try {
                    String header = connection.getHeaderField("Retry-After");
                    long seconds = header == null ? 0 : Long.parseLong(header.trim());
                    retryAfterMs = Math.max(0, Math.min(3_600, seconds)) * 1_000;
                } catch (NumberFormatException ignored) { }
            }
            return new PostResult(status >= 200 && status < 300,
                status, retryAfterMs);
        } catch (Exception ex) {
            return new PostResult(false, -1, 0);
        } finally {
            if (connection != null) connection.disconnect();
        }
    }

    static final class PostResult {
        final boolean ok;
        final int status;
        final long retryAfterMs;
        PostResult(boolean ok, int status, long retryAfterMs) {
            this.ok = ok;
            this.status = status;
            this.retryAfterMs = retryAfterMs;
        }
    }
}
