package org.busrelay;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.app.Service;
import android.content.Context;
import android.content.Intent;
import android.os.IBinder;

/**
 * User-visible ongoing service that keeps the app process important to Android.
 * Does not replace the system-bound NotificationListenerService or guarantee
 * WhatsApp will generate every notification.
 */
public final class RelayKeepAliveService extends Service {
    private static final String CHANNEL = "busrelay_keep_alive";
    private static final int NOTIFICATION_ID = 61073;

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
        BusNotificationListener.requestRecovery(this);
        return START_STICKY;
    }

    @Override public IBinder onBind(Intent intent) { return null; }
}
