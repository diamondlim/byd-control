package com.hermes.mirrorauto;

import android.content.Context;
import android.util.Log;

/**
 * Direct access to BYD's body HAL.
 *
 * The android.hardware.bydauto.* classes are not on the platform classpath on DiLink 5; they come
 * from BydAutoService.apk, whose dex is packed into this APK as classes2.dex. Bundling (rather than
 * DexClassLoader) is what lets us *subclass* AbsBYDAutoGearboxListener.
 *
 * The device getters answer 0 to a third-party caller, but the listener callbacks carry real values
 * — that is how Beetle Launcher shows gear, and it is what this class relies on.
 */
public final class MirrorApi {
    public static volatile int hvV1 = -1, hvV2 = -1, hvC1 = -1, hvC2 = -1;

    /** HV pack voltage from the motor MCU bus-voltage push (DiLink 5: no getter, only listener). */
    private static Object otaDev;
    private static double lastHvLog = 0;
    /** HV pack voltage from the OTA device (what BYD Trip Stats uses: getBatteryVoltage ~563 V). */
    public static int hvFromOta(Context ctx) {
        try {
            if (otaDev == null) {
                otaDev = Class.forName("android.hardware.bydauto.ota.BYDAutoOtaDevice")
                        .getMethod("getInstance", Context.class).invoke(null, ctx.getApplicationContext());
            }
            Object v = otaDev.getClass().getMethod("getBatteryVoltage").invoke(otaDev);
            double d = ((Number) v).doubleValue();
            if (d > 1) { if (lastHvLog == 0 || Math.abs(d - lastHvLog) > 1) { lastHvLog = d; file(ctx, "HV ota=" + d); } return (int) Math.round(d); }
            if (lastHvLog != -2) { lastHvLog = -2; file(ctx, "HV ota returned " + v); }
            return -1;
        } catch (Throwable t) {
            if (lastHvLog != -3) { lastHvLog = -3; file(ctx, "HV ota ERR " + root(t)); }
            return -1;
        }
    }

    public static int hvLocal() {
        int v = -1;
        if (hvV1 > 0 && hvV1 != 65535 && hvV1 < 1000) v = hvV1;
        if (hvV2 > 0 && hvV2 != 65535 && hvV2 < 1000) v = Math.max(v, hvV2);
        return v;
    }
    /** Pack current from the motor-MCU push (raw ints as delivered; -1 = none). */
    public static int hvCurrent() {
        int c = -1;
        if (hvC1 > 0 && hvC1 != 65535 && hvC1 < 2000) c = hvC1;
        if (hvC2 > 0 && hvC2 != 65535 && hvC2 < 2000) c = Math.max(c, hvC2);
        return c;
    }

    public static final String TAG = "MirrorAuto";

    public static final int FOLD = 1;
    public static final int UNFOLD = 2;

    // GEARBOX_AUTO_MODE_*
    public static final int GEAR_P = 1, GEAR_R = 2, GEAR_N = 3, GEAR_D = 4, GEAR_M = 5, GEAR_S = 6;

    private static volatile int gear = -1;
    private static volatile int gearRaw = -1;
    private static volatile int folded = -1;
    private static volatile long lastGearAt = 0;
    private static volatile boolean gotCallback = false;

    private static android.hardware.bydauto.gearbox.BYDAutoGearboxDevice gearDev;
    private static Object mirDev;
    private static Object setDev;
    private static Object bodyDev;   // reflective: the stub jar predates this method set
    private static Object lightDev;  // android.hardware.bydauto.light.BYDAutoLightDevice
    private static Object acDev;     // android.hardware.bydauto.ac.BYDAutoAcDevice
    private static Object seatDev;   // android.hardware.bydauto.seat.BYDAutoSeatDevice
    private static Object speedDev;
    private static Object panoDev;   // android.hardware.bydauto.panorama.BYDAutoPanoramaDevice  // android.hardware.bydauto.speed.BYDAutoSpeedDevice

    /** BYDAutoAcDevice constants used here. */
    public static final int AC_SRC_UI = 0;            // AC_CTRL_SOURCE_UI_KEY
    public static final int AC_MODE_AUTO = 0, AC_MODE_MANUAL = 1;
    public static final int AC_COMP_OFF = 0, AC_COMP_ON = 1;
    public static final int AC_VENT_OFF = 0, AC_VENT_ON = 1;

    private static volatile int acMode = -1, acWind = -1, acVent = -1, acComp = -1, acTemp = -1;

    /** DAYTIME_LIGHT_* values from BYDAutoLightDevice. */
    public static final int DRL_INVALID = 0, DRL_OPEN = 1, DRL_CLOSE = 2, DRL_UNDEFINED = 3;

    private static volatile int drl = -1;

    /** Reverse-radar: nearest positive zone distance (units as the car reports), -1 none, -2 error. */
    private static Object radarDev;
    private static volatile int[] radarDist;
    private static boolean radarListener;
    public static void radarListen(Context ctx) {
        if (radarListener) return;
        radarListener = true;
        try {
            if (radarDev == null) {
                Class<?> c = Class.forName("android.hardware.bydauto.radar.BYDAutoRadarDevice");
                radarDev = c.getMethod("getInstance", Context.class).invoke(null, ctx.getApplicationContext());
            }
            android.hardware.bydauto.radar.AbsBYDAutoRadarListener l =
                    new android.hardware.bydauto.radar.AbsBYDAutoRadarListener() {
                        @Override
                        public void onRadarObstacleDistanceChanged(int area, int distance) {
                            int[] d = radarDist;
                            if (d == null) { d = new int[8]; radarDist = d; }
                            if (area >= 0 && area < d.length) d[area] = distance;
                        }
                    };
            ((android.hardware.bydauto.radar.BYDAutoRadarDevice) radarDev).registerListener(l);
            // also seed from the getter
            int[] seed = (int[]) radarDev.getClass().getMethod("getAllRadarDistance").invoke(radarDev);
            if (seed != null && seed.length > 0) radarDist = seed;
        } catch (Throwable t) {
            radarListener = false;
            file(ctx, "radar listen ERR " + root(t));
        }
    }
    public static String radarRaw() {
        int[] d = radarDist;
        return d == null ? "null" : java.util.Arrays.toString(d);
    }
    public static int radarMin(Context ctx) {
        try {
            int[] d;
            radarListen(ctx);
            d = radarDist;
            if (d == null) {
                if (radarDev == null) {
                    Class<?> c = Class.forName("android.hardware.bydauto.radar.BYDAutoRadarDevice");
                    radarDev = c.getMethod("getInstance", Context.class).invoke(null, ctx.getApplicationContext());
                }
                d = (int[]) radarDev.getClass().getMethod("getAllRadarDistance").invoke(radarDev);
            }
            if (d == null) return -1;
            int min = -1;
            for (int v : d) if (v > 0 && (min < 0 || v < min)) min = v;
            return min;
        } catch (Throwable t) {
            return -2;
        }
    }

    private static Object ambDev;
    private static Object ambDev(Context ctx) {
        if (ambDev == null) {
            try {
                ambDev = Class.forName("android.hardware.bydauto.setting.BYDAutoSettingDevice")
                        .getMethod("getInstance", Context.class).invoke(null, ctx.getApplicationContext());
            } catch (Throwable t) {
                return null;
            }
        }
        return ambDev;
    }
    public static int ambColor(Context ctx) {
        try {
            if (ambDev(ctx) == null) return -1;
            Object o = ambDev(ctx).getClass().getMethod("getIALColor", int.class).invoke(ambDev, 1);
            return o instanceof Integer ? (Integer) o : -1;
        } catch (Throwable t) { return -1; }
    }
    public static void ambSet(Context ctx, int colour) {
        try {
            Object d = ambDev(ctx);
            if (d == null) return;
            java.lang.reflect.Method m = d.getClass().getMethod("setIALColor", int.class, int.class, int.class);
            for (int a = 1; a <= 3; a++) m.invoke(d, a, colour, 0);
        } catch (Throwable t) { }
    }

    private MirrorApi() {
    }

