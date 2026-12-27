package com.hermes.mirrorauto;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;

import java.io.File;
import java.io.FileOutputStream;

/** Manifest-level attach receiver: a second door for the same fix as the service's listener. */
public class UsbReceiver extends BroadcastReceiver {
  @Override
  public void onReceive(Context context, Intent intent) {
    final Context app = context.getApplicationContext();
    MicFix.fixInBackground(app, result -> UsbReceiver.write(app, "usb", result));
  }

  static void write(Context context, String name, String text) {
    File dir = context.getExternalFilesDir(null);
    if (dir == null) {
      return;
    }
    try (FileOutputStream out = new FileOutputStream(new File(dir, name + ".log"), false)) {
      out.write(((System.currentTimeMillis() / 1000) + " " + text).getBytes());
    } catch (Exception ignored) {
    }
  }
}
