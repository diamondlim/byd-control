package com.hermes.mirrorauto;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.os.Build;

/**
 * Alarm watchdog: wakes the app once a minute if the service has stopped beating.
 * Alarms are held by the system, so this survives the process being killed while the
 * unit is asleep (the car suspends instead of rebooting, so BOOT_COMPLETED never arrives).
 */
public class AlarmWake extends BroadcastReceiver {
    static final String ACTION = "com.hermes.mirror.ALARM";

    @Override
    public void onReceive(Context ctx, Intent intent) {
        try {
            long beat = ctx.getSharedPreferences("mirror", Context.MODE_PRIVATE).getLong("beat", 0L);
            long age = System.currentTimeMillis() - beat;
            if (age < 90000L) return;               // service is alive, nothing to do
            MirrorApi.file(ctx, "alarm: service stale (" + (age / 1000) + "s), restarting");
            Intent svc = new Intent(ctx, MirrorService.class);
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) ctx.startForegroundService(svc);
            else ctx.startService(svc);
        } catch (Throwable t) {
            try { MirrorApi.file(ctx, "alarm ERR " + MirrorApi.root(t)); } catch (Throwable ignored) { }
        }
    }
}
