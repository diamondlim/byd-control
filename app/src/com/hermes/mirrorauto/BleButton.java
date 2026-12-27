package com.hermes.mirrorauto;

import android.bluetooth.BluetoothAdapter;
import android.bluetooth.BluetoothDevice;
import android.bluetooth.BluetoothGatt;
import android.bluetooth.BluetoothGattCallback;
import android.bluetooth.BluetoothGattCharacteristic;
import android.bluetooth.BluetoothGattDescriptor;
import android.bluetooth.BluetoothManager;
import android.bluetooth.le.BluetoothLeScanner;
import android.bluetooth.le.ScanCallback;
import android.bluetooth.le.ScanRecord;
import android.bluetooth.le.ScanResult;
import android.content.Context;
import android.content.SharedPreferences;

import java.util.UUID;

/** Binds a generic BLE button: scan, remember MAC, subscribe to notify characteristics, act on press. */
public class BleButton {
    private static final UUID CCCD = UUID.fromString("00002902-0000-1000-8000-00805f9b34fb");
    private static BluetoothGatt gatt;
    private static long lastPress = 0;
    private static int lastCode = -1;
    private static final int[] lastKnobCount = new int[]{-1, -1};
    private static long lastAttemptAt = 0;
    private static boolean wakeWatch = false;
    private static long lastCodeAt = 0;
    private static String lastSeenMac = null;
    private static String lastSeenName = null;

    static BluetoothAdapter adapter(Context ctx) {
        BluetoothManager m = (BluetoothManager) ctx.getSystemService(Context.BLUETOOTH_SERVICE);
        return m == null ? null : m.getAdapter();
    }

    public static String lastSeen() {
        return lastSeenMac == null ? "none" : lastSeenMac + " " + (lastSeenName == null ? "" : lastSeenName);
    }

    public static void scan(final Context ctx, final long ms) {
        final BluetoothAdapter a = adapter(ctx);
        if (a == null || !a.isEnabled()) { MirrorApi.file(ctx, "BLE scan: adapter off"); return; }
        final BluetoothLeScanner sc = a.getBluetoothLeScanner();
        if (sc == null) { MirrorApi.file(ctx, "BLE scan: no scanner"); return; }
        MirrorApi.file(ctx, "BLE scan start " + ms + "ms");
        final ScanCallback cb = new ScanCallback() {
            @Override public void onScanResult(int type, ScanResult r) {
                BluetoothDevice d = r.getDevice();
                ScanRecord rec = r.getScanRecord();
                String name = rec != null && rec.getDeviceName() != null ? rec.getDeviceName() : d.getName();
                if (name == null) name = "";
                lastSeenMac = d.getAddress();
                lastSeenName = name;
                MirrorApi.file(ctx, "BLE " + d.getAddress() + " rssi=" + r.getRssi() + " name=" + name);
            }
            @Override public void onScanFailed(int error) {
                MirrorApi.file(ctx, "BLE scan failed " + error);
            }
        };
        sc.startScan(cb);
        new android.os.Handler(android.os.Looper.getMainLooper()).postDelayed(() -> {
            try { sc.stopScan(cb); } catch (Throwable ignored) { }
            MirrorApi.file(ctx, "BLE scan stop; last=" + lastSeen());
        }, ms);
    }

    public static void bindLast(Context ctx) {
        if (lastSeenMac == null) { MirrorApi.file(ctx, "BLE bind: nothing seen"); return; }
        prefs(ctx).edit().putString("ble_mac", lastSeenMac).apply();
        MirrorApi.file(ctx, "BLE bound " + lastSeenMac + " " + lastSeenName);
        connect(ctx);
    }

    public static String bindLastId(Context ctx) {
        bindLast(ctx);
        return "bound " + prefs(ctx).getString("ble_mac", "none");
    }

    static SharedPreferences prefs(Context ctx) { return ctx.getSharedPreferences("mirror", Context.MODE_PRIVATE); }

    public static String action(Context ctx) { return prefs(ctx).getString("ble_action", "windows"); }

    public static String cycleAction(Context ctx) {
        String cur = action(ctx);
        String next = cur.equals("windows") ? "ac" : cur.equals("ac") ? "media" : "windows";
        prefs(ctx).edit().putString("ble_action", next).apply();
        return next;
    }


