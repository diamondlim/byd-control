package com.hermes.mirrorauto;

import android.content.Context;
import android.content.Intent;
import android.os.Build;

/** Mic Fix folded into MirrorAuto: kill/restart the BYD mic service over USB adb. */
public final class MicFix {
    interface Callback {
        void done(String result);
    }

    private MicFix() {
    }

    static void startWatcher(Context context) {
        try {
            Intent intent = new Intent(context, MicWatchService.class);
            if (Build.VERSION.SDK_INT >= 26) {
                context.startForegroundService(intent);
            } else {
                context.startService(intent);
            }
        } catch (Throwable ignored) {
        }
    }

    /** Force-stop the vendor mic service and let it initialise the USB audio bus again. */
    static void fixInBackground(final Context context, final Callback callback) {
        new Thread(() -> {
            AdbClient adb = new AdbClient();
            String result;
            try {
                if (!adb.connect(context, System.currentTimeMillis() + 20000)) {
                    result = "adbd not authorised\n" + adb.getLog();
                    callback.done(result.trim());
                    adb.close();
                    return;
                }
                String stop = adb.exec("am force-stop com.byd.sing", 15000);
                String start = adb.exec("am start-service -a com.byd.sing.ACTION.MICROPHONE_SERVICE "
                        + "-n com.byd.sing/.service.MicConnectService", 15000);
                result = "stop: " + (stop.isEmpty() ? "ok" : stop)
                        + "\nstart: " + (start.isEmpty() ? "ok" : start);
            } catch (Exception e) {
                result = "error: " + e;
            } finally {
                adb.close();
            }
            callback.done(result.trim());
        }, "micfix").start();
    }
}
