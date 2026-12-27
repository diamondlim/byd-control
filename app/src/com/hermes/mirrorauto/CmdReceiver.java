package com.hermes.mirrorauto;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.util.Log;
import android.widget.Toast;

public class CmdReceiver extends BroadcastReceiver {
    @Override
    public void onReceive(Context ctx, Intent intent) {
        String action = intent.getAction();
        if (action == null) return;
        try {
            switch (action) {
                case "com.hermes.mirror.KEEP":
                case "com.hermes.mirror.SLEEP": {
                    if (action.endsWith("KEEP")) {
                        MirrorService.keepAwake(ctx);
                        toast(ctx, "keep-awake ON");
                    } else {
                        MirrorService.releaseAwake(ctx);
                        toast(ctx, "keep-awake OFF");
                    }
                    break;
                }
                case "com.hermes.mirror.SETDELAY": {
                    int val = intent.getIntExtra("val", -1);
                    StringBuilder sb = new StringBuilder("SETDELAY val=" + val);
                    try {
                        Object dev = Class.forName("android.hardware.bydauto.setting.BYDAutoSettingDevice")
                            .getMethod("getInstance", Context.class).invoke(null, ctx.getApplicationContext());
                        Object rc = dev.getClass().getMethod("setDelayPowerDownTime", int.class).invoke(dev, val);
                        Object rb = dev.getClass().getMethod("getDelayPowerDownTime").invoke(dev);
                        sb.append(" rc=").append(rc).append(" readback=").append(rb);
                    } catch (Throwable t) {
                        sb.append(" ERR(").append(MirrorApi.root(t)).append(")");
                    }
                    Log.i(MirrorApi.TAG, sb.toString());
                    toast(ctx, sb.toString());
                    break;
                }
                case "com.hermes.mirror.IAL": {
                    StringBuilder sb = new StringBuilder("IAL2");
                    try {
                        Object dev = Class.forName("android.hardware.bydauto.setting.BYDAutoSettingDevice")
                            .getMethod("getInstance", Context.class).invoke(null, ctx.getApplicationContext());
                        Class<?> C = dev.getClass();
                        java.lang.reflect.Method gC = C.getMethod("getIALColor", int.class);
                        java.lang.reflect.Method gB = C.getMethod("getIALBrightness", int.class);
                        Object area = null;
                        try { area = C.getMethod("getIALArea").invoke(dev); } catch (Throwable t) { }
                        sb.append(" area=").append(area);
                        for (int a = 0; a <= 3; a++) {
                            Object c = null, b = null;
                            try { c = gC.invoke(dev, a); } catch (Throwable t) { c = "E:" + t; }
                            try { b = gB.invoke(dev, a); } catch (Throwable t) { b = "E:" + t; }
                            sb.append(" | a").append(a).append(" color=").append(c).append(" bright=").append(b);
                        }
                        java.lang.reflect.Method sC = C.getMethod("setIALColor", int.class, int.class, int.class);
                        int ar = (area instanceof Integer) ? (Integer) area : 3;
                        int orig = 1;
                        try { Object o = gC.invoke(dev, 1); if (o instanceof Integer && ((Integer) o) > 0) orig = (Integer) o; } catch (Throwable t) { }
                        for (int ai = 1; ai <= 3; ai++) {
                            long t0 = System.currentTimeMillis();
                            Object rc = null;
                            try { rc = sC.invoke(dev, 0, ai, 5); } catch (Throwable t) { rc = "E:" + t; }
                            long t1 = System.currentTimeMillis();
                            Object rb = null;
                            try { rb = gC.invoke(dev, ai); } catch (Throwable t) { rb = "E:" + t; }
                            sb.append(" | set(0,").append(ai).append(",5) rc=").append(rc).append(" ms=").append(t1 - t0).append(" rb=").append(rb);
                            try { sC.invoke(dev, 0, ai, orig); } catch (Throwable t) { }
                        }
                        // slow visible flashes: red 400 ms, original 400 ms
                        for (int i = 0; i < 8; i++) {
                            long t0 = System.currentTimeMillis();
                            try { sC.invoke(dev, 0, 1, 5); } catch (Throwable t) { sb.append(" toggleErr=").append(t); }
                            long t1 = System.currentTimeMillis();
                            try { Thread.sleep(400); } catch (InterruptedException ie) { }
                            try { sC.invoke(dev, 0, 1, orig); } catch (Throwable t) { }
                            long t2 = System.currentTimeMillis();
                            try { Thread.sleep(400); } catch (InterruptedException ie) { }
                            sb.append(" | t red=").append(t1 - t0).append(" back=").append(t2 - t1);
                        }
                    } catch (Throwable t) {
                        sb.append(" ERR(").append(MirrorApi.root(t)).append(")");
                    }
                    Log.i(MirrorApi.TAG, sb.toString());
                    MirrorApi.file(ctx, sb.toString());
                    toast(ctx, "IAL2 done");
                    break;
                }
                case "com.hermes.mirror.IALSET": {
                    int area = intent.getIntExtra("area", 1);
                    int color = intent.getIntExtra("color", 5);
                    int src = intent.getIntExtra("src", 0);
                    StringBuilder sb = new StringBuilder("IALSET");
                    try {
                        Object dev = Class.forName("android.hardware.bydauto.setting.BYDAutoSettingDevice")
                            .getMethod("getInstance", Context.class).invoke(null, ctx.getApplicationContext());
                        Class<?> C = dev.getClass();
                        Object rc = C.getMethod("setIALColor", int.class, int.class, int.class).invoke(dev, area, color, src);
                        Object rb = C.getMethod("getIALColor", int.class).invoke(dev, area);
                        sb.append(" set(area=").append(area).append(",color=").append(color).append(",src=").append(src).append(") rc=").append(rc).append(" rb=").append(rb);
                    } catch (Throwable t) {
                        sb.append(" ERR(").append(MirrorApi.root(t)).append(")");
                    }
                    Log.i(MirrorApi.TAG, sb.toString());
                    MirrorApi.file(ctx, sb.toString());
                    toast(ctx, "IALSET done");
                    break;
                }
                case "com.hermes.mirror.IALORDER": {
                    StringBuilder sb = new StringBuilder("IALORDER");
                    try {
                        Object dev = Class.forName("android.hardware.bydauto.setting.BYDAutoSettingDevice")
                            .getMethod("getInstance", Context.class).invoke(null, ctx.getApplicationContext());
                        Class<?> C = dev.getClass();
                        java.lang.reflect.Method sC = C.getMethod("setIALColor", int.class, int.class, int.class);
                        java.lang.reflect.Method gC = C.getMethod("getIALColor", int.class);
                        int[][] combos = {{5,1,0},{1,5,0},{0,1,5},{5,0,1},{1,0,5},{0,5,1}};
                        for (int[] c : combos) {
                            try { sC.invoke(dev, c[0], c[1], c[2]); } catch (Throwable t) { }
                            try { Thread.sleep(400); } catch (InterruptedException ie) { }
                            Object r = null;
                            try { r = gC.invoke(dev, 1); } catch (Throwable t) { }
                            sb.append(" | (").append(c[0]).append(",").append(c[1]).append(",").append(c[2]).append(")->rb1=").append(r);
                        }
                        java.lang.reflect.Method sm2 = C.getMethod("setAmbientMulticolorState", int.class, int.class);
                        java.lang.reflect.Method gm2 = C.getMethod("getAmbientMulticolorState", int.class);
                        for (int[] c : new int[][]{{1,0},{0,1}}) {
                            sm2.invoke(dev, c[0], c[1]);
                            try { Thread.sleep(300); } catch (InterruptedException ie) { }
                            sb.append(" | mcState(").append(c[0]).append(",").append(c[1]).append(") rb=").append(gm2.invoke(dev, 1));
                        }
                    } catch (Throwable t) {
                        sb.append(" ERR(").append(MirrorApi.root(t)).append(")");
                    }
                    Log.i(MirrorApi.TAG, sb.toString());
                    MirrorApi.file(ctx, sb.toString());
                    toast(ctx, "IALORDER done");
                    break;
                }
                case "com.hermes.mirror.IALMODE": {
                    StringBuilder sb = new StringBuilder("IALMODE");
                    try {
                        Object dev = Class.forName("android.hardware.bydauto.setting.BYDAutoSettingDevice")
                            .getMethod("getInstance", Context.class).invoke(null, ctx.getApplicationContext());
                        Class<?> C = dev.getClass();
                        java.lang.reflect.Method gm1 = C.getMethod("getAmbientMulticolorMode", int.class);
                        java.lang.reflect.Method gm2 = C.getMethod("getAmbientMulticolorState", int.class);
                        java.lang.reflect.Method gm3 = C.getMethod("getAmbientMusicMode", int.class);
                        java.lang.reflect.Method gm4 = C.getMethod("getAmbientMusicModeState", int.class);
                        for (int a = 1; a <= 3; a++) {
                            sb.append(" | a").append(a).append(" mcMode=").append(gm1.invoke(dev, a)).append(" mcState=").append(gm2.invoke(dev, a))
                              .append(" musMode=").append(gm3.invoke(dev, a)).append(" musState=").append(gm4.invoke(dev, a));
                        }
                        java.lang.reflect.Method sm2 = C.getMethod("setAmbientMulticolorState", int.class, int.class);
                        java.lang.reflect.Method sm4 = C.getMethod("setAmbientMusicModeState", int.class, int.class);
                        for (int a = 1; a <= 3; a++) {
                            try { sb.append(" | setMcState(").append(a).append(",0)=").append(sm2.invoke(dev, a, 0)); } catch (Throwable t) { sb.append(" mcErr=").append(t); }
                            try { sb.append(" setMusState(").append(a).append(",0)=").append(sm4.invoke(dev, a, 0)); } catch (Throwable t) { sb.append(" musErr=").append(t); }
                        }
                        try { Thread.sleep(500); } catch (InterruptedException ie) { }
                        java.lang.reflect.Method sC = C.getMethod("setIALColor", int.class, int.class, int.class);
                        java.lang.reflect.Method gC = C.getMethod("getIALColor", int.class);
                        sb.append(" | setColor(0,1,5)=").append(sC.invoke(dev, 0, 1, 5));
                        try { Thread.sleep(800); } catch (InterruptedException ie) { }
                        sb.append(" rb1=").append(gC.invoke(dev, 1));
                        for (int a = 1; a <= 3; a++) {
                            sb.append(" a").append(a).append(" mcState=").append(gm2.invoke(dev, a)).append(" musState=").append(gm4.invoke(dev, a));
                        }
                    } catch (Throwable t) {
                        sb.append(" ERR(").append(MirrorApi.root(t)).append(")");
                    }
                    Log.i(MirrorApi.TAG, sb.toString());
                    MirrorApi.file(ctx, sb.toString());
                    toast(ctx, "IALMODE done");
                    break;
                }
                case "com.hermes.mirror.IALREAD": {
                    StringBuilder sb = new StringBuilder("IALREAD");
                    try {
                        Object dev = Class.forName("android.hardware.bydauto.setting.BYDAutoSettingDevice")
                            .getMethod("getInstance", Context.class).invoke(null, ctx.getApplicationContext());
                        Class<?> C = dev.getClass();
                        sb.append(" area=").append(C.getMethod("getIALArea").invoke(dev));
                        java.lang.reflect.Method gC = C.getMethod("getIALColor", int.class);
                        java.lang.reflect.Method gB = C.getMethod("getIALBrightness", int.class);
                        for (int a = 0; a <= 3; a++) {
                            sb.append(" | a").append(a).append(" c=").append(gC.invoke(dev, a)).append(" b=").append(gB.invoke(dev, a));
                        }
                        for (String m : new String[]{"getAmbientLightSupport", "getAmbientLightColorSupport", "getAmbientAreaSupport",
                                "getAmbientFeedBack", "getAmbientMusicModeState", "getAmbientMulticolorState"}) {
                            try {
                                java.lang.reflect.Method mm = C.getMethod(m, int.class);
                                sb.append(" ").append(m).append("(2)=").append(mm.invoke(dev, 2));
                            } catch (Throwable t) {
                                try { sb.append(" ").append(m).append("=").append(C.getMethod(m).invoke(dev)); } catch (Throwable t2) { }
                            }
                        }
                    } catch (Throwable t) {
                        sb.append(" ERR(").append(MirrorApi.root(t)).append(")");
                    }
                    Log.i(MirrorApi.TAG, sb.toString());
                    MirrorApi.file(ctx, sb.toString());
                    toast(ctx, "IALREAD done");
                    break;
                }
                case "com.hermes.mirror.IALSWEEP": {
                    StringBuilder sb = new StringBuilder("IALSWEEP");
                    try {
                        Object dev = Class.forName("android.hardware.bydauto.setting.BYDAutoSettingDevice")
                            .getMethod("getInstance", Context.class).invoke(null, ctx.getApplicationContext());
                        Class<?> C = dev.getClass();
                        java.lang.reflect.Method sC = C.getMethod("setIALColor", int.class, int.class, int.class);
                        java.lang.reflect.Method gC = C.getMethod("getIALColor", int.class);
                        int max = intent.getIntExtra("max", 12);
                        for (int i = 1; i <= max; i++) {
                            try { sC.invoke(dev, 0, 1, i); } catch (Throwable t) { }
                            try { Thread.sleep(1500); } catch (InterruptedException ie) { }
                            Object rb = null;
                            try { rb = gC.invoke(dev, 1); } catch (Throwable t) { }
                            sb.append(" | ").append(i).append("=").append(rb);
                        }
                    } catch (Throwable t) {
                        sb.append(" ERR(").append(MirrorApi.root(t)).append(")");
                    }
                    Log.i(MirrorApi.TAG, sb.toString());
                    MirrorApi.file(ctx, sb.toString());
                    toast(ctx, "IAL sweep done");
                    break;
                }
                case "com.hermes.mirror.IAL3": {
                    StringBuilder sb = new StringBuilder("IAL3");
                    try {
                        Object dev = Class.forName("android.hardware.bydauto.setting.BYDAutoSettingDevice")
                            .getMethod("getInstance", Context.class).invoke(null, ctx.getApplicationContext());
                        Class<?> C = dev.getClass();
                        java.lang.reflect.Method sC = C.getMethod("setIALColor", int.class, int.class, int.class);
                        java.lang.reflect.Method gC = C.getMethod("getIALColor", int.class);
                        java.lang.reflect.Method sB = C.getMethod("setIALBrightness", int.class, int.class, int.class);
                        java.lang.reflect.Method gB = C.getMethod("getIALBrightness", int.class);
                        java.lang.reflect.Method sI = C.getMethod("setIALInfo", int.class, int.class, int.class, int.class);
                        int[][] combos = {{5,1,0},{1,5,0},{0,1,5},{5,0,1},{1,0,5},{0,5,1}};
                        for (int[] c : combos) {
                            try { Object rc = sC.invoke(dev, c[0], c[1], c[2]); sb.append(" | c(").append(c[0]).append(",").append(c[1]).append(",").append(c[2]).append(")=").append(rc); } catch (Throwable t) { sb.append(" | cERR=").append(t); }
                            try { Thread.sleep(250); } catch (InterruptedException ie) { }
                        }
                        sb.append(" | rb1=").append(gC.invoke(dev, 1)).append(" rb3=").append(gC.invoke(dev, 3));
                        sb.append(" b1=").append(gB.invoke(dev, 1)).append(" b3=").append(gB.invoke(dev, 3));
                        try { Object rc = sB.invoke(dev, 0, 1, 5); sb.append(" setB(0,1,5)=").append(rc); } catch (Throwable t) { sb.append(" setBERR=").append(t); }
                        try { Object rc = sI.invoke(dev, 1, 1, 5, 5); sb.append(" setInfo(1,1,5,5)=").append(rc); } catch (Throwable t) { sb.append(" setInfoERR=").append(t); }
                    } catch (Throwable t) {
                        sb.append(" ERR(").append(MirrorApi.root(t)).append(")");
                    }
                    Log.i(MirrorApi.TAG, sb.toString());
                    MirrorApi.file(ctx, sb.toString());
                    toast(ctx, "IAL3 done");
                    break;
                }
                case "com.hermes.mirror.RADAR": {
                    StringBuilder sb = new StringBuilder("RADAR");
                    try {
                        Object dev = Class.forName("android.hardware.bydauto.radar.BYDAutoRadarDevice")
                            .getMethod("getInstance", Context.class).invoke(null, ctx.getApplicationContext());
                        Class<?> C = dev.getClass();
                        try {
                            int[] d = (int[]) C.getMethod("getAllRadarDistance").invoke(dev);
                            sb.append(" dist=").append(d == null ? "null" : java.util.Arrays.toString(d));
                        } catch (Throwable t) { sb.append(" distErr=").append(MirrorApi.root(t)); }
                        try {
                            int[] d = (int[]) C.getMethod("getAllRadarObstacleDistances").invoke(dev);
                            sb.append(" obst=").append(d == null ? "null" : java.util.Arrays.toString(d));
                        } catch (Throwable t) { sb.append(" obstErr=").append(MirrorApi.root(t)); }
                        try {
                            Object s = C.getMethod("getReverseRadarSwitchState").invoke(dev);
                            sb.append(" revSw=").append(s);
                        } catch (Throwable t) { }
                        try {
                            StringBuilder per = new StringBuilder();
                            java.lang.reflect.Method gd = C.getMethod("getRadarObstacleDistance", int.class);
                            for (int a = 1; a <= 9; a++) per.append(" ").append(a).append("=").append(gd.invoke(dev, a));
                            sb.append(" perArea=").append(per);
                        } catch (Throwable t) { sb.append(" perAreaErr=").append(MirrorApi.root(t)); }
                    } catch (Throwable t) {
                        sb.append(" ERR(").append(MirrorApi.root(t)).append(")");
                    }
                    Log.i(MirrorApi.TAG, sb.toString());
                    MirrorApi.file(ctx, sb.toString());
                    toast(ctx, "RADAR probe done");
                    break;
                }
                case "com.hermes.mirror.MCU": {
                    int val = intent.getIntExtra("val", 1);
                    int rc = MirrorApi.mcuPower(ctx, val);
                    toast(ctx, "mcuPower(" + val + ") rc=" + rc);
                    break;
                }
                case "com.hermes.mirror.POWER": {
                    MirrorApi.init(ctx);
                    StringBuilder sb = new StringBuilder("POWER");
                    try {
                        Object dev = Class.forName("android.hardware.bydauto.setting.BYDAutoSettingDevice")
                            .getMethod("getInstance", Context.class).invoke(null, ctx.getApplicationContext());
                        for (String g : new String[]{"getDelayPowerDownTime", "getDelayPowerOffTime",
                                                     "getDelayPowerOffStatus", "getAutoPowerOffState"}) {
                            try {
                                Object v = dev.getClass().getMethod(g).invoke(dev);
                                sb.append(" ").append(g.replace("get", "")).append("=").append(v);
                            } catch (Throwable t) {
                                sb.append(" ").append(g).append("=ERR(").append(MirrorApi.root(t)).append(")");
                            }
                        }
                    } catch (Throwable t) {
                        sb.append(" setting-dir ERR(").append(MirrorApi.root(t)).append(")");
                    }
                    Log.i(MirrorApi.TAG, sb.toString());
                    toast(ctx, sb.toString());
                    break;
                }
                case "com.hermes.mirror.RULECLR": {
                    Rules.save(ctx, new java.util.ArrayList<Rules.Rule>());
                    Log.i(MirrorApi.TAG, "RULECLR done");
                    toast(ctx, "rules cleared");
                    break;
                }
                case "com.hermes.mirror.SETTING": {
                    String key = intent.getStringExtra("key");
                    int val = intent.getIntExtra("val", -1);
                    boolean ok = MirrorApi.settingSet(ctx, key, val);
                    int rb = MirrorApi.settingGet(ctx, key);
                    MirrorApi.file(ctx, "SETTING " + key + "=" + val + " ok=" + ok + " readback=" + rb);
                    toast(ctx, key + "=" + rb);
                    break;
                }
                case "com.hermes.mirror.AVMAUTO": {
                    int v = intent.getIntExtra("val", 1);
                    ctx.getSharedPreferences("mirror", Context.MODE_PRIVATE).edit()
                        .putBoolean("avmAuto", v != 0).apply();
                    MirrorApi.file(ctx, "AVMAUTO " + (v != 0 ? "ON" : "OFF"));
                    toast(ctx, "avmAuto " + (v != 0 ? "ON" : "OFF"));
                    break;
                }
                case "com.hermes.mirror.SIGNAL": {
                    int sg = MirrorApi.turnSignal(ctx);
                    MirrorApi.file(ctx, "SIGNAL state=" + sg + " " + MirrorApi.turnSignalDebug(ctx));
                    Log.i(MirrorApi.TAG, "SIGNAL state=" + sg);
                    toast(ctx, "signal=" + sg);
                    break;
                }
                case "com.hermes.mirror.DUMP": {
                    MirrorApi.init(ctx);
                    String s = DumpProbe.run(ctx);
                    Log.i(MirrorApi.TAG, "DUMP " + s);
                    MirrorApi.file(ctx, "DUMP " + s);
                    toast(ctx, "DUMP" + s);
                    break;
                }
                case "com.hermes.mirror.DRL": {
                    String mode = intent.getStringExtra("mode");
                    if (mode == null) mode = "STATUS";
                    mode = mode.toUpperCase(java.util.Locale.US);
                    MirrorApi.init(ctx);
                    MirrorApi.refresh(ctx);
                    StringBuilder sb = new StringBuilder("DRL " + mode + " state=" + MirrorApi.drl());
                    if (mode.equals("AUTO")) {
                        ctx.getSharedPreferences("mirror", Context.MODE_PRIVATE).edit()
                            .putBoolean("drlAuto", true).apply();
                        sb.append(" auto=on (off in P, on when driving)");
                    } else if (mode.equals("MANUAL")) {
                        ctx.getSharedPreferences("mirror", Context.MODE_PRIVATE).edit()
                            .putBoolean("drlAuto", false).apply();
                        sb.append(" auto=off");
                    } else if (mode.equals("ON") || mode.equals("OFF")) {
                        ctx.getSharedPreferences("mirror", Context.MODE_PRIVATE).edit()
                            .putBoolean("drlAuto", false).apply();
                        int v = mode.equals("ON") ? MirrorApi.DRL_OPEN : MirrorApi.DRL_CLOSE;
                        int rc = MirrorApi.setDrl(ctx, v);
                        sb.append(" rc=").append(rc).append(" readback=").append(MirrorApi.drl());
                    }
                    Log.i(MirrorApi.TAG, sb.toString());
                    toast(ctx, sb.toString());
                    break;
                }
                case "com.hermes.mirror.AC": {
                    String mode = intent.getStringExtra("mode");
                    if (mode == null) mode = "STATUS";
                    mode = mode.toUpperCase(java.util.Locale.US);
                    MirrorApi.init(ctx);
                    MirrorApi.refresh(ctx);
                    String out;
                    if (mode.equals("FAN")) {
                        out = MirrorApi.acFan(ctx);
                    } else if (mode.startsWith("AUTO")) {
                        int t = intent.getIntExtra("temp", 24);
                        if (t < 17 || t > 33) t = 24;
                        ctx.getSharedPreferences("mirror", Context.MODE_PRIVATE).edit()
                            .putInt("acTemp", t).apply();
                        out = MirrorApi.acAuto(ctx, t);
                    } else if (mode.equals("PROBE")) {
                        out = MirrorApi.acProbeMode(ctx, intent.getIntExtra("a", 0), intent.getIntExtra("b", 0));
                    } else if (mode.equals("COMP")) {
                        out = MirrorApi.acCompressor(ctx, intent.getIntExtra("on", 1));
                    } else if (mode.equals("SEAT")) {
                        out = MirrorApi.seatVent(ctx, intent.getIntExtra("pos", 1), intent.getIntExtra("level", 3));
                    } else if (mode.equals("SEATSET")) {
                        out = MirrorApi.seatSet(ctx, intent.getIntExtra("pos", 1), intent.getIntExtra("level", 1));
                    } else if (mode.equals("SEATSWEEP")) {
                        out = MirrorApi.seatSweep(ctx, intent.getIntExtra("pos", 1));
                    } else if (mode.equals("SEAT5")) {
                        out = MirrorApi.seatVent5(ctx, intent.getIntExtra("pos", 1), intent.getIntExtra("state", 0));
                    } else if (mode.equals("SEATREAD")) {
                        out = MirrorApi.seatRead(ctx, intent.getIntExtra("pos", 1));
                    } else if (mode.equals("SEATCONST")) {
                        out = MirrorApi.seatConstants(ctx);
                    } else if (mode.equals("OFF")) {
                        out = MirrorApi.acOff(ctx);
                    } else if (mode.equals("RULE")) {
                        boolean on = !"OFF".equalsIgnoreCase(intent.getStringExtra("state"));
                        ctx.getSharedPreferences("mirror", Context.MODE_PRIVATE).edit()
                            .putBoolean("acRule", on).apply();
                        out = "AC RULE " + (on ? "ON (fan in P, AUTO while driving)" : "OFF");
                    } else {
                        out = "AC " + MirrorApi.acDescribe();
                    }
                    Log.i(MirrorApi.TAG, out);
                    toast(ctx, out);
                    break;
                }

                case "com.hermes.mirror.BLEBIND": {
                    String mac = intent.getStringExtra("mac");
                    if (mac != null) {
                        ctx.getSharedPreferences("mirror", Context.MODE_PRIVATE).edit()
                            .putString("ble_mac", mac.toUpperCase()).apply();
                        BleButton.connect(ctx);
                    }
                    String s = "ble_mac=" + ctx.getSharedPreferences("mirror", Context.MODE_PRIVATE)
                        .getString("ble_mac", "none");
                    MirrorApi.file(ctx, s);
                    toast(ctx, s);
                    break;
                }
                case "com.hermes.mirror.BLEWRITE": {
                    String hex = intent.getStringExtra("hex");
                    String r = BleButton.writeHex(ctx, hex == null ? "" : hex.replace(" ", ""));
                    MirrorApi.file(ctx, r);
                    toast(ctx, r);
                    break;
                }
                case "com.hermes.mirror.WINDSRC": {
                    int src = intent.getIntExtra("src", 0);
                    boolean on = intent.getBooleanExtra("on", false);
                    String r = MirrorApi.windTest(ctx, src, on ? 3 : 0);
                    MirrorApi.file(ctx, r);
                    toast(ctx, r);
                    break;
                }
                case "com.hermes.mirror.WINRAW": {
                    String r = MirrorApi.window(ctx, intent.getIntExtra("pos", 1), intent.getIntExtra("mode", 1));
                    MirrorApi.file(ctx, r);
                    toast(ctx, r);
                    break;
                }
                case "com.hermes.mirror.WINREAD": {
                    String r = MirrorApi.winRead(ctx);
                    MirrorApi.file(ctx, r);
                    toast(ctx, r);
                    break;
                }
                case "com.hermes.mirror.ACRAW": {
                    String r = MirrorApi.rawAc(ctx, intent.getStringExtra("method"), intent.getStringExtra("args"));
                    MirrorApi.file(ctx, r);
                    toast(ctx, r);
                    break;
                }
                case "com.hermes.mirror.GUARD": {
                    android.content.SharedPreferences sp = ctx.getSharedPreferences("mirror", Context.MODE_PRIVATE);
                    if (intent.hasExtra("thr")) sp.edit().putInt("cg_thr", intent.getIntExtra("thr", 60)).apply();
                    if (intent.getBooleanExtra("reset", false)) sp.edit().putLong("cg_last", 0L).apply();
                    String r = MirrorApi.chargeGuard(ctx);
                    Log.i(MirrorApi.TAG, "GUARD -> " + r);
                    toast(ctx, "GUARD " + r);
                    break;
                }
                case "com.hermes.mirror.PLAN": {
                    String r = MirrorApi.plan(ctx, intent.getStringExtra("args"));
                    Log.i(MirrorApi.TAG, r);
                    toast(ctx, r);
                    break;
                }
                case "com.hermes.mirror.SOC": {
                    String r = MirrorApi.socInfo(ctx);
                    Log.i(MirrorApi.TAG, r);
                    toast(ctx, r);
                    break;
                }
                case "com.hermes.mirror.CHGINFO": {
                    String r = MirrorApi.chgInfo(ctx);
                    Log.i(MirrorApi.TAG, r);
                    toast(ctx, r);
                    break;
                }
                case "com.hermes.mirror.ACLIMIT": {
                    String r = MirrorApi.acLimit(ctx, intent.getIntExtra("value", -1));
                    Log.i(MirrorApi.TAG, r);
                    toast(ctx, r);
                    break;
                }
                case "com.hermes.mirror.ROTATE": {
                    String r = MirrorApi.padRotate(ctx, intent.getIntExtra("value", -1));
                    Log.i(MirrorApi.TAG, r);
                    toast(ctx, r);
                    break;
                }
                case "com.hermes.mirror.SEATRAW": {
                    String r = MirrorApi.rawSeat(ctx, intent.getStringExtra("method"), intent.getStringExtra("args"));
                    MirrorApi.file(ctx, r);
                    toast(ctx, r);
                    break;
                }
                case "com.hermes.byd.set": {
                    int dev = intent.getIntExtra("device", -1);
                    int feat = intent.getIntExtra("feature", -1);
                    int val = intent.getIntExtra("value", -999);
                    MirrorApi.file(ctx, "DIKEY set device=" + dev + " feature=" + feat + " value=" + val);
                    break;
                }
                case "com.hermes.byd.get": {
                    int dev = intent.getIntExtra("device", -1);
                    int feat = intent.getIntExtra("feature", -1);
                    MirrorApi.file(ctx, "DIKEY get device=" + dev + " feature=" + feat);
                    break;
                }
                case "com.hermes.mirror.AVMSW": {
                    // pure BYD switch, no HOME intent and no process kill — for testing the MCU-level close
                    int st = intent.getIntExtra("state", 1);
                    String out = MirrorApi.avmSet(ctx, st);
                    Log.i(MirrorApi.TAG, out);
                    toast(ctx, out);
                    break;
                }
                case "com.hermes.mirror.AVM": {
                    String m = intent.getStringExtra("mode");
                    if (m == null) m = "ON";
                    String out;
                    if (m.equalsIgnoreCase("PANO")) {
                        int panoOut = intent.getIntExtra("out", 7);
                        int panoMode = intent.getIntExtra("pano_mode", 1);
                        String res = MirrorApi.panoSet(ctx, panoOut, panoMode, intent.getIntExtra("rot", 0));
                        Log.i(MirrorApi.TAG, res);
                        toast(ctx, res);
                        break;
                    }
                    if (m.equalsIgnoreCase("OFF")) {
                        MirrorApi.closeAvm(ctx);
                        out = MirrorApi.avmSet(ctx, 1) + " | " + "avm off (home)";
                    } else {
                        out = MirrorApi.avmSet(ctx, 2) + (MirrorApi.startAvm(ctx) ? " | activity fallback" : "");
                    }
                    Log.i(MirrorApi.TAG, out);
                    toast(ctx, out);
                    break;
                }
                case "com.hermes.mirror.ENABLE":
                case "com.hermes.mirror.DISABLE": {
                    boolean on = action.endsWith("ENABLE");
                    ctx.getSharedPreferences("mirror", Context.MODE_PRIVATE).edit()
                        .putBoolean("enabled", on).apply();
                    String s = "auto-fold " + (on ? "ENABLED" : "DISABLED");
                    Log.i(MirrorApi.TAG, s);
                    toast(ctx, s);
                    break;
                }
                case "com.hermes.mirror.STATUS": {
                    MirrorApi.init(ctx);
                    MirrorApi.refresh(ctx);
                    String s = MirrorApi.describe();
                    Log.i(MirrorApi.TAG, "STATUS " + s);
                    toast(ctx, s);
                    break;
                }
                case "com.hermes.mirror.FOLD":
                case "com.hermes.mirror.UNFOLD": {
                    boolean fold = action.endsWith("FOLD");
                    int rc = fold ? MirrorApi.fold(ctx) : MirrorApi.unfold(ctx);
                    String s = (fold ? "FOLD" : "UNFOLD") + " rc=" + rc + " | " + MirrorApi.describe();
                    Log.i(MirrorApi.TAG, s);
                    toast(ctx, s);
                    break;
                }
            }
        } catch (Throwable t) {
            Log.e(MirrorApi.TAG, "failed " + action + ": " + MirrorApi.root(t), t);
            toast(ctx, "failed: " + MirrorApi.root(t));
        }
    }

    private void toast(Context ctx, String s) {
        Toast.makeText(ctx, s, Toast.LENGTH_LONG).show();
        try {
            java.io.File f = new java.io.File(ctx.getExternalFilesDir(null), "mirror.log");
            java.io.FileWriter w = new java.io.FileWriter(f, true);
            w.write(new java.text.SimpleDateFormat("HH:mm:ss", java.util.Locale.US).format(new java.util.Date())
                + " " + s + "\n");
            w.close();
        } catch (Throwable ignored) {
        }
    }
}
