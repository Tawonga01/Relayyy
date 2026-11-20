package org.busrelay;

import android.app.Notification;
import android.content.ComponentName;
import android.content.Context;
import android.os.Handler;
import android.os.Looper;
import android.service.notification.NotificationListenerService;
import android.service.notification.StatusBarNotification;
import java.util.List;

public final class BusNotificationListener extends NotificationListenerService {
    private static volatile BusNotificationListener connected;

    @Override public void onListenerConnected() {
        connected = this;
        RelayConfig.status(this, "Notification listener connected");
        ListenerRecoveryJob.schedule(this);
        // On a recovered connection, collect group notifications still visible
        // in Android. The outbox deduplicates records already forwarded.
        scanActiveNotifications();
        try (OutboxDb db = new OutboxDb(getApplicationContext())) {
            if (db.count() > 0) DeliveryJob.schedule(this);
        } catch (RuntimeException ignored) { }
    }
    @Override public void onListenerDisconnected() {
        if (connected == this) connected = null;
        // Android explicitly permits requestRebind() from this callback.
        requestRecovery(this);
    }

    static void requestRecovery(Context context) {
        if (!RelayConfig.enabled(context) || connected != null) return;
        try {
            requestRebind(new ComponentName(context, BusNotificationListener.class));
        } catch (RuntimeException ignored) {
            // The recovery job retries; the permission may have been revoked.
        }
    }

    static void recoverOrScan(Context context) {
        if (!RelayConfig.enabled(context)) return;
        BusNotificationListener listener = connected;
        if (listener != null) listener.scanActiveNotifications();
        else requestRecovery(context);
    }

    private void scanActiveNotifications() {
        if (!RelayConfig.enabled(this)) return;
        List<String> groups = RelayConfig.groups(this);
        if (groups.isEmpty()) return;
        try {
            StatusBarNotification[] active = getActiveNotifications();
            if (active == null) return;
            for (StatusBarNotification sbn : active) {
                if (!NotificationReader.eligibleChild(sbn)) continue;
                try { captureMatching(sbn, groups, true); }
                catch (RuntimeException ignored) { /* Keep scanning other notifications. */ }
            }
        } catch (RuntimeException ignored) {
            // Missing or disconnected Android notification access.
            if (connected == this) connected = null;
            requestRecovery(this);
        }
    }
    @Override public void onDestroy() {
        if (connected == this) connected = null;
        super.onDestroy();
    }

    @Override public void onNotificationPosted(StatusBarNotification sbn) {
        if (!NotificationReader.isWhatsApp(sbn)) return;
        try {
            RelayConfig.bump(this, "whatsapp_events");
            if (!RelayConfig.enabled(this) || sbn.getNotification() == null) return;
            List<String> groups = RelayConfig.groups(this);
            if (groups.isEmpty()) return;

            captureMatching(sbn, groups, false);
            if ((sbn.getNotification().flags & Notification.FLAG_GROUP_SUMMARY) != 0) {
                // Cross-chat summaries are not forwarded. Only scan individual
                // child notifications whose group identity can be verified.
                scanActiveNotifications();
            }
        } catch (RuntimeException ex) {
            // One malformed WhatsApp notification must never take down the
            // listener and prevent subsequent bus updates.
            RelayConfig.status(this, "One WhatsApp notification could not be processed");
        }
    }

    private static String notificationTitle(StatusBarNotification sbn) {
        if (sbn == null || sbn.getNotification() == null ||
            sbn.getNotification().extras == null) return "";
        CharSequence title = sbn.getNotification().extras.getCharSequence(
            Notification.EXTRA_TITLE);
        return title == null ? "" : title.toString().trim();
    }

    private void captureMatching(StatusBarNotification sbn, List<String> groups,
                                 boolean recoveryScan) {
        String group = NotificationReader.matchingGroup(sbn, groups,
            RelayConfig.allowTitleFallback(this));
        if (group == null) return;
        String endpoint = RelayConfig.endpointForGroup(this, group);
        if (!RelayConfig.validHttps(endpoint)) return;
        if (!recoveryScan) RelayConfig.bump(this, "matched_events");
        NotificationReader.Batch batch;
        try {
            batch = NotificationReader.extract(sbn, group);
        } catch (RuntimeException ex) {
            RelayConfig.status(this, "Could not parse WhatsApp notification");
            return;
        }
        OutboxDb db = new OutboxDb(getApplicationContext());
        int inserted = 0;
        try {
            for (NotificationReader.Captured message : batch.messages) {
                if (db.add(message.id, message.payload, sbn.getKey(), batch.signature, endpoint)) inserted++;
            }
        } finally { db.close(); }
        if (inserted > 0) {
            for (int i = 0; i < inserted; i++) RelayConfig.bump(this, "captured_messages");
            RelayConfig.status(this, "Queued " + inserted + " new message(s) from " + group);
            DeliveryJob.schedule(this);
        } else if (!recoveryScan) {
            RelayConfig.bump(this, "matched_no_new");
            RelayConfig.status(this, "Matched " + group +
                ": no new notification text (or already queued)");
        }
    }

    static void clearIfSame(String key, String signature) {
        if (key == null || signature == null) return;
        BusNotificationListener listener = connected;
        if (listener == null || !RelayConfig.clearAfterSend(listener)) return;
        new Handler(Looper.getMainLooper()).post(() -> {
            BusNotificationListener current = connected;
            if (current == null || !RelayConfig.clearAfterSend(current)) return;
            try {
                StatusBarNotification[] active = current.getActiveNotifications(new String[]{key});
                if (active != null && active.length == 1 &&
                    signature.equals(NotificationReader.signature(active[0])))
                    current.cancelNotification(key);
            } catch (RuntimeException ignored) { }
        });
    }
}