    /** Watch advertisements for the bound MAC and connect the moment the panel wakes. */
    static void watchForWake(final Context ctx) {
        if (wakeWatch) return;
        wakeWatch = true;
        final BluetoothAdapter a = adapter(ctx);
        if (a == null) { wakeWatch = false; return; }
        final String mac = prefs(ctx).getString("ble_mac", null);
        if (mac == null) { wakeWatch = false; return; }
        final BluetoothLeScanner sc = a.getBluetoothLeScanner();
        if (sc == null) { wakeWatch = false; return; }
        sc.startScan(new ScanCallback() {
            @Override public void onScanResult(int type, ScanResult r) {
                if (mac.equalsIgnoreCase(r.getDevice().getAddress())) {
                    MirrorApi.file(ctx, "BLE wake seen " + mac + " rssi=" + r.getRssi());
                    lastAttemptAt = 0;
                    connect(ctx);
                }
            }
        });
    }


    /** Write raw hex bytes to the command characteristic (ae02) of the bound panel. */
    public static String writeHex(Context ctx, String hex) {
        if (gatt == null) return "no gatt";
        StringBuilder log = new StringBuilder();
        try {
            byte[] data = new byte[hex.length() / 2];
            for (int i = 0; i < data.length; i++)
                data[i] = (byte) Integer.parseInt(hex.substring(i * 2, i * 2 + 2), 16);
            for (android.bluetooth.BluetoothGattService svc : gatt.getServices()) {
                for (BluetoothGattCharacteristic c : svc.getCharacteristics()) {
                    String u = c.getUuid().toString().substring(4, 8);
                    log.append(u).append("=p").append(c.getProperties()).append(" ");
                    if ((c.getProperties() & 0x04) != 0 || (c.getProperties() & 0x08) != 0) {
                        for (int wt : new int[]{BluetoothGattCharacteristic.WRITE_TYPE_DEFAULT,
                                                BluetoothGattCharacteristic.WRITE_TYPE_NO_RESPONSE}) {
                            c.setValue(data);
                            c.setWriteType(wt);
                            boolean ok = gatt.writeCharacteristic(c);
                            log.append(u).append("/wt").append(wt).append("=").append(ok).append(" ");
                            try { Thread.sleep(250); } catch (InterruptedException ignored) { }
                        }
                    }
                }
            }
            String msg = "BLE write " + hex + " :: " + log;
            MirrorApi.file(ctx, msg);
            return msg;
        } catch (Throwable t) {
            String m = "BLE write ERR " + MirrorApi.root(t);
            MirrorApi.file(ctx, m);
            return m;
        }
    }


    public static void connect(Context ctx) {
        final String mac = prefs(ctx).getString("ble_mac", null);
        if (mac == null) return;
        final BluetoothAdapter a = adapter(ctx);
        if (a == null || !a.isEnabled()) return;
        try {
            long nowMs = System.currentTimeMillis();
            if (nowMs - lastAttemptAt < 10000) { MirrorApi.file(ctx, "BLE connect throttled"); return; }
            lastAttemptAt = nowMs;
            if (gatt != null) { try { gatt.close(); } catch (Throwable ignored) { } gatt = null; }
            final BluetoothDevice d = a.getRemoteDevice(mac);
            gatt = d.connectGatt(ctx, true, new BluetoothGattCallback() {
                @Override public void onConnectionStateChange(BluetoothGatt g, int status, int newState) {

                    MirrorApi.file(ctx, "BLE conn state " + newState + " status=" + status);
                    if (newState == 2) {
                        g.discoverServices();
                    } else if (newState == 0) {
                        try { g.close(); } catch (Throwable ignored) { }
                        lastAttemptAt = 0;
                        new android.os.Handler(android.os.Looper.getMainLooper())
                            .postDelayed(() -> connect(ctx), 1500);
                    }
                }
                @Override public void onServicesDiscovered(BluetoothGatt g, int status) {
                    for (android.bluetooth.BluetoothGattService s : g.getServices()) {
                        for (BluetoothGattCharacteristic c : s.getCharacteristics()) {
                            int p = c.getProperties();
                            if ((p & 0x10) != 0 || (p & 0x20) != 0) {
                                g.setCharacteristicNotification(c, true);
                                BluetoothGattDescriptor desc = c.getDescriptor(CCCD);
                                if (desc != null) {
                                    desc.setValue(BluetoothGattDescriptor.ENABLE_NOTIFICATION_VALUE);
                                    g.writeDescriptor(desc);
                                }
                                MirrorApi.file(ctx, "BLE subscribed " + c.getUuid());
                            }
                        }
                    }
                }
                @Override public void onCharacteristicChanged(BluetoothGatt g, BluetoothGattCharacteristic c) {
                    byte[] v = c.getValue();
                    if (v == null || v.length < 5) return;
                    int cmd = v[2] & 0xFF;
                    if (cmd == 0x06) {
                        echoBack(ctx, v);
                        handleButton(ctx, v[4] & 0xFF);
                    } else if (cmd == 0x08 && v.length >= 8) {
                        handleKnobFrame(ctx, v);
                    } else if (cmd == 0x05) {
                        handleKnobPush(ctx, v[3] & 0xFF);
                    } else {
                        StringBuilder sb = new StringBuilder();
                        for (byte b : v) sb.append(String.format("%02X", b));
                        MirrorApi.file(ctx, "BLE knob/other " + sb);
                    }
                }
            });
        } catch (Throwable t) {
            MirrorApi.file(ctx, "BLE connect ERR " + MirrorApi.root(t));
        }
    }


