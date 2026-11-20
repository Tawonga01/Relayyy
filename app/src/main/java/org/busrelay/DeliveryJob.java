package org.busrelay;

import android.app.job.JobInfo;
import android.app.job.JobParameters;
import android.app.job.JobScheduler;
import android.app.job.JobService;
import android.content.ComponentName;
import android.content.Context;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.util.concurrent.atomic.AtomicBoolean;

public final class DeliveryJob extends JobService {
    private static final int JOB_ID = 61071;
    private final AtomicBoolean stopped = new AtomicBoolean(false);

    static void schedule(Context context) {
        JobInfo job = new JobInfo.Builder(JOB_ID, new ComponentName(context, DeliveryJob.class))
            .setRequiredNetworkType(JobInfo.NETWORK_TYPE_ANY)
            .setPersisted(true)
            .setBackoffCriteria(30_000, JobInfo.BACKOFF_POLICY_EXPONENTIAL)
            .build();
        JobScheduler js = (JobScheduler) context.getSystemService(Context.JOB_SCHEDULER_SERVICE);
        if (js != null) js.schedule(job);
    }
    @Override public boolean onStartJob(JobParameters params) {
        stopped.set(false);
        new Thread(() -> {
            boolean retry = false;
            OutboxDb db = new OutboxDb(getApplicationContext());
            try {
                int processed = 0;
                while (!stopped.get() && RelayConfig.enabled(this) && processed < 30) {
                    OutboxDb.Item item = db.next();
                    if (item == null) break;
                    String url = item.endpoint;
                    if (!RelayConfig.validHttps(url)) {
                        RelayConfig.status(this, "Queued message lacks its original webhook URL");
                        retry = false;
                        break;
                    }
                    PostResult result = post(url, item.payload);
                    if (!result.ok) {
                        db.failed(item.id);
                        RelayConfig.status(this, "Webhook failed (" + result.status + "); will retry");
                        retry = true;
                        break;
                    }
                    db.delivered(item.id);
                    RelayConfig.status(this, "Delivered bus message (HTTP " + result.status + ")");
                    if (item.key != null && !db.isPending(item.key))
                        BusNotificationListener.clearIfSame(item.key, item.signature);
                    processed++;
                }
                if (!stopped.get() && RelayConfig.enabled(this) && db.count() > 0) retry = true;
            } catch (RuntimeException ex) {
                RelayConfig.status(this, "Delivery queue error; will retry");
                retry = true;
            } finally {
                db.close();
                jobFinished(params, retry && RelayConfig.enabled(this));
            }
        }, "bus-relay-delivery").start();
        return true;
    }
    @Override public boolean onStopJob(JobParameters params) {
        stopped.set(true);
        return RelayConfig.enabled(this);
    }
    static PostResult post(String endpoint, String payload) {
        if (!RelayConfig.validHttps(endpoint)) return new PostResult(false, 0);
        HttpURLConnection con = null;
        try {
            URL url = new URL(endpoint);
            con = (HttpURLConnection) url.openConnection();
            con.setConnectTimeout(10_000);
            con.setReadTimeout(15_000);
            con.setInstanceFollowRedirects(false);
            con.setRequestMethod("POST");
            con.setDoOutput(true);
            con.setRequestProperty("Content-Type", "application/json; charset=utf-8");
            con.setRequestProperty("User-Agent", "BusRelay/0.6");
            // Convert the queued event only for Slack endpoints. The queued JSON
            // remains unchanged, so other webhook receivers see the raw event.
            String outgoing = SlackWebhookAdapter.prepare(endpoint, payload);
            byte[] bytes = outgoing.getBytes(StandardCharsets.UTF_8);
            con.setFixedLengthStreamingMode(bytes.length);
            try (OutputStream os = con.getOutputStream()) { os.write(bytes); }
            int status = con.getResponseCode();
            return new PostResult(status >= 200 && status < 300, status);
        } catch (Exception ex) { return new PostResult(false, -1); }
        finally { if (con != null) con.disconnect(); }
    }
    static final class PostResult {
        final boolean ok; final int status;
        PostResult(boolean ok, int status) { this.ok=ok; this.status=status; }
    }
}
