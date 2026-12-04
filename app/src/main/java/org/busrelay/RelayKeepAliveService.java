package org.busrelay;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.app.Service;
import android.content.Context;
import android.content.Intent;
import android.os.IBinder;
import android.os.Handler;
import android.os.Looper;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * User-visible ongoing service that keeps the app process important to Android.
 * Does not replace the system-bound NotificationListenerService or guarantee
 * WhatsApp will generate every notification.
 */
public final class RelayKeepAliveService extends Service {
    private static final String CHANNEL = "busrelay_keep_alive";
    private static final int NOTIFICATION_ID = 61073;
    private static final long WATCHDOG_INTERVAL_MS = 75_000L;
    private final Handler handler = new Handler(Looper.getMainLooper());
    private final ExecutorService watchdogWorker = Executors.newSingleThreadExecutor();
    private final Runnable watchdog = new Runnable() {
        @Override public void run() {
            if (!RelayConfig.enabled(RelayKeepAliveService.this) ||
                !RelayConfig.keepAlive(RelayKeepAliveService.this)) {
                stopSelf();
                return;
            }
            watchdogWorker.execute(() -> {
                RelayConfig.prefs(RelayKeepAliveService.this).edit()
                    .putLong("last_health_check_at", System.currentTimeMillis()).apply();
                // Recheck remaining WhatsApp notifications even when no new callback arrives.
                BusNotificationListener.recoverOrScan(RelayKeepAliveService.this);
                try (OutboxDb db = new OutboxDb(getApplicationContext())) {
                    long nextDue = db.nextDueAt();
                    if (nextDue >= 0) {
                        if (nextDue <= System.currentTimeMillis()) {
                            DeliveryJob.ensureScheduled(RelayKeepAliveService.this);
                        } else {
                            DeliveryRetryJob.schedule(RelayKeepAliveService.this, nextDue);
                        }
                    }
                } catch (RuntimeException ignored) {
                    DeliveryRetryJob.schedule(RelayKeepAliveService.this,
                        System.currentTimeMillis() + 30_000);
                }
            });
            handler.postDelayed(this, WATCHDOG_INTERVAL_MS);
        }
    };

    static void startIfEnabled(Context context) {
        Intent intent = new Intent(context, RelayKeepAliveService.class);
        if (!RelayConfig.enabled(context) || !RelayConfig.keepAlive(context)) {
            context.stopService(intent);
            return;
        }
        try {
            context.startForegroundService(intent);
        } catch (RuntimeException ignored) {
            // Android may prohibit background foreground-service starts.
            // The system-managed listener and periodic recovery remain active.
        }
    }

    @Override public int onStartCommand(Intent intent, int flags, int startId) {
        if (!RelayConfig.enabled(this) || !RelayConfig.keepAlive(this)) {
            stopSelf();
            return START_NOT_STICKY;
        }
        NotificationManager manager =
            (NotificationManager) getSystemService(Context.NOTIFICATION_SERVICE);
        if (manager != null) {
            NotificationChannel channel = new NotificationChannel(
                CHANNEL, "Bus Relay is running", NotificationManager.IMPORTANCE_LOW);
            channel.setDescription("Continuous bus notification forwarding");
            manager.createNotificationChannel(channel);
        }
        Intent open = new Intent(this, MainActivity.class);
        PendingIntent openPending = PendingIntent.getActivity(this, 0, open,
            PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
        Notification notification = new Notification.Builder(this, CHANNEL)
            .setSmallIcon(android.R.drawable.stat_notify_sync)
            .setContentTitle("Bus Relay is active")
            .setContentText("Watching selected WhatsApp groups for bus updates")
            .setContentIntent(openPending)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setCategory(Notification.CATEGORY_SERVICE)
            .build();
        try {
            startForeground(NOTIFICATION_ID, notification);
        } catch (RuntimeException ex) {
            stopSelf();
            return START_NOT_STICKY;
        }
        ListenerRecoveryJob.schedule(this);
        BusNotificationListener.recoverOrScan(this);
        // The visible service provides faster recovery while Android keeps it alive.
        handler.removeCallbacks(watchdog);
        handler.postDelayed(watchdog, WATCHDOG_INTERVAL_MS);
        return START_STICKY;
    }

    @Override public void onDestroy() {
        handler.removeCallbacks(watchdog);
        watchdogWorker.shutdownNow();
        super.onDestroy();
    }

    @Override public IBinder onBind(Intent intent) { return null; }
}