    /** Explicit panel table: up code / down code (= up + 0x10). */

    /** Send the panel's own frame back on the writable channel — tests whether it ACKs/updates the display. */
    static void echoBack(Context ctx, byte[] v) {
        if (gatt == null || v == null) return;
        try {
            for (android.bluetooth.BluetoothGattService svc : gatt.getServices()) {
                for (BluetoothGattCharacteristic c : svc.getCharacteristics()) {
                    String u = c.getUuid().toString().substring(4, 8);
                    if (u.equals("ae01")) {
                        c.setValue(v);
                        c.setWriteType(BluetoothGattCharacteristic.WRITE_TYPE_NO_RESPONSE);
                        boolean ok = gatt.writeCharacteristic(c);
                        StringBuilder sb = new StringBuilder();
                        for (byte b : v) sb.append(String.format("%02X", b));
                        MirrorApi.file(ctx, "BLE echo " + sb + " ok=" + ok);
                        return;
                    }
                }
            }
        } catch (Throwable t) {
            MirrorApi.file(ctx, "BLE echo ERR " + MirrorApi.root(t));
        }
    }

    private static void handleButton(Context ctx, int code) {
        boolean up = code < 0x10;
        int k = code & 0x0F;
        long now = System.currentTimeMillis();
        if (k == lastCode && now - lastCodeAt < 5000) return;   // one press sends both press and release frames
        lastCode = k;
        lastCodeAt = now;
        MirrorApi.file(ctx, "BLE b" + k + (up ? " up" : " down") + " code=0x" + Integer.toHexString(code));
        new android.os.Handler(android.os.Looper.getMainLooper()).post(() -> runAction(ctx, k, up));
    }

    private static boolean toggle(Context ctx, String key) {
        boolean v = !ctx.getSharedPreferences("mirror", Context.MODE_PRIVATE).getBoolean(key, false);
        ctx.getSharedPreferences("mirror", Context.MODE_PRIVATE).edit().putBoolean(key, v).apply();
        return v;
    }

    private static void runAction(Context ctx, int k, boolean up) {
        switch (k) {
            case 0x0: MirrorApi.file(ctx, "MAX: " + MirrorApi.acMaxCool(ctx, toggle(ctx, "st_max"))); break;
            case 0x4: {
                boolean on = toggle(ctx, "st_defrost");
                if (on) {
                    MirrorApi.file(ctx, "DEFROST ON: " + MirrorApi.rawAc(ctx, "setAcDefrostState", "1,1,1"));
                } else {
                    MirrorApi.file(ctx, "DEFROST OFF: " + MirrorApi.rawAc(ctx, "setAcDefrostState", "1,0,1")
                        + " | " + MirrorApi.rawAc(ctx, "setAcWindMode", "0,1"));
                }
                break;
            }
            case 0x5: MirrorApi.file(ctx, "AUTO FAN ONLY: " + MirrorApi.acAutoFan(ctx)); break;
            case 0x6: MirrorApi.file(ctx, "RECIRC: " + MirrorApi.acRecirc(ctx, toggle(ctx, "st_recirc"))); break;
            case 0x3: {
                int[] lv = new int[]{3, 2, 1};          // 3 = high, 2 = low, 1 = off
                int i = ctx.getSharedPreferences("mirror", Context.MODE_PRIVATE).getInt("seat_idx", 0);
                MirrorApi.file(ctx, "SEAT BTN lvl " + lv[i] + ": " + MirrorApi.seatSet(ctx, 1, lv[i]));
                ctx.getSharedPreferences("mirror", Context.MODE_PRIVATE).edit()
                    .putInt("seat_idx", (i + 1) % lv.length).apply();
                break;
            }
            case 0x2: {
                boolean open = toggle(ctx, "st_win");
                StringBuilder sb = new StringBuilder("WINDOWS " + (open ? "open" : "close") + ": ");
                for (int p = 1; p <= 4; p++)
                    sb.append(open ? MirrorApi.windowPct(ctx, p, 20) : MirrorApi.window(ctx, p, 2)).append(" | ");
                MirrorApi.file(ctx, sb.toString());
                break;
            }
            case 0x1: {
                boolean on = toggle(ctx, "st_sync");
                MirrorApi.file(ctx, "SYNC " + on + ": " + MirrorApi.rawAc(ctx, "setAcTemperatureControlMode", on ? "0,1" : "0,0"));
                break;
            }
            case 0x9: {
                MirrorApi.file(ctx, "AC OFF BTN: " + MirrorApi.acOff(ctx));
                ctx.getSharedPreferences("mirror", Context.MODE_PRIVATE).edit()
                    .putBoolean("st_ac", false).putBoolean("st_max", false)
                    .putBoolean("st_recirc", false).putBoolean("st_defrost", false).apply();
                break;
            }
            case 0x7: {
                int[] modes = new int[]{1, 3, 6, 5};
                int i = ctx.getSharedPreferences("mirror", Context.MODE_PRIVATE).getInt("air_mode_idx", 0);
                int mode = modes[i % modes.length];
                ctx.getSharedPreferences("mirror", Context.MODE_PRIVATE).edit()
                    .putInt("air_mode_idx", (i + 1) % modes.length).apply();
                MirrorApi.file(ctx, "AIR MODE " + mode + ": " + MirrorApi.acWindMode(ctx, mode));
                break;
            }
            case 0x8: {
                boolean on = toggle(ctx, "st_ac");
                MirrorApi.file(ctx, "AC " + (on ? "ON" : "OFF") + ": " + MirrorApi.acComp(ctx, on));
                break;
            }
            default: MirrorApi.file(ctx, "BLE unmapped k=" + k + (up ? " up" : " down")); break;
        }
    }

