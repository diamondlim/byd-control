package com.hermes.mirrorauto;

import android.content.Context;

import java.lang.reflect.Method;

/** Reflects every no-arg getter on the likely vehicle devices and reports non-trivial values. */
final class DumpProbe {
    private static final String[] DEVICES = {
        "android.hardware.bydauto.gearbox.BYDAutoGearboxDevice",
        "android.hardware.bydauto.instrument.BYDAutoInstrumentDevice",
        "android.hardware.bydauto.bodywork.BYDAutoBodyworkDevice",
        "android.hardware.bydauto.speed.BYDAutoSpeedDevice",
        "android.hardware.bydauto.vehicledata.BYDAutoVehicleDataDevice",
        "android.hardware.bydauto.signal.BYDAutoSignalDevice",
        "android.hardware.bydauto.setting.BYDAutoSettingDevice",
        "android.hardware.bydauto.ota.BYDAutoOtaDevice",
        "android.hardware.bydauto.motor.BYDAutoMotorDevice",
        "android.hardware.bydauto.collectdata.BYDAutoCollectDataDevice",
        "android.hardware.bydauto.statistic.BYDAutoStatisticDevice",
    };

    static String run(Context ctx) {
        StringBuilder sb = new StringBuilder();
        for (String name : DEVICES) {
            sb.append("\n[").append(name.substring(name.lastIndexOf('.') + 1)).append("] ");
            Object dev;
            try {
                Class<?> c = Class.forName(name);
                dev = c.getMethod("getInstance", Context.class).invoke(null, ctx.getApplicationContext());
            } catch (Throwable t) {
                sb.append("init ERR(").append(MirrorApi.root(t)).append(")");
                continue;
            }
            if (dev == null) {
                sb.append("null");
                continue;
            }
            int hits = 0;
            for (Method m : dev.getClass().getMethods()) {
                if (m.getParameterCount() != 0 || !m.getName().startsWith("get")) continue;
                String n = m.getName();
                if (n.equals("getClass") || n.equals("getDevicetype") || n.equals("getType")
                    || n.equals("getFeatureList") || n.startsWith("getGet") || n.startsWith("getSet")) continue;
                try {
                    Object v = m.invoke(dev);
                    String s = String.valueOf(v);
                    boolean trivial = v == null || s.equals("0") || s.equals("0.0") || s.equals("")
                        || s.equals("false") || s.equals("[]") || s.equals("127");
                    if (!trivial) {
                        sb.append(n).append("=").append(s).append(" ");
                        hits++;
                    }
                } catch (Throwable ignored) {
                }
                if (hits > 12) break;
            }
            if (hits == 0) sb.append("(all zero/empty)");
        }
        return sb.toString();
    }
}