    public static synchronized void init(Context ctx) {
        if (gearDev == null) {
            try {
                gearDev = android.hardware.bydauto.gearbox.BYDAutoGearboxDevice.getInstance(ctx.getApplicationContext());
                android.hardware.bydauto.gearbox.AbsBYDAutoGearboxListener l = new android.hardware.bydauto.gearbox.AbsBYDAutoGearboxListener() {
                    @Override
                    public void onGearboxAutoModeTypeChanged(int v) {
                        gear = v;
                        gotCallback = true;
                        lastGearAt = System.currentTimeMillis();
                        Log.i(TAG, "gear mode -> " + v);
                        file(ctx, "CALLBACK gear mode=" + v);
                    }

                    @Override
                    public void onCurrentGearChanged(int v) {
                        gearRaw = v;
                        Log.i(TAG, "gear raw -> " + v);
                        file(ctx, "CALLBACK gear raw=" + v);
                    }
                };
                try {
                    gearDev.registerListener(l, new int[]{555745336});   // GEARBOX_AUTO_MODE_TYPE
                    file(ctx, "registered with feature id");
                } catch (Throwable t) {
                    file(ctx, "feature register failed: " + root(t));
                }
                gearDev.registerListener(l);
                file(ctx, "registered (no feature list)");
                // The TsManager bind completes asynchronously; a registration made before it settles
                // is silently dropped, so retry until the first callback arrives.
                final Context app = ctx.getApplicationContext();
                new Thread(() -> {
                    for (int i = 0; i < 24 && !gotCallback; i++) {
                        try { Thread.sleep(5000); } catch (InterruptedException e) { return; }
                        try {
                            gearDev.registerListener(l);
                            file(app, "re-registered attempt " + (i + 1));
                        } catch (Throwable t) {
                            file(app, "re-register failed: " + root(t));
                        }
                    }
                }).start();
            } catch (Throwable t) {
                Log.e(TAG, "gearbox init: " + root(t));
            }
        }
        if (mirDev == null) {
            try {
                Class<?> mc = Class.forName("android.hardware.bydauto.doormirror.BYDAutoRearViewMirrorDevice");
                mirDev = mc.getMethod("getInstance", Context.class).invoke(null, ctx.getApplicationContext());
                Log.i(TAG, "mirror device ready");
            } catch (Throwable t) {
                Log.e(TAG, "mirror init: " + root(t));
            }
        }
        if (lightDev == null) {
            try {
                Class<?> lc = Class.forName("android.hardware.bydauto.light.BYDAutoLightDevice");
                lightDev = lc.getMethod("getInstance", Context.class).invoke(null, ctx.getApplicationContext());
                Log.i(TAG, "light device ready");
                try {
                    android.hardware.bydauto.light.AbsBYDAutoLightListener ll =
                        new android.hardware.bydauto.light.AbsBYDAutoLightListener() {
                            @Override public void onTurnLightStateChanged(int v) {
                                file(ctx, "LIGHT turn=" + v);
                            }
                            @Override public void onTurnLightStateChanged(int a, int b) {
                                file(ctx, "LIGHT turn2=" + a + "," + b);
                            }
                            @Override public void onTurnLightFlashStateChanged(int v) {
                                file(ctx, "LIGHT flash=" + v);
                            }
                        };
                    lightDev.getClass().getMethod("registerListener",
                        android.hardware.bydauto.light.AbsBYDAutoLightListener.class)
                        .invoke(lightDev, ll);
                    file(ctx, "light listener registered");
                } catch (Throwable t) {
                    file(ctx, "light listener ERR " + root(t));
                }
            } catch (Throwable t) {
                Log.e(TAG, "light init: " + root(t));
                file(ctx, "light device ERR " + root(t));
            }
        }
        if (hvV1 < 0) {
            try {
                Class<?> cc = Class.forName("android.hardware.bydauto.collectdata.BYDAutoCollectDataDevice");
                Object cdev = cc.getMethod("getInstance", Context.class).invoke(null, ctx.getApplicationContext());
                android.hardware.bydauto.collectdata.AbsBYDAutoCollectDataListener cl =
                    new android.hardware.bydauto.collectdata.AbsBYDAutoCollectDataListener() {
                        @Override public void onMotorMCUGeneratrixVolt(int a, int b) {
                            int prev = hvLocal();
                            hvV1 = a; hvV2 = b;
                            int now = hvLocal();
                            if (now >= 0 && (prev < 0 || Math.abs(now - prev) >= 2)) {
                                file(ctx, "HV volt " + now + " (raw " + a + "," + b + ")");
                            }
                        }
                        @Override public void onMotorMCUGeneratrixCurrent(int a, int b) {
                            if (hvC1 != a || hvC2 != b) file(ctx, "HV cur " + a + "," + b);
                            hvC1 = a; hvC2 = b;
                        }
                    };
                cdev.getClass().getMethod("registerListener",
                    android.hardware.bydauto.collectdata.AbsBYDAutoCollectDataListener.class)
                    .invoke(cdev, cl);
                file(ctx, "collectdata listener registered");
            } catch (Throwable t) {
                file(ctx, "collectdata listener ERR " + root(t));
            }
        }
        if (setDev == null) {
            try {
                Class<?> st = Class.forName("android.hardware.bydauto.setting.BYDAutoSettingDevice");
                setDev = st.getMethod("getInstance", Context.class).invoke(null, ctx.getApplicationContext());
                Log.i(TAG, "setting device ready");
            } catch (Throwable t) {
                file(ctx, "setting device ERR " + root(t));
            }
        }
        if (panoDev == null) {
            try {
                Class<?> pc = Class.forName("android.hardware.bydauto.panorama.BYDAutoPanoramaDevice");
                panoDev = pc.getMethod("getInstance", Context.class).invoke(null, ctx.getApplicationContext());
                Log.i(TAG, "pano device ready");
            } catch (Throwable t) {
                file(ctx, "pano device ERR " + root(t));
            }
        }
        if (speedDev == null) {
            try {
                Class<?> sc = Class.forName("android.hardware.bydauto.speed.BYDAutoSpeedDevice");
                speedDev = sc.getMethod("getInstance", Context.class).invoke(null, ctx.getApplicationContext());
                Log.i(TAG, "speed device ready");
            } catch (Throwable t) {
                file(ctx, "speed device ERR " + root(t));
            }
        }
        if (seatDev == null) {
            try {
                Class<?> sc = Class.forName("android.hardware.bydauto.seat.BYDAutoSeatDevice");
                seatDev = sc.getMethod("getInstance", Context.class).invoke(null, ctx.getApplicationContext());
                Log.i(TAG, "seat device ready");
            } catch (Throwable t) {
                file(ctx, "seat device ERR " + root(t));
            }
        }
        if (acDev == null) {
            try {
                Class<?> ac = Class.forName("android.hardware.bydauto.ac.BYDAutoAcDevice");
                acDev = ac.getMethod("getInstance", Context.class).invoke(null, ctx.getApplicationContext());
                Log.i(TAG, "ac device ready");
            } catch (Throwable t) {
                Log.e(TAG, "ac init: " + root(t));
                file(ctx, "ac device ERR " + root(t));
            }
        }
        refresh(ctx);
    }

    public static void refresh(Context ctx) {
        try {
            if (mirDev != null) {
                folded = (int) mirDev.getClass().getMethod("getAutoExternalRearMirrorFoldedState").invoke(mirDev);
            }
        } catch (Throwable t) {
            Log.e(TAG, "read folded: " + root(t));
        }
        try {
            if (gearDev != null) {
                int g = (int) gearDev.getClass().getMethod("getGear").invoke(gearDev);
                if (g != 0) {
                    gear = g;
                    lastGearAt = System.currentTimeMillis();
                }
                int r = (int) gearDev.getClass().getMethod("getGearboxAutoModeLevel").invoke(gearDev);
                if (r != 0) gearRaw = r;
            }
        } catch (Throwable t) {
            Log.e(TAG, "read gear: " + root(t));
        }
        try {
            int d = settingGet(ctx, "daytime_running_light");
            if (d == 0 || d == 1) drl = d == 0 ? DRL_CLOSE : DRL_OPEN;
        } catch (Throwable t) {
            Log.e(TAG, "read drl: " + root(t));
        }
        try {
            if (acDev != null) {
                acMode = (int) acDev.getClass().getMethod("getAcControlMode").invoke(acDev);
                acWind = (int) acDev.getClass().getMethod("getAcWindLevel").invoke(acDev);
                acVent = (int) acDev.getClass().getMethod("getAcVentilationState").invoke(acDev);
                acComp = (int) acDev.getClass().getMethod("getAcCompressorMode").invoke(acDev);
                try {
                    acTemp = (int) acDev.getClass().getMethod("getTemprature", int.class).invoke(acDev, 1);
                } catch (Throwable ignored) {
                }
            }
        } catch (Throwable t) {
            Log.e(TAG, "read ac: " + root(t));
        }
    }

    public static int gear() {
        return gear;
    }

    public static int gearRaw() {
        return gearRaw;
    }

    public static int folded() {
        return folded;
    }

    public static long gearAgeMs() {
        return lastGearAt == 0 ? -1 : System.currentTimeMillis() - lastGearAt;
    }

    public static int fold(Context ctx) {
        return setFold(ctx, FOLD);
    }

    public static int unfold(Context ctx) {
        return setFold(ctx, UNFOLD);
    }

