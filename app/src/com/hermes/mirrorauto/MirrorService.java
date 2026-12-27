package com.hermes.mirrorauto;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.Service;
import android.content.Context;
import android.content.Intent;
import android.os.Build;
import android.os.IBinder;
import android.util.Log;

/**
 * Resident driver for fold-on-park / unfold-on-drive.
 *
 * The BYD SDK only starts pushing device callbacks once the app holds a long-lived connection —
 * a short-lived broadcast receiver never sees them. Hence a foreground service that stays up,
 * registers the gearbox listener at start, and keeps re-registering until the first callback lands.
 *
 * Rule: gear P -> fold; any other valid gear -> unfold. Nothing happens while gear is unknown.
 */
public class MirrorService extends Service {
    private static long guardLast = 0L;
    private static final String CHANNEL = "mirrorauto";
    private static final int NOTE_ID = 41;

    private volatile boolean running = true;
    private static android.os.PowerManager.WakeLock keepAwake;

    @Override
    public void onCreate() {
        BridgeServer.start(this);
        HttpApi.start(this);
        BleButton.connect(this);
        BleButton.watchForWake(this);
        super.onCreate();
        startForeground(NOTE_ID, notification());
        keepAwake(this);
        enableAdb();
        MirrorApi.init(this);
        Rules.markPowerOn();
        startAlarm();
        startLocation();
        new Thread(this::loop, "mirror-logic").start();
        new Thread(this::revBlink, "rev-blink").start();
    }

    /**
     * Keep ADB available across the car's reboots. Only Settings.Global.adb_enabled is settable here
     * (the BYD wireless-ADB properties are SELinux-blocked); the permission must be granted once with
     * `adb shell pm grant com.hermes.mirrorauto android.permission.WRITE_SECURE_SETTINGS`.
     */
    private void enableAdb() {
        try {
            android.provider.Settings.Global.putInt(getContentResolver(),
                android.provider.Settings.Global.ADB_ENABLED, 1);
            MirrorApi.file(this, "adb_enabled set to 1");
        } catch (Throwable t) {
            MirrorApi.file(this, "adb_enabled not set: " + MirrorApi.root(t));
        }
    }

    @Override
    public int onStartCommand(Intent intent, int flags, int startId) {
        return START_STICKY;
    }

    /** System-held alarm (survives process death) that restarts the service if the beat stops. */
    private void startAlarm() {
        try {
            android.app.AlarmManager am = (android.app.AlarmManager) getSystemService(Context.ALARM_SERVICE);
            android.content.Intent i = new android.content.Intent(this, AlarmWake.class).setAction(AlarmWake.ACTION);
            android.app.PendingIntent pi = android.app.PendingIntent.getBroadcast(this, 4712, i,
                android.app.PendingIntent.FLAG_UPDATE_CURRENT | android.app.PendingIntent.FLAG_IMMUTABLE);
            am.setInexactRepeating(android.app.AlarmManager.RTC,
                System.currentTimeMillis() + 60000L, 60000L, pi);
            MirrorApi.file(this, "alarm watchdog scheduled");
        } catch (Throwable t) {
            MirrorApi.file(this, "alarm schedule ERR " + MirrorApi.root(t));
        }
    }

    private android.location.LocationManager locationManager;

    private void startLocation() {
        try {
            locationManager = (android.location.LocationManager) getSystemService(Context.LOCATION_SERVICE);
            locationManager.requestLocationUpdates(android.location.LocationManager.GPS_PROVIDER,
                1000L, 0f, l -> MirrorApi.onLocation(l), getMainLooper());
            MirrorApi.file(this, "gps speed updates requested");
        } catch (Throwable t) {
            MirrorApi.file(this, "gps start ERR " + MirrorApi.root(t));
        }
    }

    /** Reverse warning: while reversing with a radar echo, blink the ambient light red. */
    private void revBlink() {
        boolean on = false, red = false;
        int orig = -1;
        long next = 0, lastDbg = 0;
        while (running) {
            try {
                Thread.sleep(40);
                boolean want = sp("rev_ambient") && MirrorApi.gear() == MirrorApi.GEAR_R;
                int d = want ? MirrorApi.radarMin(this) : -1;
                if (want && System.currentTimeMillis() - lastDbg > 1500) {
                    lastDbg = System.currentTimeMillis();
                    MirrorApi.file(this, "rev raw d=" + d + " " + MirrorApi.radarRaw());
                }
                if (!want || d <= 0) {
                    if (on) {
                        MirrorApi.ambSet(this, orig);
                        MirrorApi.file(this, "rev-ambient stop");
                        on = false;
                    }
                    continue;
                }
                if (!on) {
                    orig = MirrorApi.ambColor(this);
                    if (orig < 0) orig = 104;
                    on = true;
                    red = false;
                    next = 0;
                    MirrorApi.file(this, "rev-ambient start d=" + d + " orig=" + orig);
                }
                long now = System.currentTimeMillis();
                if (now >= next) {
                    int interval = d <= 30 ? 120 : d <= 60 ? 250 : d <= 100 ? 400 : 600;
                    red = !red;
                    MirrorApi.ambSet(this, red ? 104 : orig);
                    next = now + interval;
                }
            } catch (Throwable t) {
                try { Thread.sleep(300); } catch (InterruptedException ie) { return; }
            }
        }
    }

