package com.hermes.mirrorauto;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.Service;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.hardware.usb.UsbDevice;
import android.hardware.usb.UsbManager;
import android.os.IBinder;

/**
 * Keeps the mic alive without being opened.
 *
 * Two triggers, because there are two ways the mic goes dead:
 *  - the mic is plugged in while the unit is running  -> USB_DEVICE_ATTACHED broadcast
 *  - the mic is already plugged in and the unit boots -> no broadcast at all, so the service
 *    checks for the device itself once the vendor app has had time to start (this is the case
 *    when the mic stays plugged in, which is the normal way this car is used).
 */
public class MicWatchService extends Service {
  private static final String CHANNEL = "micfix";
  private static final int VENDOR = 3190;
  private static final int PRODUCT = 5904;

  private BroadcastReceiver receiver;
  private volatile boolean bootFixDone = false;

  @Override
  public void onCreate() {
    super.onCreate();

    NotificationChannel channel = new NotificationChannel(CHANNEL, "Mic Fix", NotificationManager.IMPORTANCE_LOW);
    channel.setShowBadge(false);
    NotificationManager manager = (NotificationManager) getSystemService(NotificationManager.class);
    if (manager != null) {
      manager.createNotificationChannel(channel);
    }
    startForeground(1, new Notification.Builder(this, CHANNEL)
        .setContentTitle("Mic Fix")
        .setContentText("Watching for the USB mic")
        .setSmallIcon(android.R.drawable.ic_btn_speak_now)
        .setOngoing(true)
        .build());

    receiver = new BroadcastReceiver() {
      @Override
      public void onReceive(Context context, Intent intent) {
        UsbDevice device = intent.getParcelableExtra("device");
        if (device == null || device.getVendorId() != VENDOR || device.getProductId() != PRODUCT) {
          return;
        }
        runFix("usb");
      }
    };
    registerReceiver(receiver, new IntentFilter("android.hardware.usb.action.USB_DEVICE_ATTACHED"));

    // BYD's power service force-stops apps on ignition-off, which leaves Tailscale in Android's
    // "stopped" state - and always-on VPN will never launch a stopped package. Starting its activity
    // is the only shell-clearable way out of that state, so do it early in the boot window and send
    // the UI home again straight after.
    new Thread(this::kickTailscale, "tskick").start();

    new Thread(this::bootCheck, "bootcheck").start();
  }

  /** Runs once per service start; the mic is normally already in when the unit powers up. */
  private void bootCheck() {
    sleep(10000);
    for (int i = 0; i < 11; i++) {
      if (bootFixDone) {
        return;
      }
      if (micPresent()) {
        runFix("boot");
        return;
      }
      sleep(5000);
    }
  }

  private boolean micPresent() {
    UsbManager manager = (UsbManager) getSystemService(USB_SERVICE);
    if (manager == null) {
      return false;
    }
    for (UsbDevice device : manager.getDeviceList().values()) {
      if (device.getVendorId() == VENDOR && device.getProductId() == PRODUCT) {
        return true;
      }
    }
    return false;
  }

  private void runFix(String why) {
    if ("boot".equals(why)) {
      if (bootFixDone) {
        return;
      }
      bootFixDone = true;
    }
    Context app = getApplicationContext();
    MicFix.fixInBackground(app, result -> UsbReceiver.write(app, why, result));
  }

  /** Clears Tailscale out of Android's "stopped" state after BYD's power service force-stopped it. */
  private void kickTailscale() {
    AdbClient adb = new AdbClient();
    try {
      if (!adb.connect(this, System.currentTimeMillis() + 25000)) {
        UsbReceiver.write(this, "tailscale", "adbd not authorised");
        return;
      }
      adb.exec("am start -n com.tailscale.ipn/.MainActivity", 15000);
      sleep(4000);
      adb.exec("input keyevent 3", 10000);
      UsbReceiver.write(this, "tailscale", "started");
    } catch (Exception e) {
      UsbReceiver.write(this, "tailscale", "error: " + e);
    } finally {
      adb.close();
    }
  }

  private static void sleep(long ms) {
    try {
      Thread.sleep(ms);
    } catch (InterruptedException ignored) {
    }
  }

  @Override
  public int onStartCommand(Intent intent, int flags, int startId) {
    return START_STICKY;
  }

  @Override
  public void onDestroy() {
    if (receiver != null) {
      try {
        unregisterReceiver(receiver);
      } catch (Exception ignored) {
      }
    }
    super.onDestroy();
  }

  @Override
  public IBinder onBind(Intent intent) {
    return null;
  }
}