    public static int setFold(Context ctx, int value) {
        init(ctx);
        if (mirDev == null) return -1;
        try {
            Object r = mirDev.getClass().getMethod("setAutoExternalRearMirrorFoldState", int.class).invoke(mirDev, value);
            int rc = r instanceof Integer ? (Integer) r : -999;
            try {
                if (bodyDev == null) {
                    bodyDev = Class.forName("android.hardware.bydauto.bodywork.BYDAutoBodyworkDevice")
                        .getMethod("getInstance", Context.class).invoke(null, ctx.getApplicationContext());
                }
                if (bodyDev != null) {
                    Object rb = bodyDev.getClass().getMethod("setAutoExternalRearMirrorFoldState", int.class).invoke(bodyDev, value);
                    file(ctx, "bodywork setFold(" + value + ") rc=" + rb);
                }
            } catch (Throwable t) {
                file(ctx, "bodywork path: " + root(t));
            }
            // The cabin adapter answers -10 for fold; the setting adapter uses a separate path
            // (SettingManagerImpl -> SettingAdapterManager) and is what the car's own UI uses.
            try {
                if (setDev == null) {
                    setDev = Class.forName("android.hardware.bydauto.setting.BYDAutoSettingDevice")
                        .getMethod("getInstance", Context.class).invoke(null, ctx.getApplicationContext());
                }
                if (setDev != null) {
                    Object r2 = setDev.getClass().getMethod("setRearViewMirrorFlip", int.class).invoke(setDev, value);
                    file(ctx, "setRearViewMirrorFlip(" + value + ") rc=" + r2);
                }
            } catch (Throwable t) {
                file(ctx, "setting path: " + root(t));
            }
            Log.i(TAG, "setFold(" + value + ") rc=" + rc);
            file(ctx, "setFold(" + value + ") rc=" + rc);
            refresh(ctx);
            return rc;
        } catch (Throwable t) {
            Log.e(TAG, "setFold: " + root(t));
            return -1;
        }
    }

    /** Turn indicator state: 1 = left, 2 = right (bitmask; 3 = hazard if both bits set). -1 = unavailable. */
    public static int turnSignal(Context ctx) {
        init(ctx);
        if (lightDev == null) return -1;
        try {
            Object v = lightDev.getClass().getMethod("getTurnLightState").invoke(lightDev);
            return v instanceof Integer ? (Integer) v : -1;
        } catch (Throwable t) {
            return -1;
        }
    }

    public static String turnSignalDebug(Context ctx) {
        init(ctx);
        if (lightDev == null) return "lightDev missing";
        StringBuilder sb = new StringBuilder();
        try {
            sb.append("noarg=").append(lightDev.getClass().getMethod("getTurnLightState").invoke(lightDev));
        } catch (Throwable t) { sb.append("noarg=ERR"); }
        for (int i = 0; i <= 5; i++) {
            try {
                sb.append(" g").append(i).append("=")
                  .append(lightDev.getClass().getMethod("getTurnLightState", int.class).invoke(lightDev, i));
            } catch (Throwable t) { sb.append(" g").append(i).append("=ERR"); }
        }
        return sb.toString();
    }

    public static int drl() {
        return drl;
    }

    private static final android.net.Uri CARSETTINGS = android.net.Uri.parse("content://carsettings/settings");

    /** Read an integer from the car's own settings provider (no BYD SDK involved). */
    public static int settingGet(Context ctx, String key) {
        try (android.database.Cursor c = ctx.getContentResolver().query(
                CARSETTINGS, new String[]{"key", "value"}, "key=?", new String[]{key}, null)) {
            if (c != null && c.moveToFirst()) return c.getInt(1);
        } catch (Throwable t) {
            file(ctx, "settingGet " + key + " ERR " + root(t));
        }
        return -1;
    }

    public static boolean settingSet(Context ctx, String key, int value) {
        try {
            android.content.ContentValues cv = new android.content.ContentValues();
            cv.put("value", String.valueOf(value));
            int n = ctx.getContentResolver().update(CARSETTINGS, cv, "key=?", new String[]{key});
            file(ctx, "settingSet " + key + "=" + value + " rows=" + n);
            return n > 0;
        } catch (Throwable t) {
            file(ctx, "settingSet " + key + " ERR " + root(t));
            return false;
        }
    }

    /**
     * Daytime running lights. Two doors, and only one of them does anything on DiLink 5:
     *  - BYDAutoLightDevice.setDayTimeLightState() answers rc=0 and changes nothing (readback stays 1),
     *    the same inert-setter wall as setDelayPowerDownTime;
     *  - the car's own settings provider key `daytime_running_light` (0 = off, 1 = on) is what the
     *    vehicle actually honours, and it is writable with a prot=normal permission.
     * So the provider is the control path and the SDK call is kept only as a logged cross-check.
     */
    public static int setDrl(Context ctx, int value) {
        init(ctx);
        int dbValue = value == DRL_CLOSE ? 0 : 1;
        boolean ok = settingSet(ctx, "daytime_running_light", dbValue);
        int sdkRc = -1;
        if (lightDev != null) {
            try {
                Object r = lightDev.getClass().getMethod("setDayTimeLightState", int.class).invoke(lightDev, value);
                if (r instanceof Integer) sdkRc = (Integer) r;
            } catch (Throwable t) {
                file(ctx, "sdk setDayTimeLightState ERR " + root(t));
            }
        }
        int rb = settingGet(ctx, "daytime_running_light");
        drl = rb == 0 ? DRL_CLOSE : (rb == 1 ? DRL_OPEN : DRL_INVALID);
        String s = "setDrl(" + (value == DRL_CLOSE ? "CLOSE" : "OPEN") + ") provider=" + ok
            + " sdk_rc=" + sdkRc + " readback=" + rb;
        Log.i(TAG, s);
        file(ctx, s);
        return ok ? 0 : -1;
    }


    /** Probe: call setAcControlMode(a, b), wait, and report what the getter says. */
    public static String acProbeMode(Context ctx, int a, int b) {
        init(ctx);
        if (acDev == null) return "ac device missing";
        int rc = acCall("setAcControlMode", a, b);
        try { Thread.sleep(1500); } catch (InterruptedException ignored) { }
        refresh(ctx);
        String s = "AC PROBE mode(" + a + "," + b + ") rc=" + rc + " -> acMode=" + acMode
            + " wind=" + acWind + " vent=" + acVent + " comp=" + acComp;
        Log.i(TAG, s);
        file(ctx, s);
        return s;
    }

    public static String acCompressor(Context ctx, int on) {
        init(ctx);
        if (acDev == null) return "ac device missing";
        int rc = acCall("setAcCompressorMode", AC_SRC_UI, on != 0 ? AC_COMP_ON : AC_COMP_OFF);
        try { Thread.sleep(1200); } catch (InterruptedException ignored) { }
        refresh(ctx);
        String s = "AC COMP " + on + " rc=" + rc + " | " + acDescribe();
        Log.i(TAG, s);
        file(ctx, s);
        return s;
    }


    /** position: 1 = driver (SEAT_MAIN); state/level 0 = off, 1..5 = ventilation level. */
    public static String seatVent(Context ctx, int pos, int level) {
        init(ctx);
        if (seatDev == null) return "seat device missing";
        int rc = -999, rb = -1;
        try {
            Object r = seatDev.getClass().getMethod("setSeatVentilationState", int.class, int.class)
                .invoke(seatDev, pos, level);
            if (r instanceof Integer) rc = (Integer) r;
            try { Thread.sleep(800); } catch (InterruptedException ignored) { }
            Object v = seatDev.getClass().getMethod("getSeatVentilationState", int.class).invoke(seatDev, pos);
            if (v instanceof Integer) rb = (Integer) v;
        } catch (Throwable t) {
            file(ctx, "seatVent ERR " + root(t));
        }
        String s = "SEAT pos=" + pos + " set=" + level + " rc=" + rc + " readback=" + rb;
        Log.i(TAG, s);
        file(ctx, s);
        return s;
    }

    public static int seatVentState(Context ctx, int pos) {
        init(ctx);
        if (seatDev == null) return -1;
        try {
            Object v = seatDev.getClass().getMethod("getSeatVentilationState", int.class).invoke(seatDev, pos);
            if (v instanceof Integer) return (Integer) v;
        } catch (Throwable t) {
            file(ctx, "seatVentState ERR " + root(t));
        }
        return -1;
    }


    /** Dump the seat device's own int constants so the level/off encoding is not guesswork. */
    public static String seatConstants(Context ctx) {
        init(ctx);
        if (seatDev == null) return "seat device missing";
        StringBuilder sb = new StringBuilder("SEATCONST");
        try {
            for (java.lang.reflect.Field f : seatDev.getClass().getFields()) {
                if (f.getType() != int.class) continue;
                String n = f.getName();
                if (!(n.contains("VENT") || n.contains("POSITION") || n.contains("LEVEL") || n.contains("SEAT") || n.contains("OFF") || n.contains("ON"))) continue;
                sb.append(' ').append(n).append('=').append(f.getInt(null));
            }
        } catch (Throwable t) {
            sb.append(" ERR ").append(root(t));
        }
        String s = sb.toString();
        Log.i(TAG, s);
        file(ctx, s);
        return s;
    }


    /** Read every ventilation-related getter for a position (the plain getter lies). */
    public static String seatRead(Context ctx, int pos) {
        init(ctx);
        if (seatDev == null) return "seat device missing";
        StringBuilder sb = new StringBuilder("SEATREAD pos=" + pos);
        for (String m : new String[]{"getSeatVentilationState", "get5LevelSeatVentilatingState",
                                     "get5LevelSeatVentilatingLevel", "get5LevelSeatVentilatingMode"}) {
            try {
                Object v = seatDev.getClass().getMethod(m, int.class).invoke(seatDev, pos);
                sb.append(' ').append(m.replace("get", "")).append('=').append(v);
            } catch (Throwable t) {
                sb.append(' ').append(m.replace("get", "")).append("=ERR");
            }
        }
        String s = sb.toString();
        Log.i(TAG, s);
        file(ctx, s);
        return s;
    }