    private void loop() {
        int lastGear = -2;
        int lastFolded = -2;
        long parkedSince = 0;
        boolean lastEnabled = true;
        long drlSince = 0;
        int drlApplied = -1;
        int drlFails = 0;
        long acSince = 0;
        int lastAcMode = -2;
        boolean lastAcBucket = false;
        boolean lastSeatBucket = false;
        boolean avmOpen = false;
        boolean avmManual = false;   // user closed it by hand: stay shut until >35 km/h
        long avmOpenedAt = 0;
        boolean lastAvmVisible = false;
        double lastCarSpeed = -99;
        long avmLastTry = 0;
        int avmTries = 0;
        boolean seatInit = false;
        boolean winClosedInPark = false;
        String acApplied = null;
        int acFails = 0;
        long lastBeat = 0;
        while (running) {
            if (System.currentTimeMillis() - lastBeat > 10000L) {
                lastBeat = System.currentTimeMillis();
                getSharedPreferences("mirror", MODE_PRIVATE).edit().putLong("beat", lastBeat).apply();
            }
            try {
                MirrorApi.refresh(this);
                int g = MirrorApi.gear();
                int f = MirrorApi.folded();

                boolean enabled = getSharedPreferences("mirror", MODE_PRIVATE).getBoolean("enabled", true);

                // per-state switches (Parked / Driving) from the settings screen
                boolean parkFold    = sp("park_fold");
                boolean driveUnfold = sp("drive_unfold");
                boolean parkAcFan   = sp("park_ac_fan");
                boolean driveAcAuto = sp("drive_ac_auto");
                boolean parkSeatOff = sp("park_seat_off");
                boolean driveSeatOn = sp("drive_seat_on");
                boolean parkDrlOff  = sp("park_drl_off");
                boolean parkWinClose = sp("park_win_close");
                boolean driveDrlOn  = sp("drive_drl_on");
                if (enabled != lastEnabled) {
                    MirrorApi.file(this, "auto-fold " + (enabled ? "enabled" : "disabled"));
                    lastEnabled = enabled;
                }
                if (!enabled) {
                    try { Thread.sleep(1000); } catch (InterruptedException e) { return; }
                    continue;
                }
                if (g != lastGear || f != lastFolded) {
                    MirrorApi.file(this, "state gear=" + g + " folded=" + f);
                    lastGear = g;
                    lastFolded = f;
                }

                if (g == MirrorApi.GEAR_P) {
                    if (parkedSince == 0) parkedSince = System.currentTimeMillis();
                    if (parkWinClose && !winClosedInPark) {
                        winClosedInPark = true;
                        MirrorApi.file(this, "P -> close all windows");
                        MirrorApi.winLevel(this, 0, 0);
                    }
                    // short settle in P so a flick through P while shifting doesn't trigger a fold
                    if (parkFold && f == MirrorApi.UNFOLD && System.currentTimeMillis() - parkedSince >= 500) {
                        MirrorApi.file(this, "P detected -> fold");
                        MirrorApi.fold(this);
                        parkedSince = 0;
                    }
                } else if (g > 0) {
                    parkedSince = 0;
                    winClosedInPark = false;
                    if (driveUnfold && f == MirrorApi.FOLD) {
                        MirrorApi.file(this, "gear " + g + " -> unfold");
                        MirrorApi.unfold(this);
                    }
                }

                // --- daytime running lights: off while parked, back on when the gear leaves P ---
                boolean drlAuto = getSharedPreferences("mirror", MODE_PRIVATE).getBoolean("drlAuto", false);
                if (drlAuto && drlFails < 5) {
                    long now = System.currentTimeMillis();
                    if (g == MirrorApi.GEAR_P) {
                        if (drlSince == 0) drlSince = now;
                        // settle in P so a flick through P while shifting doesn't blink the lights
                        if (parkDrlOff && now - drlSince >= 1500 && drlApplied != MirrorApi.DRL_CLOSE) {
                            int rc = MirrorApi.setDrl(this, MirrorApi.DRL_CLOSE);
                            drlApplied = MirrorApi.drl() == MirrorApi.DRL_CLOSE ? MirrorApi.DRL_CLOSE : drlApplied;
                            if (drlApplied != MirrorApi.DRL_CLOSE) drlFails++;
                            MirrorApi.file(this, "DRL off rc=" + rc + " state=" + MirrorApi.drl()
                                + " fails=" + drlFails);
                        }
                    } else if (g > 0) {
                        drlSince = 0;
                        if (driveDrlOn && drlApplied == MirrorApi.DRL_CLOSE) {
                            int rc = MirrorApi.setDrl(this, MirrorApi.DRL_OPEN);
                            drlApplied = MirrorApi.drl() == MirrorApi.DRL_OPEN ? MirrorApi.DRL_OPEN : drlApplied;
                            if (drlApplied != MirrorApi.DRL_OPEN) drlFails++;
                            MirrorApi.file(this, "DRL on rc=" + rc + " state=" + MirrorApi.drl()
                                + " fails=" + drlFails);
                        }
                    }
                }
                if (MirrorApi.acMode() != lastAcMode) {
                    lastAcMode = MirrorApi.acMode();
                    MirrorApi.file(this, "AC state change -> " + MirrorApi.acDescribe());
                }

                // --- driver seat ventilation: on away from P, off in P (write-only; the getter is dead here) ---
                boolean seatRule = getSharedPreferences("mirror", MODE_PRIVATE).getBoolean("seatRule", true);
                if (seatRule && g > 0 && (g == MirrorApi.GEAR_P ? parkSeatOff : driveSeatOn)) {
                    boolean parkedNow = g == MirrorApi.GEAR_P;
                    if (!seatInit || parkedNow != lastSeatBucket) {
                        seatInit = true;
                        lastSeatBucket = parkedNow;
                        // setSeatVentilatingState encoding: 1 = off, 2 = low, 3 = high
                        int lvl = parkedNow ? 1
                            : getSharedPreferences("mirror", MODE_PRIVATE).getInt("seatLevel", 3);
                        MirrorApi.file(this, "SEAT rule -> " + (parkedNow ? "off (P)" : "on level " + lvl));
                        MirrorApi.seatSet(this, 1, lvl);
                    }
                }

                // --- climate: fan while parked, AUTO at the set temperature once the gear leaves P ---
                boolean acRule = getSharedPreferences("mirror", MODE_PRIVATE).getBoolean("acRule", true);
                boolean bucketParked = g == MirrorApi.GEAR_P;
                if (acRule && g > 0 && (g == MirrorApi.GEAR_P ? parkAcFan : driveAcAuto)) {
                    long now = System.currentTimeMillis();
                    if (bucketParked != lastAcBucket) {          // reset retries on every gear-bucket change
                        lastAcBucket = bucketParked;
                        acFails = 0;
                        acApplied = null;
                        acSince = 0;
                    }
                    if (bucketParked) {
                        if (acSince == 0) acSince = now;
                        if (now - acSince >= 3000 && !"fan".equals(acApplied) && acFails < 3) {
                            MirrorApi.acFan(this);
                            if (MirrorApi.acComp() == MirrorApi.AC_COMP_OFF
                                    && MirrorApi.acVent() == MirrorApi.AC_VENT_ON) {
                                acApplied = "fan";
                                MirrorApi.file(this, "AC rule -> fan in P OK");
                            } else {
                                acFails++;
                                acSince = now;
                                MirrorApi.file(this, "AC rule fan retry " + acFails + " | " + MirrorApi.acDescribe());
                            }
                        }
                    } else {
                        if (!"auto".equals(acApplied) && acFails < 3) {
                            int t2 = getSharedPreferences("mirror", MODE_PRIVATE).getInt("acTemp", 24);
                            MirrorApi.acAuto(this, t2);
                            if (MirrorApi.acMode() == MirrorApi.AC_MODE_AUTO) {
                                acApplied = "auto";
                                MirrorApi.file(this, "AC rule -> AUTO " + t2 + "C while driving OK");
                            } else {
                                acFails++;
                                MirrorApi.file(this, "AC rule auto retry " + acFails + " | " + MirrorApi.acDescribe());
                            }
                        }
                    }
                }

                // --- AVM: open below 30 km/h; the driver closes it with the steering button ---
                // Close is not automatable on this ROM (only the key service can send the panorama
                // exit), so the rule arms itself again once speed goes above 35.
                boolean avmAuto = getSharedPreferences("mirror", MODE_PRIVATE).getBoolean("avmAuto", true);
                if (avmAuto) {
                    double car = MirrorApi.carSpeedKmh();
                    double gps = MirrorApi.speedKmh();
                    double kmh = car > 0 ? car : gps;
                    if (car != lastCarSpeed) {
                        lastCarSpeed = car;
                        MirrorApi.file(this, "speed car=" + car + " gps=" + gps);
                    }
                    long nowMs = System.currentTimeMillis();
                    boolean avmVisible = MirrorApi.isForeground(this, "com.byd.avm");
                    if (avmVisible != lastAvmVisible) {
                        lastAvmVisible = avmVisible;
                        MirrorApi.file(this, "avm visible=" + avmVisible);
                    }
                    if (avmOpen && !avmVisible && avmOpenedAt > 0 && nowMs - avmOpenedAt > 30000) {
                        avmOpen = false;
                        avmTries = 0;
                        avmOpenedAt = 0;
                        avmManual = true;
                        MirrorApi.file(this, "AVM closed by hand -> latched shut until >35km/h");
                    }
                    if (kmh > 35) {
                        if (avmOpen) {
                            MirrorApi.file(this, "AVM close above 35km/h");
                            MirrorApi.avmSet(this, 1);
                            MirrorApi.closeAvm(this);
                        }
                        if (avmManual) {
                            avmManual = false;
                            MirrorApi.file(this, "AVM latch cleared above 35km/h");
                        }
                        avmOpen = false;
                        avmTries = 0;
                    } else if (kmh > 1 && kmh < 30 && g != MirrorApi.GEAR_P && g > 0
                            && !avmOpen && !avmManual && avmTries < 3 && nowMs - avmLastTry > 5000) {
                        avmLastTry = nowMs;
                        avmTries++;
                        MirrorApi.file(this, "AVM open try " + avmTries + " at " + Math.round(kmh) + "km/h gear=" + g);
                        MirrorApi.startAvm(this);
                        avmOpenedAt = nowMs;
                        if (avmTries >= 3) {
                            avmOpen = true;      // assume it took; re-arms above 35
                            MirrorApi.file(this, "AVM gave up retries, will re-arm above 35");
                        }
                    }
                }
                // --- user-defined automation rules (trigger -> action) ---
                Rules.eval(this);
                long tnow = System.currentTimeMillis();
                if (tnow - guardLast > 60000L) { guardLast = tnow; MirrorApi.chargeGuard(this); }
            } catch (Throwable t) {
                Log.e(MirrorApi.TAG, "loop: " + MirrorApi.root(t));
            }
            try {
                Thread.sleep(500);
            } catch (InterruptedException e) {
                return;
            }
        }
    }

