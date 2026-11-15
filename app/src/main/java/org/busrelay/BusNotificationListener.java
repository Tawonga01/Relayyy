package org.busrelay;

import android.app.Notification;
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
    }
    @Override public void onListenerDisconnected() { connected = null; }
    @Override public void onDestroy() {
        if (connected == this) connected = null;
        super.onDestroy();
    }

    @Override public void onNotificationPosted(StatusBarNotification sbn) {
        if (!NotificationReader.isWhatsApp(sbn)) return;
        RelayConfig.bump(this, "whatsapp_events");
        if (!RelayConfig.enabled(this)) return;
        List<String> groups = RelayConfig.groups(this);
        if (groups.isEmpty() || !RelayConfig.validHttps(RelayConfig.endpoint(this))) return;

        captureMatching(sbn, groups);
        if ((sbn.getNotification().flags & Notification.FLAG_GROUP_SUMMARY) != 0) {
            // Some versions only refresh the grouped summary when several
            // WhatsApp notifications arrive. Inspect the active child notices.
            try {
                StatusBarNotification[] active = getActiveNotifications();
                if (active != null) {
                    for (StatusBarNotification child : active) {
                        if (child != null && !sbn.getKey().equals(child.getKey()) &&
                            NotificationReader.isWhatsApp(child)) {
                            captureMatching(child, groups);
                        }
                    }
                }
            } catch (RuntimeException ex) {
                RelayConfig.status(this, "Could not inspect grouped notifications");
            }
        }
    }

    private static String notificationTitle(StatusBarNotification sbn) {
        if (sbn == null || sbn.getNotification() == null ||
            sbn.getNotification().extras == null) return "";
        CharSequence title = sbn.getNotification().extras.getCharSequence(
            Notification.EXTRA_TITLE);
        return title == null ? "" : title.toString().trim();
    }

    private void captureMatching(StatusBarNotification sbn, List<String> groups) {
        String group = NotificationReader.matchingGroup(sbn, groups,
            RelayConfig.allowTitleFallback(this));
        if (group == null) return;
        RelayConfig.bump(this, "matched_events");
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
                if (db.add(message.id, message.payload, sbn.getKey(), batch.signature)) inserted++;
            }
        } finally { db.close(); }
        if (inserted > 0) {
            for (int i = 0; i < inserted; i++) RelayConfig.bump(this, "captured_messages");
            RelayConfig.status(this, "Queued " + inserted + " new message(s) from " + group);
            DeliveryJob.schedule(this);
        } else {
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