    /** 5-level seat ventilation via the SETTING device (mirror-style path); pos 1 = driver. */
    public static String seatVent5(Context ctx, int pos, int state) {
        init(ctx);
        if (setDev == null) return "setting device missing";
        StringBuilder sb = new StringBuilder("SEAT5 pos=" + pos + " before");
        try {
            Object b = setDev.getClass().getMethod("get5LevelSeatVentilatingState", int.class).invoke(setDev, pos);
            sb.append('=').append(b);
        } catch (Throwable t) { sb.append("=ERR"); }
        int rc = -999;
        try {
            Object r = setDev.getClass().getMethod("set5LevelSeatVentilatingState", int.class, int.class)
                .invoke(setDev, pos, state);
            if (r instanceof Integer) rc = (Integer) r;
        } catch (Throwable t) { sb.append(" ERR ").append(root(t)); }
        try { Thread.sleep(900); } catch (InterruptedException ignored) { }
        sb.append(" set=").append(state).append(" rc=").append(rc).append(" after");
        try {
            Object a = setDev.getClass().getMethod("get5LevelSeatVentilatingState", int.class).invoke(setDev, pos);
            sb.append('=').append(a);
        } catch (Throwable t) { sb.append("=ERR"); }
        String s = sb.toString();
        Log.i(TAG, s);
        file(ctx, s);
        return s;
    }


    /** Try every state value on the setting device, logging every readable seat-vent getter. */
    public static String seatSweep(Context ctx, int pos) {
        init(ctx);
        if (setDev == null) return "setting device missing";
        StringBuilder out = new StringBuilder("SEATSWEEP pos=" + pos);
        for (int st = 0; st <= 5; st++) {
            int rc = -999;
            try {
                Object r = setDev.getClass().getMethod("set5LevelSeatVentilatingState", int.class, int.class)
                    .invoke(setDev, pos, st);
                if (r instanceof Integer) rc = (Integer) r;
            } catch (Throwable t) { out.append(" set").append(st).append("=ERR"); continue; }
            try { Thread.sleep(1200); } catch (InterruptedException ignored) { }
            out.append(" | st=").append(st).append(" rc=").append(rc);
            out.append(" a=").append(seatGetter("getSeatVentilatingState", pos));
            out.append(" b=").append(seatGetter("getSeatVentilatingState2", pos));
            out.append(" c=").append(seatGetter0("getDriverSeatVentilating437State"));
            out.append(" d=").append(seatGetter0("getSeatVentilatingNotL1PState"));
        }
        String s = out.toString();
        Log.i(TAG, s);
        file(ctx, s);
        return s;
    }

    private static String seatGetter(String m, int pos) {
        try {
            Object v = setDev.getClass().getMethod(m, int.class).invoke(setDev, pos);
            return String.valueOf(v);
        } catch (Throwable t) { return "E"; }
    }

    private static String seatGetter0(String m) {
        try {
            Object v = setDev.getClass().getMethod(m).invoke(setDev);
            return String.valueOf(v);
        } catch (Throwable t) { return "E"; }
    }


    /**
     * Seat ventilation via the SETTING device, matching OverDrive's proven path:
     * setSeatVentilatingState(position, level) with 1 = off, 2 = low, 3 = high.
     * (The BYDAutoSeatDevice constants HIGH=1/LOW=2/OFF=3 belong to a different, inert API.)
     */
    public static String seatSet(Context ctx, int pos, int level) {
        init(ctx);
        if (setDev == null) return "setting device missing";
        int rc = -999;
        String err = "";
        try {
            java.lang.reflect.Method m = setDev.getClass().getMethod("setSeatVentilatingState", int.class, int.class);
            Object r = m.invoke(setDev, pos, level);
            if (r instanceof Integer) rc = (Integer) r;
        } catch (Throwable t) {
            err = " " + root(t);
        }
        String rb = "?";
        try {
            Object v = setDev.getClass().getMethod("getSeatVentilatingState", int.class).invoke(setDev, pos);
            rb = String.valueOf(v);
        } catch (Throwable t) {
            rb = "E";
        }
        String s = "SEATSET pos=" + pos + " level=" + level + " rc=" + rc + " readback=" + rb + err;
        Log.i(TAG, s);
        file(ctx, s);
        return s;
    }


    private static volatile double speedKmh = -1;

    public static void onLocation(android.location.Location l) {
        if (l != null && l.hasSpeed()) speedKmh = l.getSpeed() * 3.6;
    }

    /** Car speed in km/h from the BYD speed device (getCurrentSpeed returns double). */
    public static double carSpeedKmh() {
        if (speedDev == null) return -1;
        try {
            Object v = speedDev.getClass().getMethod("getCurrentSpeed").invoke(speedDev);
            if (v instanceof Number) return ((Number) v).doubleValue();
        } catch (Throwable t) {
            file(null, "carSpeed ERR " + root(t));
        }
        return -1;
    }

    /** True if the given package currently has a resumed activity (UsageStats, needs get_usage_stats appop). */
    public static boolean isForeground(Context ctx, String pkg) {
        try {
            android.app.usage.UsageStatsManager usm = (android.app.usage.UsageStatsManager)
                ctx.getSystemService(Context.USAGE_STATS_SERVICE);
            if (usm == null) return false;
            long now = System.currentTimeMillis();
            android.app.usage.UsageEvents ev = usm.queryEvents(now - 120000, now);
            android.app.usage.UsageEvents.Event e = new android.app.usage.UsageEvents.Event();
            boolean fg = false;
            while (ev.hasNextEvent()) {
                ev.getNextEvent(e);
                if (!pkg.equals(e.getPackageName())) continue;
                int t = e.getEventType();
                if (t == android.app.usage.UsageEvents.Event.ACTIVITY_RESUMED
                        || t == android.app.usage.UsageEvents.Event.MOVE_TO_FOREGROUND) fg = true;
                else if (t == android.app.usage.UsageEvents.Event.ACTIVITY_PAUSED
                        || t == android.app.usage.UsageEvents.Event.MOVE_TO_BACKGROUND) fg = false;
            }
            return fg;
        } catch (Throwable t) {
            return false;
        }
    }

    public static double speedKmh() {
        return speedKmh;
    }


    /**
     * Launch the BYD 360 view. Android 11 drops activity starts from a background app, so a 1x1
     * transparent overlay is attached first (SYSTEM_ALERT_WINDOW makes the app "visible" for the
     * background-activity-start check), then removed once AVM is up.
     */
    /** Panorama AVM: setPanoParams(output, mode, rotation); mode 1 = enter, 2 = exit. */
    public static String panoSet(Context ctx, int output, int mode, int rotation) {
        init(ctx);
        if (panoDev == null) return "pano device missing";
        int rc = -999;
        String err = "";
        try {
            java.lang.reflect.Method m = panoDev.getClass().getMethod("setPanoParams", int.class, int.class, int.class);
            Object r = m.invoke(panoDev, output, mode, rotation);
            if (r instanceof Integer) rc = (Integer) r;
        } catch (Throwable t) {
            err = " " + root(t);
        }
        String s = "PANO out=" + output + " mode=" + mode + " rot=" + rotation + " rc=" + rc + err;
        Log.i(TAG, s);
        file(ctx, s);
        return s;
    }

