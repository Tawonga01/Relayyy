package org.busrelay;

import android.os.Handler;
import android.os.Looper;
import android.service.notification.NotificationListenerService;
import android.service.notification.StatusBarNotification;

public final class BusNotificationListener extends NotificationListenerService {
    private static volatile BusNotificationListener connected;
    @Override public void onListenerConnected() { connected=this; }
    @Override public void onListenerDisconnected() { connected=null; }
    @Override public void onDestroy() {
        if (connected==this) connected=null;
        super.onDestroy();
    }
    @Override public void onNotificationPosted(StatusBarNotification sbn) {
        if (sbn==null || !RelayConfig.enabled(this)) return;
        String group=RelayConfig.group(this);
        if (group.isEmpty() || !RelayConfig.validHttps(RelayConfig.endpoint(this))) return;
        if (!NotificationReader.belongsToGroup(sbn,group,RelayConfig.allowTitleFallback(this))) return;
        NotificationReader.Batch batch;
        try { batch=NotificationReader.extract(sbn,group); }
        catch (RuntimeException ex) { RelayConfig.status(this,"Could not parse notification"); return; }
        OutboxDb db = new OutboxDb(getApplicationContext());
        int inserted=0;
        try {
            for (NotificationReader.Captured m:batch.messages)
                if (db.add(m.id,m.payload,sbn.getKey(),batch.signature)) inserted++;
        } finally { db.close(); }
        if (inserted>0) {
            RelayConfig.status(this,"Captured "+inserted+" test-group message(s)");
            DeliveryJob.schedule(this);
        }
    }
    static void clearIfSame(String key,String signature) {
        if (key==null || signature==null) return;
        BusNotificationListener listener=connected;
        if (listener==null || !RelayConfig.clearAfterSend(listener)) return;
        new Handler(Looper.getMainLooper()).post(() -> {
            BusNotificationListener current=connected;
            if (current==null || !RelayConfig.clearAfterSend(current)) return;
            try {
                StatusBarNotification[] active=current.getActiveNotifications(new String[]{key});
                if (active!=null && active.length==1 &&
                    signature.equals(NotificationReader.signature(active[0])))
                    current.cancelNotification(key);
            } catch (RuntimeException ignored) { }
        });
    }
}
