package com.hermes.mirrorauto;

import android.content.Intent;
import android.os.Build;
import android.service.notification.NotificationListenerService;

/**
 * Notification-listener stub whose only job is to be bound by system_server again after the BYD
 * power service force-stops us at standby (same trick com.yunpan.appmanage uses to come back).
 */
public class MirrorNotify extends NotificationListenerService {
    @Override
    public void onListenerConnected() {
        try {
            MirrorApi.file(this, "MirrorNotify connected");
            Intent svc = new Intent(this, MirrorService.class);
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) startForegroundService(svc);
            else startService(svc);
        } catch (Throwable t) {
            try { MirrorApi.file(this, "MirrorNotify err " + MirrorApi.root(t)); } catch (Throwable ignored) { }
        }
    }
}