    /** Knob push: 0x01 = knob 1, 0x02 = knob 2. */

    /** cmd 0x08 frame: AA 66 08 11 <knob 0x20|0x21> ... <counter> <sum>; counter delta = direction. */
    private static void handleKnobFrame(Context ctx, byte[] v) {
        int knob = ((v[4] & 0xFF) == 0x20) ? 0 : 1;
        int count = v[7] & 0xFF;
        int prev = lastKnobCount[knob];
        lastKnobCount[knob] = count;
        if (prev < 0) return;
        int delta = count - prev;
        if (delta > 128) delta -= 256;
        if (delta < -128) delta += 256;
        if (delta == 0) return;
        final int steps = Math.min(Math.abs(delta), 5);
        final boolean right = delta > 0;
        MirrorApi.file(ctx, "BLE knob" + (knob + 1) + (right ? " right" : " left") + " steps=" + steps);
        new android.os.Handler(android.os.Looper.getMainLooper()).post(() -> {
            for (int i = 0; i < steps; i++) {
                if (knob == 0) MirrorApi.acFanStep(ctx, right ? 1 : -1);
                else MirrorApi.acTempStep(ctx, right ? 1 : -1);
            }
        });
    }

    private static void handleKnobPush(Context ctx, int knob) {
        MirrorApi.file(ctx, "BLE knob" + knob + " push");
        if (knob == 1) MirrorApi.file(ctx, MirrorApi.acComp() == 1 ? MirrorApi.acOff(ctx) : MirrorApi.acAuto(ctx, 24));
        else MirrorApi.media(ctx, "play");
    }

    private static void onPress(Context ctx) {
        long now = System.currentTimeMillis();
        boolean dbl = now - lastPress < 1200;
        lastPress = now;
        String act = action(ctx);
        MirrorApi.file(ctx, "BLE press action=" + act + (dbl ? " (double)" : ""));
        try {
            if (dbl) { MirrorApi.media(ctx, "next"); return; }
            if ("windows".equals(act)) {
                String pct = MirrorApi.windowsAll(ctx, MirrorApi.WIN_OPEN);
                MirrorApi.file(ctx, "BLE -> " + pct);
            } else if ("ac".equals(act)) {
                MirrorApi.refresh(ctx);
                boolean on = MirrorApi.acComp() == 1;
                MirrorApi.file(ctx, "BLE -> AC " + (on ? "OFF" : "ON"));
                MirrorApi.file(ctx, "BLE -> " + (on ? MirrorApi.acOff(ctx) : MirrorApi.acAuto(ctx, 24)));
            } else {
                MirrorApi.media(ctx, "play");
            }
        } catch (Throwable t) {
            MirrorApi.file(ctx, "BLE action ERR " + MirrorApi.root(t));
        }
    }
}