    public static boolean startAvm(Context ctx) {
        final android.view.WindowManager wm =
            (android.view.WindowManager) ctx.getSystemService(Context.WINDOW_SERVICE);
        final android.os.Handler h = new android.os.Handler(android.os.Looper.getMainLooper());
        final android.view.View[] probe = new android.view.View[1];
        final java.util.concurrent.CountDownLatch latch = new java.util.concurrent.CountDownLatch(1);
        // Views must be created on a Looper thread, so the overlay goes through the main looper.
        h.post(() -> {
            try {
                android.view.View v = new android.view.View(ctx);
                v.setBackgroundColor(0x01000000);   // must actually draw to count as a visible window
                android.view.WindowManager.LayoutParams lp = new android.view.WindowManager.LayoutParams(
                    8, 8,
                    android.view.WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
                    android.view.WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE
                        | android.view.WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE,
                    android.graphics.PixelFormat.TRANSLUCENT);
                lp.gravity = android.view.Gravity.TOP | android.view.Gravity.START;
                wm.addView(v, lp);
                probe[0] = v;
            } catch (Throwable t) {
                file(ctx, "avm overlay ERR " + root(t));
            } finally {
                latch.countDown();
            }
        });
        try { latch.await(2, java.util.concurrent.TimeUnit.SECONDS); } catch (InterruptedException ignored) { }
        boolean started = false;
        try {
            android.content.Intent i = new android.content.Intent();
            i.setClassName("com.byd.avm", "com.byd.avm.MainActivity");
            i.addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK);
            ctx.startActivity(i);
            started = true;
            file(ctx, "avm start requested (overlay=" + (probe[0] != null) + ")");
        } catch (Throwable t) {
            file(ctx, "avm start ERR " + root(t));
        }
        try { Thread.sleep(1500); } catch (InterruptedException ignored) { }
        h.post(() -> {
            if (probe[0] != null) {
                try { wm.removeView(probe[0]); } catch (Throwable ignored) { }
            }
        });
        return started;
    }

    /** AVM via BYDAutoADASDevice.setAVMSwitchState: 1 = AVM_FUNCTION_OFF, 2 = AVM_FUNCTION_ON. */
    private static Object adasDev;
    public static String avmSet(Context ctx, int state) {
        init(ctx);
        if (adasDev == null) {
            try {
                Class<?> c = Class.forName("android.hardware.bydauto.adas.BYDAutoADASDevice");
                adasDev = c.getMethod("getInstance", Context.class).invoke(null, ctx.getApplicationContext());
            } catch (Throwable t) {
                file(ctx, "adas device ERR " + root(t));
            }
        }
        if (adasDev == null) return "adas device missing";
        int rc = -999; String err = ""; int rb = -1;
        try {
            rc = (int) adasDev.getClass().getMethod("setAVMSwitchState", int.class).invoke(adasDev, state);
        } catch (Throwable t) { err = " " + root(t); }
        try {
            rb = (int) adasDev.getClass().getMethod("getAVMSwitchState").invoke(adasDev);
        } catch (Throwable ignored) { }
        String s = "AVMSW set=" + state + " rc=" + rc + " readback=" + rb + err;
        Log.i(TAG, s);
        file(ctx, s);
        return s;
    }

    public static void closeAvm(Context ctx) {
        // A HOME intent does not finish com.byd.avm (the system app keeps its activity/window), and
        // killing the process is worse: it dies without telling the MCU to stop, so the live 360
        // overlay stays on screen. Keep the gentle path and let setAVMSwitchState(1) do the work.
        try {
            android.content.Intent home = new android.content.Intent(android.content.Intent.ACTION_MAIN);
            home.addCategory(android.content.Intent.CATEGORY_HOME);
            home.addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK);
            ctx.startActivity(home);
            file(ctx, "avm close (home)");
        } catch (Throwable t) {
            file(ctx, "avm close ERR " + root(t));
        }
    }

    public static String acDescribe() {
        return "acMode=" + acMode + " wind=" + acWind + " vent=" + acVent + " comp=" + acComp
            + " temp=" + acTemp;
    }

    public static int acMode() {
        return acMode;
    }

    public static int acComp() {
        return acComp;
    }

    public static int acVent() {
        return acVent;
    }
    private static int acCall(String method, int a, int b) {
        try {
            Object r = acDev.getClass().getMethod(method, int.class, int.class).invoke(acDev, a, b);
            return r instanceof Integer ? (Integer) r : -999;
        } catch (Throwable t) {
            return -999;
        }
    }

    /** Parked: ventilation fan only — compressor off, manual control, fan level 3. */
    public static String acFan(Context ctx) {
        init(ctx);
        if (acDev == null) return "ac device missing";
        int c1 = acCall("setAcCompressorMode", AC_SRC_UI, AC_COMP_OFF);
        int c2 = acCall("setAcControlMode", AC_SRC_UI, AC_MODE_MANUAL);
        int c3 = acCall("setAcVentilationState", AC_SRC_UI, AC_VENT_ON);
        int c4 = acCall("setAcWindLevel", AC_SRC_UI, 3);
        refresh(ctx);
        String s = "AC FAN comp=" + c1 + " mode=" + c2 + " vent=" + c3 + " wind=" + c4 + " | " + acDescribe();
        Log.i(TAG, s);
        file(ctx, s);
        return s;
    }

    /** Driving: climate AUTO at the requested temperature (integer °C; the API takes half-degrees). */
    public static String acAuto(Context ctx, int tempC) {
        init(ctx);
        if (acDev == null) return "ac device missing";
        int value = tempC;   // whole degrees: 48 was clamped to HI, so the setter is not in half-degrees
        // AUTO has to own the compressor: leaving it off (as fan mode does) makes the car drop
        // back to manual + fan after a few seconds.
        int c0 = acCall("setAcCompressorMode", AC_SRC_UI, AC_COMP_ON);
        int c1 = acCall("setAcControlMode", AC_SRC_UI, AC_MODE_AUTO);
        int c2 = -999;
        try {
            Object r = acDev.getClass().getMethod("setAcTemperature", int.class, int.class, int.class, int.class)
                .invoke(acDev, 0, value, 0, 0);   // type=main, whole °C, tempSource, celsius
            if (r instanceof Integer) c2 = (Integer) r;
        } catch (Throwable t) {
            file(ctx, "setAcTemperature ERR " + root(t));
        }
        try { Thread.sleep(900); } catch (InterruptedException ignored) { }
        refresh(ctx);
        String s = "AC AUTO " + tempC + "C comp=" + c0 + " mode=" + c1 + " temp=" + c2 + " | " + acDescribe();
        Log.i(TAG, s);
        file(ctx, s);
        return s;
    }

    public static String acOff(Context ctx) {
        init(ctx);
        if (acDev == null) return "ac device missing";
        int c0 = acCall("setAcControlMode", AC_SRC_UI, AC_MODE_MANUAL);
        int c2 = acCall("setAcVentilationState", AC_SRC_UI, AC_VENT_OFF);
        try { Thread.sleep(600); } catch (InterruptedException ignored) { }
        int c3 = acCall("setAcWindLevel", AC_SRC_UI, 0);
        try { Thread.sleep(600); } catch (InterruptedException ignored) { }
        int c1 = acCall("setAcCompressorMode", AC_SRC_UI, AC_COMP_OFF);
        try { Thread.sleep(900); } catch (InterruptedException ignored) { }
        refresh(ctx);
        String s = "AC OFF mode=" + c0 + " comp=" + c1 + " wind=" + c3 + " vent=" + c2 + " | " + acDescribe();
        Log.i(TAG, s);
        file(ctx, s);
        return s;
    }

    public static String describe() {
        return "gear=" + gear + " raw=" + gearRaw + " folded=" + folded + " drl=" + drl + " ageMs=" + gearAgeMs();
    }

    static void file(Context ctx, String s) {
        try {
            java.io.File f = new java.io.File(ctx.getExternalFilesDir(null), "mirror.log");
            java.io.FileWriter w = new java.io.FileWriter(f, true);
            w.write(new java.text.SimpleDateFormat("HH:mm:ss", java.util.Locale.US).format(new java.util.Date())
                + " " + s + "\n");
            w.close();
        } catch (Throwable ignored) {
        }
    }

    /**
     * MCU power-rail hold. Same call OverDrive uses: BYDAutoPowerDevice.set({-1442840502}, intValue).
     * value 1 = request MCU wake (keeps the DC-DC feeding the head unit alive), 0 = allow sleep.
     */
    public static int mcuPower(Context ctx, int value) {
        try {
            Class<?> devCls = Class.forName("android.hardware.bydauto.power.BYDAutoPowerDevice");
            Object dev = devCls.getMethod("getInstance", Context.class).invoke(null, ctx.getApplicationContext());
            if (dev == null) return -1;
            Class<?> evCls = Class.forName("android.hardware.bydauto.BYDAutoEventValue");
            Object ev = evCls.getConstructor().newInstance();
            evCls.getField("intValue").setInt(ev, value);
            java.lang.reflect.Method set = dev.getClass().getMethod("set", int[].class, evCls);
            Object rc = set.invoke(dev, new int[]{-1442840502}, ev);
            int code = rc instanceof Integer ? (Integer) rc : (rc instanceof Boolean ? ((Boolean) rc ? 0 : -1) : 0);
            file(ctx, "mcuPower(" + value + ") rc=" + code);
            return code;
        } catch (Throwable t) {
            file(ctx, "mcuPower(" + value + ") ERR: " + root(t));
            return -999;
        }
    }

    static String root(Throwable t) {
        while (t.getCause() != null) t = t.getCause();
        return t.getClass().getSimpleName() + ": " + t.getMessage();
    }

    // ---------------- windows ----------------
    public static final int WIN_FL = 1, WIN_FR = 2, WIN_RL = 3, WIN_RR = 4;
    public static final int WIN_OPEN = 1, WIN_CLOSE = 2, WIN_STOP = 3;

    private static Object body(Context ctx) {
        init(ctx);
        if (bodyDev == null) {
            try {
                bodyDev = Class.forName("android.hardware.bydauto.bodywork.BYDAutoBodyworkDevice")
                    .getMethod("getInstance", Context.class).invoke(null, ctx.getApplicationContext());
            } catch (Throwable t) {
                file(ctx, "bodywork init ERR " + root(t));
            }
        }
        return bodyDev;
    }

    public static String window(Context ctx, int pos, int mode) {
        Object d = body(ctx);
        if (d == null) return "bodywork missing";
        try {
            Object rc = d.getClass().getMethod("setWindowControlState", int.class, int.class).invoke(d, pos, mode);
            int pct = -1;
            try { pct = (int) d.getClass().getMethod("getWindowOpenPercent", int.class).invoke(d, pos); }
            catch (Throwable ignored) { }
            String s = "WIN pos=" + pos + " mode=" + mode + " rc=" + rc + " pct=" + pct;
            file(ctx, s);
            return s;
        } catch (Throwable t) {
            String s = "WIN ERR " + root(t);
            file(ctx, s);
            return s;
        }
    }

    public static String windowPct(Context ctx, int pos, int pct) {
        Object d = body(ctx);
        if (d == null) return "bodywork missing";
        try {
            Object rc = d.getClass().getMethod("setWindowOpenPercent", int.class, int.class).invoke(d, pos, pct);
            String s = "WINPCT pos=" + pos + " pct=" + pct + " rc=" + rc;
            file(ctx, s);
            return s;
        } catch (Throwable t) {
            String s = "WINPCT ERR " + root(t);
            file(ctx, s);
            return s;
        }
    }

    /** One preset for one window (pos 0 = all four). 0% closes, everything else sets the opening. */
    public static String winLevel(Context ctx, int pos, int pct) {
        int[] targets = pos == 0 ? new int[]{WIN_FL, WIN_FR, WIN_RL, WIN_RR} : new int[]{pos};
        StringBuilder sb = new StringBuilder();
        for (int p : targets) {
            sb.append(pct <= 0 ? window(ctx, p, WIN_CLOSE) : windowPct(ctx, p, pct)).append("; ");
            try { Thread.sleep(250); } catch (InterruptedException ignored) { break; }
        }
        return sb.toString();
    }

    /** Read-only window position probe: percent + control state for the four windows. */
    public static String winRead(Context ctx) {
        Object d = body(ctx);
        if (d == null) return "bodywork missing";
        StringBuilder sb = new StringBuilder("WINREAD");
        for (int p = 1; p <= 4; p++) {
            try {
                int pct = (int) d.getClass().getMethod("getWindowOpenPercent", int.class).invoke(d, p);
                sb.append(" p").append(p).append("=").append(pct);
            } catch (Throwable t) {
                sb.append(" p").append(p).append("=ERR(").append(root(t)).append(")");
            }
        }
        try {
            StringBuilder st = new StringBuilder();
            for (int p = 1; p <= 4; p++) {
                try {
                    int s2 = (int) d.getClass().getMethod("getWindowControlState", int.class).invoke(d, p);
                    st.append(" s").append(p).append("=").append(s2);
                } catch (Throwable ignored) { }
            }
            sb.append(st);
        } catch (Throwable ignored) { }
        String s = sb.toString();
        file(ctx, s);
        return s;
    }

    public static String windowsAll(Context ctx, int mode) {
        Object d = body(ctx);
        if (d == null) return "bodywork missing";
        try {
            Object rc = d.getClass().getMethod("setAllWindowState", int.class, int.class, int.class, int.class)
                .invoke(d, mode, mode, mode, mode);
            String s = "WINALL mode=" + mode + " rc=" + rc;
            file(ctx, s);
            return s;
        } catch (Throwable t) {
            String s = "WINALL ERR " + root(t);
            file(ctx, s);
            return s;
        }
    }

    // ---------------- media ----------------
    public static String media(Context ctx, String what) {
        try {
            android.media.AudioManager am = (android.media.AudioManager)
                ctx.getSystemService(Context.AUDIO_SERVICE);
            String w = what.toLowerCase();
            if (w.equals("volup") || w.equals("voldown")) {
                String r = volStep(ctx, w.equals("volup") ? 1 : -1);
                if (!r.startsWith("VOL ERR")) return r;
                am.adjustStreamVolume(android.media.AudioManager.STREAM_MUSIC,
                    w.equals("volup") ? android.media.AudioManager.ADJUST_RAISE
                                      : android.media.AudioManager.ADJUST_LOWER,
                    android.media.AudioManager.FLAG_SHOW_UI);
                int v = am.getStreamVolume(android.media.AudioManager.STREAM_MUSIC);
                String s = "MEDIA " + w + " volume=" + v;
                file(ctx, s);
                return s;
            }
            int code = w.equals("next") ? android.view.KeyEvent.KEYCODE_MEDIA_NEXT
                     : w.equals("prev") ? android.view.KeyEvent.KEYCODE_MEDIA_PREVIOUS
                                        : android.view.KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE;
            long t = android.os.SystemClock.uptimeMillis();
            am.dispatchMediaKeyEvent(new android.view.KeyEvent(t, t, android.view.KeyEvent.ACTION_DOWN, code, 0));
            am.dispatchMediaKeyEvent(new android.view.KeyEvent(t, t, android.view.KeyEvent.ACTION_UP, code, 0));
            String s = "MEDIA " + w + " code=" + code;
            file(ctx, s);
            return s;
        } catch (Throwable t) {
            String s = "MEDIA ERR " + root(t);
            file(ctx, s);
            return s;
        }
    }

    public static String acTempStep(Context ctx, int delta) {
        init(ctx);
        if (acDev == null) return "ac device missing";
        int cur = ctx.getSharedPreferences("mirror", Context.MODE_PRIVATE).getInt("ac_temp_cache", 24);
        int t = Math.max(17, Math.min(33, cur + delta));
        ctx.getSharedPreferences("mirror", Context.MODE_PRIVATE).edit().putInt("ac_temp_cache", t).apply();
        try {
            Object rc = acDev.getClass().getMethod("setAcTemperature", int.class, int.class, int.class, int.class)
                .invoke(acDev, 0, t, 0, 0);
            String s = "AC temp " + t + " rc=" + rc;
            file(ctx, s);
            refresh(ctx);
            return s;
        } catch (Throwable e) {
            String s = "AC temp ERR " + root(e);
            file(ctx, s);
            return s;
        }
    }

    public static String acFanStep(Context ctx, int delta) {
        init(ctx);
        if (acDev == null) return "ac device missing";
        int cur = ctx.getSharedPreferences("mirror", Context.MODE_PRIVATE).getInt("ac_fan_cache", 3);
        int w = Math.max(1, Math.min(7, cur + delta));
        ctx.getSharedPreferences("mirror", Context.MODE_PRIVATE).edit().putInt("ac_fan_cache", w).apply();
        try {
            acCall("setAcControlMode", AC_SRC_UI, AC_MODE_MANUAL);
            Object rc = acDev.getClass().getMethod("setAcWindLevel", int.class, int.class)
                .invoke(acDev, AC_SRC_UI, w);
            String s = "AC fan " + w + " rc=" + rc;
            file(ctx, s);
            refresh(ctx);
            return s;
        } catch (Throwable e) {
            String s = "AC fan ERR " + root(e);
            file(ctx, s);
            return s;
        }
    }

    public static String windTest(Context ctx, int src, int level) {
        init(ctx);
        if (acDev == null) return "ac device missing";
        int m = acCall("setAcControlMode", AC_SRC_UI, AC_MODE_MANUAL);
        int rc = -999;
        try {
            Object r = acDev.getClass().getMethod("setAcWindLevel", int.class, int.class).invoke(acDev, src, level);
            if (r instanceof Integer) rc = (Integer) r;
        } catch (Throwable t) { return "windTest ERR " + root(t); }
        try { Thread.sleep(1200); } catch (InterruptedException ignored) { }
        refresh(ctx);
        String s = "WINDTEST mode=" + m + " src=" + src + " level=" + level + " rc=" + rc + " | " + acDescribe();
        file(ctx, s);
        return s;
    }

    private static Object audioDev;
    public static String volStep(Context ctx, int delta) {
        try {
            if (audioDev == null) {
                Class<?> c = Class.forName("android.hardware.bydauto.audio.BYDAutoAudioDevice");
                audioDev = c.getMethod("getInstance", Context.class).invoke(null, ctx.getApplicationContext());
            }
            try { audioDev.getClass().getMethod("setVolumeSettingsource").invoke(audioDev); }
            catch (Throwable ignored) { }
            int cur = (int) audioDev.getClass().getMethod("getVolume").invoke(audioDev);
            int max = 30;
            try { max = (int) audioDev.getClass().getMethod("getGroupMaxVolume", int.class).invoke(audioDev, 1); }
            catch (Throwable ignored) { }
            if (max <= 0) max = 30;
            int next = Math.max(0, Math.min(max, cur + delta));
            Object rc = audioDev.getClass().getMethod("setVolume", int.class).invoke(audioDev, next);
            String s = "VOL " + cur + " -> " + next + " (max=" + max + ") rc=" + rc;
            file(ctx, s);
            return s;
        } catch (Throwable t) {
            String s = "VOL ERR " + root(t);
            file(ctx, s);
            return s;
        }
    }

    /** Raw AC setter for probing: method name + comma separated int args. */
    public static String rawAc(Context ctx, String method, String args) {
        init(ctx);
        if (acDev == null) return "ac device missing";
        try {
            int[] vals;
            if (args == null || args.trim().isEmpty()) vals = new int[0];
            else {
                String[] parts = args.split(",");
                vals = new int[parts.length];
                for (int i = 0; i < parts.length; i++) vals[i] = Integer.parseInt(parts[i].trim());
            }
            Class<?>[] types = new Class<?>[vals.length];
            Object[] boxed = new Object[vals.length];
            for (int i = 0; i < vals.length; i++) { types[i] = int.class; boxed[i] = vals[i]; }
            Object rc = acDev.getClass().getMethod(method, types).invoke(acDev, boxed);
            try { Thread.sleep(700); } catch (InterruptedException ignored) { }
            refresh(ctx);
            String s = "ACRAW " + method + "(" + args + ") rc=" + rc + " | " + acDescribe();
            file(ctx, s);
            return s;
        } catch (Throwable t) {
            String s = "ACRAW ERR " + method + " " + root(t);
            file(ctx, s);
            return s;
        }
    }

    public static String acMaxCool(Context ctx, boolean on) {
        return rawAc(ctx, "setAcMaxCoolingState", on ? "1" : "0");
    }

    public static String acRecirc(Context ctx, boolean on) {
        return rawAc(ctx, "setAcCycleMode", on ? "0,1" : "0,0");
    }

    public static String acDefrost(Context ctx, boolean front, boolean on) {
        return rawAc(ctx, "setAcDefrostState", (front ? "0" : "1") + "," + (on ? "1" : "0") + ",0");
    }

    public static String acWindMode(Context ctx, int mode) {
        return rawAc(ctx, "setAcWindMode", "0," + mode);
    }

    /** AC on needs the full sequence: vent on, compressor on, auto, fan 3, temp set. */
    public static String acOn(Context ctx, int tempC) {
        init(ctx);
        if (acDev == null) return "ac device missing";
        int v = acCall("setAcVentilationState", AC_SRC_UI, AC_VENT_ON);
        int c = acCall("setAcCompressorMode", AC_SRC_UI, AC_COMP_ON);
        int m = acCall("setAcControlMode", AC_SRC_UI, AC_MODE_AUTO);
        int w = acCall("setAcWindLevel", AC_SRC_UI, 3);
        int t = -999;
        try {
            Object r = acDev.getClass().getMethod("setAcTemperature", int.class, int.class, int.class, int.class)
                .invoke(acDev, 0, tempC, 0, 0);
            if (r instanceof Integer) t = (Integer) r;
        } catch (Throwable e) { file(ctx, "acOn temp ERR " + root(e)); }
        ctx.getSharedPreferences("mirror", Context.MODE_PRIVATE).edit().putInt("ac_temp_cache", tempC).apply();
        try { Thread.sleep(900); } catch (InterruptedException ignored) { }
        refresh(ctx);
        String s = "AC ON vent=" + v + " comp=" + c + " mode=" + m + " wind=" + w + " temp=" + t + " | " + acDescribe();
        file(ctx, s);
        return s;
    }

    /** Compressor only — leaves fan, temp and mode alone. */
    public static String acComp(Context ctx, boolean on) {
        init(ctx);
        if (acDev == null) return "ac device missing";
        int rc = acCall("setAcCompressorMode", AC_SRC_UI, on ? AC_COMP_ON : AC_COMP_OFF);
        try { Thread.sleep(500); } catch (InterruptedException ignored) { }
        refresh(ctx);
        String s = "AC COMP " + (on ? "ON" : "OFF") + " rc=" + rc + " | " + acDescribe();
        file(ctx, s);
        return s;
    }

    private static void initSeat(Context ctx) {
        if (seatDev != null) return;
        try {
            Class<?> c = Class.forName("android.hardware.bydauto.seat.BYDAutoSeatDevice");
            seatDev = c.getMethod("getInstance", Context.class).invoke(null, ctx.getApplicationContext());
        } catch (Throwable t) { file(ctx, "seat init ERR " + root(t)); }
    }

    public static String rawSeat(Context ctx, String method, String args) {
        initSeat(ctx);
        if (seatDev == null) return "seat device missing";
        try {
            int[] vals;
            if (args == null || args.trim().isEmpty()) vals = new int[0];
            else {
                String[] parts = args.split(",");
                vals = new int[parts.length];
                for (int i = 0; i < parts.length; i++) vals[i] = Integer.parseInt(parts[i].trim());
            }
            Class<?>[] types = new Class<?>[vals.length];
            Object[] boxed = new Object[vals.length];
            for (int i = 0; i < vals.length; i++) { types[i] = int.class; boxed[i] = vals[i]; }
            Object rc = seatDev.getClass().getMethod(method, types).invoke(seatDev, boxed);
            try { Thread.sleep(600); } catch (InterruptedException ignored) { }
            String rb = "";
            try { rb = " readback=" + seatDev.getClass().getMethod("getSeatVentilationState", int.class).invoke(seatDev, vals[0]); } catch (Throwable ignored) { }
            String s = "SEATRAW " + method + "(" + args + ") rc=" + rc + rb;
            file(ctx, s);
            return s;
        } catch (Throwable t) {
            String s = "SEATRAW ERR " + method + " " + root(t);
            file(ctx, s);
            return s;
        }
    }

    /** AUTO for fan only: switches control mode to auto, never touches the temperature setpoint. */
    public static String acAutoFan(Context ctx) {
        init(ctx);
        if (acDev == null) return "ac device missing";
        int m = acCall("setAcControlMode", AC_SRC_UI, AC_MODE_AUTO);
        try { Thread.sleep(500); } catch (InterruptedException ignored) { }
        refresh(ctx);
        String s = "AC AUTOFAN mode=" + m + " | " + acDescribe()
                 + " cacheTemp=" + ctx.getSharedPreferences("mirror", Context.MODE_PRIVATE).getInt("ac_temp_cache", 24);
        file(ctx, s);
        return s;
    }

    /** Charge schedule (EV plan). args = "y,m,d,h,min|y,m,d,h,min|state" ; state<0 = read only. */
    public static String chargeMode(Context ctx, int mode) {
        try {
            Object dev = Class.forName("android.hardware.bydauto.charging.BYDAutoChargingDevice")
                    .getMethod("getInstance", Context.class).invoke(null, ctx.getApplicationContext());
            Object r = dev.getClass().getMethod("setChargingMode", int.class).invoke(dev, mode);
            return "setChargingMode(" + mode + ")=" + r;
        } catch (Throwable t) {
            return "chargeMode ERR " + root(t);
        }
    }

    public static String plan(Context ctx, String args) {
        StringBuilder sb = new StringBuilder("PLAN");
        try {
            Class<?> c = Class.forName("android.hardware.bydauto.charging.BYDAutoChargingDevice");
            Object dev = c.getMethod("getInstance", Context.class).invoke(null, ctx.getApplicationContext());
            java.lang.reflect.Method setStart = findIntM(dev, "setEVChargePlanStartTime", 5);
            java.lang.reflect.Method setEnd = findIntM(dev, "setEVChargePlanEndTime", 5);
            java.lang.reflect.Method setState = findIntM(dev, "setChargePlanState", 1);
            sb.append(" m=").append(setStart != null && setEnd != null && setState != null);
            int state = -1;
            if (args != null && !args.trim().isEmpty()) {
                String[] p = args.split("\\|");
                if (p.length >= 2) {
                    int[] a = ints(p[0]);
                    int[] b = ints(p[1]);
                    if (state >= 0 || (p.length >= 3 && !p[2].trim().isEmpty() && !p[2].trim().equals("-1"))) {
                        state = p.length >= 3 ? Integer.parseInt(p[2].trim()) : -1;
                    }
                    if (a.length == 5 && b.length == 5 && setStart != null && setEnd != null) {
                        sb.append(" rcStart=").append(setStart.invoke(dev, a[0], a[1], a[2], a[3], a[4]));
                        sb.append(" rcEnd=").append(setEnd.invoke(dev, b[0], b[1], b[2], b[3], b[4]));
                    }
                }
                if (state >= 0 && setState != null) sb.append(" rcState=").append(setState.invoke(dev, state));
            }
            for (java.lang.reflect.Method m : dev.getClass().getMethods()) {
                String n = m.getName().toLowerCase();
                if (m.getParameterTypes().length == 0 && (n.contains("plan") || n.contains("schedule"))) {
                    try { Object v = m.invoke(dev); sb.append(" ").append(m.getName()).append("=").append(v instanceof int[] ? java.util.Arrays.toString((int[]) v) : String.valueOf(v)); } catch (Throwable t) { sb.append(" ").append(m.getName()).append("=ERR"); }
                }
            }
        } catch (Throwable t) {
            sb.append(" ERR ").append(root(t));
        }
        String s = sb.toString();
        file(ctx, s);
        return s;
    }

    static java.lang.reflect.Method findIntM(Object dev, String name, int n) {
        for (java.lang.reflect.Method m : dev.getClass().getMethods()) {
            if (m.getName().equalsIgnoreCase(name) && m.getParameterTypes().length == n) return m;
        }
        return null;
    }

    /** SoC guard: while charging at >= threshold, move the charge schedule to now+10 h for 5 min. */
    public static String chargeGuard(Context ctx) {
        try {
            long now = System.currentTimeMillis();
            android.content.SharedPreferences sp = ctx.getSharedPreferences("mirror", Context.MODE_PRIVATE);
            long last = sp.getLong("cg_last", 0L);
            if (now - last < 20L * 3600L * 1000L) return null;
            int soc = -1, gun = -1, power = -1;
            Class<?> sc = Class.forName("android.hardware.bydauto.statistic.BYDAutoStatisticDevice");
            Object sdev = sc.getMethod("getInstance", Context.class).invoke(null, ctx.getApplicationContext());
            try { soc = (int) Double.parseDouble(String.valueOf(sdev.getClass().getMethod("getElecPercentageValue").invoke(sdev))); } catch (Throwable ignored) { }
            Class<?> cc = Class.forName("android.hardware.bydauto.charging.BYDAutoChargingDevice");
            Object cdev = cc.getMethod("getInstance", Context.class).invoke(null, ctx.getApplicationContext());
            try { gun = (int) Double.parseDouble(String.valueOf(cdev.getClass().getMethod("getChargingGunState").invoke(cdev))); } catch (Throwable ignored) { }
            try { power = (int) Double.parseDouble(String.valueOf(cdev.getClass().getMethod("getChargingPower").invoke(cdev))); } catch (Throwable ignored) { }
            if (!sp.getBoolean("cg_on", true)) return null;
            int thr = sp.getInt("cg_thr", 60);
            if (soc < thr || gun != 1 || power <= 0) return null;
            java.util.Calendar cal = java.util.Calendar.getInstance();
            cal.add(java.util.Calendar.HOUR_OF_DAY, 10);
            int[] s = { cal.get(java.util.Calendar.YEAR), cal.get(java.util.Calendar.MONTH) + 1, cal.get(java.util.Calendar.DAY_OF_MONTH), cal.get(java.util.Calendar.HOUR_OF_DAY), cal.get(java.util.Calendar.MINUTE) };
            cal.add(java.util.Calendar.MINUTE, 5);
            int[] e = { cal.get(java.util.Calendar.YEAR), cal.get(java.util.Calendar.MONTH) + 1, cal.get(java.util.Calendar.DAY_OF_MONTH), cal.get(java.util.Calendar.HOUR_OF_DAY), cal.get(java.util.Calendar.MINUTE) };
            java.lang.reflect.Method mStart = findIntM(cdev, "setEVChargePlanStartTime", 5);
            java.lang.reflect.Method mEnd = findIntM(cdev, "setEVChargePlanEndTime", 5);
            java.lang.reflect.Method mState = findIntM(cdev, "setChargePlanState", 1);
            if (mStart == null || mEnd == null || mState == null) return null;
            Object r1 = mStart.invoke(cdev, s[0], s[1], s[2], s[3], s[4]);
            Object r2 = mEnd.invoke(cdev, e[0], e[1], e[2], e[3], e[4]);
            Object r3 = mState.invoke(cdev, 1);
            sp.edit().putLong("cg_last", now).apply();
            String msg = "GUARD soc=" + soc + " power=" + power + " -> schedule " + java.util.Arrays.toString(s) + " to " + java.util.Arrays.toString(e) + " rc=" + r1 + "/" + r2 + "/" + r3;
            file(ctx, msg);
            return msg;
        } catch (Throwable t) {
            file(ctx, "GUARD ERR " + root(t));
            return null;
        }
    }

    static int[] ints(String s) {
        if (s == null) return new int[0];
        String[] p = s.split(",");
        int[] r = new int[p.length];
        for (int i = 0; i < p.length; i++) r[i] = Integer.parseInt(p[i].trim());
        return r;
    }

    /** Battery SoC from the statistic device (BMS value), plus range. */
    /** Charging gun state from the charging device (1 = plugged in). */
    public static int chargingGun(Context ctx) {
        try {
            Object cdev = Class.forName("android.hardware.bydauto.charging.BYDAutoChargingDevice")
                    .getMethod("getInstance", Context.class).invoke(null, ctx.getApplicationContext());
            Object v = cdev.getClass().getMethod("getChargingGunState").invoke(cdev);
            return ((Number) v).intValue();
        } catch (Throwable t) {
            return -1;
        }
    }

    /** Charging power in kW from the charging device (negative = unavailable). */
    public static String audioProbe(Context ctx) {
        StringBuilder sb = new StringBuilder();
        try {
            android.media.AudioManager am = (android.media.AudioManager) ctx.getSystemService(Context.AUDIO_SERVICE);
            for (android.media.AudioDeviceInfo d : am.getDevices(android.media.AudioManager.GET_DEVICES_OUTPUTS)) {
                sb.append("OUT id=").append(d.getId()).append(" t=").append(d.getType()).append(" ").append(d.getProductName()).append("; ");
            }
        } catch (Throwable t) { sb.append("amErr=").append(t).append("; "); }
        return sb.toString();
    }

    public static double chargingPower(Context ctx) {
        try {
            Object cdev = Class.forName("android.hardware.bydauto.charging.BYDAutoChargingDevice")
                    .getMethod("getInstance", Context.class).invoke(null, ctx.getApplicationContext());
            Object v = cdev.getClass().getMethod("getChargingPower").invoke(cdev);
            return ((Number) v).doubleValue();
        } catch (Throwable t) {
            return -1;
        }
    }

    public static String socInfo(Context ctx) {
        StringBuilder sb = new StringBuilder("SOC");
        try {
            Class<?> c = Class.forName("android.hardware.bydauto.statistic.BYDAutoStatisticDevice");
            Object dev = c.getMethod("getInstance", Context.class).invoke(null, ctx.getApplicationContext());
            sb.append(" elec=").append(dev.getClass().getMethod("getElecPercentageValue").invoke(dev));
            try { sb.append(" soc=").append(dev.getClass().getMethod("getSOCBatteryPercentage").invoke(dev)); } catch (Throwable ignored) { }
            try { sb.append(" range=").append(dev.getClass().getMethod("getElecDrivingRangeValue").invoke(dev)); } catch (Throwable ignored) { }
        } catch (Throwable t) {
            sb.append(" ERR ").append(root(t));
        }
        String s = sb.toString();
        file(ctx, s);
        return s;
    }

    /** Dump every no-arg charging getter (power, state, current, limit...). */
    public static String chgInfo(Context ctx) {
        StringBuilder sb = new StringBuilder("CHGINFO");
        try {
            Class<?> c = Class.forName("android.hardware.bydauto.charging.BYDAutoChargingDevice");
            Object dev = c.getMethod("getInstance", Context.class).invoke(null, ctx.getApplicationContext());
            for (java.lang.reflect.Method m : dev.getClass().getMethods()) {
                if (m.getParameterTypes().length != 0) continue;
                String n = m.getName().toLowerCase();
                if (!n.startsWith("get") || !(n.contains("charg") || n.contains("electric") || n.contains("voltage"))) continue;
                String v;
                try { v = String.valueOf(m.invoke(dev)); } catch (Throwable t) { v = "ERR"; }
                sb.append(" ").append(m.getName()).append("=").append(v);
            }
        } catch (Throwable t) {
            sb.append(" ERR ").append(root(t));
        }
        String s = sb.toString();
        file(ctx, s);
        return s;
    }

    /** AC charging current limit via BYDAutoChargingDevice. setTo < 0 = read only. */
    public static String acLimit(Context ctx, int setTo) {
        StringBuilder sb = new StringBuilder("ACLIMIT");
        try {
            Class<?> c = Class.forName("android.hardware.bydauto.charging.BYDAutoChargingDevice");
            Object dev = c.getMethod("getInstance", Context.class).invoke(null, ctx.getApplicationContext());
            try {
                Class<?> st = Class.forName("android.hardware.bydauto.uistyleconfig.BYDAutoStudy");
                Object sd = st.getMethod("getInstance", Context.class).invoke(null, ctx.getApplicationContext());
                sb.append(" support=").append(sd.getClass().getMethod("getSupportAcChargingLimit").invoke(sd));
            } catch (Throwable t) {
                sb.append(" support=?").append("(").append(root(t)).append(")");
            }
            sb.append(" before=").append(dev.getClass().getMethod("getACChargingLimit").invoke(dev));
            if (setTo >= 0) {
                Object rc = dev.getClass().getMethod("setACChargingLimit", int.class).invoke(dev, setTo);
                try { Thread.sleep(800); } catch (InterruptedException ignored) { }
                sb.append(" set(").append(setTo).append(") rc=").append(rc);
                sb.append(" after=").append(dev.getClass().getMethod("getACChargingLimit").invoke(dev));
            }
        } catch (Throwable t) {
            sb.append(" ERR ").append(root(t));
        }
        String s = sb.toString();
        file(ctx, s);
        return s;
    }

    /** Head-unit screen rotation (BYD rotating screen): 1 = horizontal, 2 = vertical. */
    public static String padRotate(Context ctx, int v) {
        StringBuilder sb = new StringBuilder("ROTATE");
        try {
            Class<?> c = Class.forName("android.hardware.bydauto.setting.BYDAutoSettingDevice");
            Object dev = c.getMethod("getInstance", Context.class).invoke(null, ctx.getApplicationContext());
            try { sb.append(" before=").append(dev.getClass().getMethod("getScreenRotationAction").invoke(dev)); } catch (Throwable ignored) { }
            Object rc = dev.getClass().getMethod("setPadRotation", int.class).invoke(dev, v);
            sb.append(" set(").append(v).append(") rc=").append(rc);
            try { Thread.sleep(1500); sb.append(" after=").append(dev.getClass().getMethod("getScreenRotationAction").invoke(dev)); } catch (Throwable ignored) { }
        } catch (Throwable t) {
            sb.append(" ERR ").append(root(t));
        }
        String s2 = sb.toString();
        file(ctx, s2);
        return s2;
    }

}
