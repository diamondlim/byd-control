package com.hermes.mirrorauto;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.os.Build;

public class AutoStart extends BroadcastReceiver {
    @Override
    public void onReceive(Context ctx, Intent intent) {
        String a = intent.getAction();
        try { MirrorApi.file(ctx, "AutoStart got " + a); } catch (Throwable ignored) { }
        // Car-off/car-on usually suspends Android instead of rebooting it, so BOOT_COMPLETED never
        // arrives and the process may have been killed. Screen-on / user-present / power are the
        // hooks that fire when the unit comes back up (same trick OverDrive uses).
        boolean wake = Intent.ACTION_BOOT_COMPLETED.equals(a)
            || "com.hermes.mirror.START".equals(a)
            || Intent.ACTION_SCREEN_ON.equals(a)
            || Intent.ACTION_USER_PRESENT.equals(a)
            || Intent.ACTION_POWER_CONNECTED.equals(a)
            || "android.intent.action.QUICKBOOT_POWERON".equals(a)
            || "android.intent.action.LOCKED_BOOT_COMPLETED".equals(a)
            || "com.byd.action.ACC_ON".equals(a)
            || "com.byd.action.IGN_ON".equals(a)
            || "com.byd.accmode.ACC_MODE_CHANGED".equals(a);
        if (wake) {
            if (!Intent.ACTION_POWER_CONNECTED.equals(a)) Rules.markPowerOn();

            Intent svc = new Intent(ctx, MirrorService.class);
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                ctx.startForegroundService(svc);
            } else {
                ctx.startService(svc);
            }
            MirrorJobService.schedule(ctx);
            MicFix.startWatcher(ctx);
            MirrorApi.file(ctx, "service start requested via " + a);
        }
    }
}
