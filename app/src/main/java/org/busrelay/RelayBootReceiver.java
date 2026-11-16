package org.busrelay;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;

/** Restart scheduling after reboot or installing an update. */
public final class RelayBootReceiver extends BroadcastReceiver {
    @Override public void onReceive(Context context, Intent intent) {
        String action = intent == null ? null : intent.getAction();
        if (!Intent.ACTION_BOOT_COMPLETED.equals(action) &&
            !Intent.ACTION_MY_PACKAGE_REPLACED.equals(action)) return;
        if (!RelayConfig.enabled(context)) return;
        ListenerRecoveryJob.schedule(context);
        DeliveryJob.schedule(context);
        BusNotificationListener.requestRecovery(context);
        // Starting an ongoing foreground service from the background can be
        // blocked on newer Android releases. This is best-effort only.
        RelayKeepAliveService.startIfEnabled(context);
    }
}