    /** Holds the CPU awake while the car still supplies power. Released by the SLEEP verb. */
    static synchronized void keepAwake(Context ctx) {
        if (keepAwake != null && keepAwake.isHeld()) return;
        android.os.PowerManager pm = (android.os.PowerManager) ctx.getSystemService(Context.POWER_SERVICE);
        keepAwake = pm.newWakeLock(android.os.PowerManager.PARTIAL_WAKE_LOCK, "MirrorKeepAwake");
        keepAwake.setReferenceCounted(false);
        keepAwake.acquire();
        MirrorApi.file(ctx, "keep-awake acquired");
    }

    static synchronized void releaseAwake(Context ctx) {
        if (keepAwake != null && keepAwake.isHeld()) {
            keepAwake.release();
            MirrorApi.file(ctx, "keep-awake released");
        }
    }

    private Notification notification() {
        NotificationManager nm = (NotificationManager) getSystemService(Context.NOTIFICATION_SERVICE);
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            nm.createNotificationChannel(new NotificationChannel(CHANNEL, "Mirror auto-fold",
                NotificationManager.IMPORTANCE_MIN));
        }
        Notification.Builder b = Build.VERSION.SDK_INT >= Build.VERSION_CODES.O
            ? new Notification.Builder(this, CHANNEL)
            : new Notification.Builder(this);
        return b.setContentTitle("Mirror auto-fold")
            .setContentText("Fold in P, unfold when driving")
            .setSmallIcon(android.R.drawable.ic_menu_mylocation)
            .setOngoing(true)
            .build();
    }

    @Override
    public void onDestroy() {
        running = false;
        super.onDestroy();
    }

    @Override
    public IBinder onBind(Intent intent) {
        return null;
    }

    private boolean sp(String key) {
        return getSharedPreferences("mirror", MODE_PRIVATE).getBoolean(key, true);
    }
}
