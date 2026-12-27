package com.hermes.mirrorauto;

import android.content.Context;

import org.json.JSONArray;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.Calendar;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * User-defined automation rules: AND/OR conditions -> optional delay -> action.
 * Stored as JSON in the "mirror" preferences, evaluated by MirrorService every loop pass.
 * Fires on the false->true edge only; with a delay the combined condition must stay true for N seconds.
 */
public class Rules {

    public static class Cond {
        public String trg = "gear_p";
        public int v1, v2;

        public String text() {
            StringBuilder sb = new StringBuilder(trgLabel(trg));
            if (trg.equals("speed_above") || trg.equals("speed_below")) sb.append(" ").append(v1).append(" km/h");
            if (trg.equals("time")) sb.append(" ").append(String.format("%02d:%02d", v1 / 60, v1 % 60))
                    .append(v2 == 0 ? " daily" : " days=" + v2);
            return sb.toString();
        }
    }

    public static class Act {
        public String act = "fold";
        public int a1, a2;
        public int delay = 0;                 // seconds after the rule fires

        public String text() {
            StringBuilder sb = new StringBuilder(actLabel(act));
            if (act.equals("ac_auto") || act.equals("ac_on")) sb.append(" ").append(a1).append("C");
            if (act.equals("seat")) sb.append(" pos=").append(a1).append(" lvl=").append(a2);
            if (act.equals("win")) sb.append(" pos=").append(a1).append(" ").append(a2).append("%");
            if (act.equals("pano")) sb.append(" out=").append(a1).append(" mode=").append(a2);
            if (act.equals("mcu")) sb.append(" ").append(a1);
            if (delay > 0) sb.append(" +").append(delay).append("s");
            return sb.toString();
        }
    }

    public static class Rule {
        public int id;
        public boolean on = true;
        public String logic = "and";          // "and" = all conditions, "or" = any condition
        public List<Cond> conds = new ArrayList<>();
        public int delay = 0;                 // seconds the condition must hold before firing
        public List<Act> acts = new ArrayList<>();

        public String describe() {
            StringBuilder sb = new StringBuilder("IF ");
            String joiner = logic.equals("or") ? " OR " : " AND ";
            if (conds.isEmpty()) {
                sb.append("?");
            } else {
                for (int i = 0; i < conds.size(); i++) {
                    if (i > 0) sb.append(joiner);
                    sb.append(conds.get(i).text());
                }
            }
            if (delay > 0) sb.append("  (hold ").append(delay).append("s)");
            sb.append("  ->  ");
            for (int i = 0; i < acts.size(); i++) {
                if (i > 0) sb.append(", ");
                sb.append(acts.get(i).text());
            }
            return sb.toString();
        }
    }

    public static final String[] TRG_KEYS = {"gear_p", "gear_r", "gear_n", "gear_d", "gear_s", "gear_m", "gear_drive", "power_on", "signal_l", "signal_r", "signal_any", "speed_above", "speed_below", "time", "avm_open"};
    public static final String[] TRG_LABELS = {"Gear P", "Gear R", "Gear N", "Gear D", "Gear S", "Gear M", "Gear != P", "Power on", "Signal L", "Signal R", "Signal any", "Speed >", "Speed <", "Time", "AVM on"};
    public static final String[] ACT_KEYS = {"fold", "unfold", "ac_fan", "ac_auto", "ac_off", "ac_temp_up", "ac_temp_dn", "ac_fan_up", "ac_fan_dn", "ac_cool_on", "ac_cool_off", "ac_recirc_on", "ac_recirc_off", "def_f_on", "def_f_off", "def_r_on", "def_r_off", "ac_comp_on", "ac_comp_off", "ac_on", "seat", "drl_on", "drl_off", "win", "pano", "avm_open", "mcu", "vol_up", "vol_dn", "media_pp", "media_next", "media_prev", "icc_on", "icc_off", "lka_on", "lka_off", "elka_on", "elka_off"};
    public static final String[] ACT_LABELS = {"Fold", "Unfold", "Fan only", "AC auto", "AC off", "Temp +1", "Temp -1", "Fan +1", "Fan -1", "Max cool on", "Max cool off", "Recirc on", "Recirc off", "Defrost F on", "Defrost F off", "Defrost R on", "Defrost R off", "Comp on", "Comp off", "AC on (temp)", "Seat vent", "DRL on", "DRL off", "Windows", "Sunroof", "AVM open", "MCU power", "Vol +", "Vol -", "Play/Pause", "Next", "Prev", "ICC on", "ICC off", "Lane keep on", "Lane keep off", "ELKA on", "ELKA off"};

    public static String trgLabel(String k) {
        for (int i = 0; i < TRG_KEYS.length; i++) if (TRG_KEYS[i].equals(k)) return TRG_LABELS[i];
        return k;
    }

    public static String actLabel(String k) {
        for (int i = 0; i < ACT_KEYS.length; i++) if (ACT_KEYS[i].equals(k)) return ACT_LABELS[i];
        return k;
    }

    public static int trgIndex(String k) {
        for (int i = 0; i < TRG_KEYS.length; i++) if (TRG_KEYS[i].equals(k)) return i;
        return 0;
    }

    public static int actIndex(String k) {
        for (int i = 0; i < ACT_KEYS.length; i++) if (ACT_KEYS[i].equals(k)) return i;
        return 0;
    }

    public static List<Rule> load(Context ctx) {
        List<Rule> out = new ArrayList<>();
        String s = ctx.getSharedPreferences("mirror", Context.MODE_PRIVATE).getString("rules_json", "[]");
        try {
            JSONArray a = new JSONArray(s);
            for (int i = 0; i < a.length(); i++) {
                JSONObject o = a.getJSONObject(i);
                Rule r = new Rule();
                r.id = o.optInt("id", i + 1);
                r.on = o.optBoolean("on", true);
                r.logic = o.optString("logic", "and");
                r.delay = o.optInt("delay", 0);
                JSONArray as = o.optJSONArray("acts");
                if (as != null) {
                    for (int k = 0; k < as.length(); k++) {
                        JSONObject ao = as.getJSONObject(k);
                        Act act = new Act();
                        act.act = ao.optString("act", "fold");
                        act.a1 = ao.optInt("a1", 0);
                        act.a2 = ao.optInt("a2", 0);
                        act.delay = ao.optInt("delay", 0);
                        r.acts.add(act);
                    }
                } else if (o.has("act")) {
                    // legacy single-action rule
                    Act act = new Act();
                    act.act = o.optString("act", "fold");
                    act.a1 = o.optInt("a1", 0);
                    act.a2 = o.optInt("a2", 0);
                    r.acts.add(act);
                }
                JSONArray cs = o.optJSONArray("conds");
                if (cs != null) {
                    for (int k = 0; k < cs.length(); k++) {
                        JSONObject co = cs.getJSONObject(k);
                        Cond c = new Cond();
                        c.trg = co.optString("trg", "gear_p");
                        c.v1 = co.optInt("v1", 0);
                        c.v2 = co.optInt("v2", 0);
                        r.conds.add(c);
                    }
                } else if (o.has("trg")) {
                    // legacy single-trigger rule
                    Cond c = new Cond();
                    c.trg = o.optString("trg", "gear_p");
                    c.v1 = o.optInt("v1", 0);
                    c.v2 = o.optInt("v2", 0);
                    r.conds.add(c);
                }
                out.add(r);
            }
        } catch (Throwable ignored) {
        }
        return out;
    }

    public static void save(Context ctx, List<Rule> rules) {
        JSONArray a = new JSONArray();
        int next = 1;
        for (Rule r : rules) {
            if (r.id <= 0) r.id = next++;
            if (r.id >= next) next = r.id + 1;
            try {
                JSONObject o = new JSONObject();
                o.put("id", r.id);
                o.put("on", r.on);
                o.put("logic", r.logic);
                o.put("delay", r.delay);
                JSONArray acts = new JSONArray();
                for (Act act : r.acts) {
                    JSONObject ao = new JSONObject();
                    ao.put("act", act.act);
                    ao.put("a1", act.a1);
                    ao.put("a2", act.a2);
                    ao.put("delay", act.delay);
                    acts.put(ao);
                }
                o.put("acts", acts);
                JSONArray cs = new JSONArray();
                for (Cond c : r.conds) {
                    JSONObject co = new JSONObject();
                    co.put("trg", c.trg);
                    co.put("v1", c.v1);
                    co.put("v2", c.v2);
                    cs.put(co);
                }
                o.put("conds", cs);
                a.put(o);
            } catch (Throwable ignored) {
            }
        }
        ctx.getSharedPreferences("mirror", Context.MODE_PRIVATE).edit()
                .putString("rules_json", a.toString()).apply();
    }

    public static int nextId(List<Rule> rules) {
        int m = 0;
        for (Rule r : rules) if (r.id > m) m = r.id;
        return m + 1;
    }

    private static volatile long lastPowerOn = 0;
    private static volatile long lastLeftLit = 0;
    private static volatile long lastRightLit = 0;

    /** Debounced indicator state: the lamp blinks, so "on" = lit within the last 3 s (bits 2 left / 4 right). */
    private static int signalBits(Context ctx) {
        int sg = MirrorApi.turnSignal(ctx);
        long now = System.currentTimeMillis();
        if ((sg & 2) == 2) lastLeftLit = now;
        if ((sg & 4) == 4) lastRightLit = now;
        int out = 0;
        if (lastLeftLit > 0 && now - lastLeftLit < 3000L) out |= 2;
        if (lastRightLit > 0 && now - lastRightLit < 3000L) out |= 4;
        return out;
    }

    /** Called by AutoStart / MirrorService when the head unit or car powers up. */
    public static void markPowerOn() {
        lastPowerOn = System.currentTimeMillis();
    }

    private static final Map<Integer, Long> pendingSince = new HashMap<>();
    private static final Map<Integer, Boolean> firedState = new HashMap<>();
    private static final Map<Integer, Long> lastTimeFire = new HashMap<>();

    /** Evaluate all rules once. Fires when the combined condition becomes true and holds for `delay` seconds. */
    public static void eval(Context ctx) {
        List<Rule> rules = load(ctx);
        int gear = MirrorApi.gear();
        double car = MirrorApi.carSpeedKmh();
        double gps = MirrorApi.speedKmh();
        double kmh = car > 0 ? car : gps;
        if (kmh < 0) kmh = 0;

        for (Rule r : rules) {
            long now = System.currentTimeMillis();
            if (!r.on) {
                pendingSince.remove(r.id);
                firedState.put(r.id, false);
                continue;
            }
            boolean c = combined(ctx, r, gear, kmh);
            if (!c) {
                pendingSince.remove(r.id);
                firedState.put(r.id, false);
                continue;
            }
            Long since = pendingSince.get(r.id);
            if (since == null) {
                since = now;
                pendingSince.put(r.id, now);
            }
            if (now - since < r.delay * 1000L) continue;     // still holding
            boolean was = firedState.get(r.id) != null && firedState.get(r.id);
            if (was) continue;

            if (hasTimeCond(r)) {
                long nowMin = now / 60000;
                Long last = lastTimeFire.get(r.id);
                if (last != null && last == nowMin) { firedState.put(r.id, true); continue; }
                lastTimeFire.put(r.id, nowMin);
            }
            firedState.put(r.id, true);
            fire(ctx, r);
        }
    }

    private static boolean hasTimeCond(Rule r) {
        for (Cond c : r.conds) if (c.trg.equals("time")) return true;
        return false;
    }

    private static boolean combined(Context ctx, Rule r, int gear, double kmh) {
        if (r.conds.isEmpty()) return false;
        boolean or = "or".equals(r.logic);
        boolean acc = !or;                 // AND starts true, OR starts false
        for (Cond c : r.conds) {
            boolean v = cond(ctx, c, gear, kmh);
            if (or) acc = acc || v;
            else acc = acc && v;
        }
        return acc;
    }

    private static boolean cond(Context ctx, Cond c, int gear, double kmh) {
        switch (c.trg) {
            case "gear_p":
                return gear == MirrorApi.GEAR_P;
            case "gear_r":
                return gear == MirrorApi.GEAR_R;
            case "gear_n":
                return gear == MirrorApi.GEAR_N;
            case "gear_d":
                return gear == MirrorApi.GEAR_D;
            case "gear_s":
                return gear == MirrorApi.GEAR_S;
            case "gear_m":
                return gear == MirrorApi.GEAR_M;
            case "gear_drive":
                return gear > 0 && gear != MirrorApi.GEAR_P;
            case "signal_l":
                return (signalBits(ctx) & 2) != 0;
            case "signal_r":
                return (signalBits(ctx) & 4) != 0;
            case "signal_any":
                return (signalBits(ctx) & 6) != 0;
            case "power_on":
                return lastPowerOn > 0 && System.currentTimeMillis() - lastPowerOn < 120000L;
            case "speed_above":
                return kmh >= c.v1;
            case "speed_below":
                return kmh > 0 && kmh < c.v1;
            case "avm_open":
                return MirrorApi.isForeground(ctx, "com.byd.avm");
            case "time": {
                Calendar cal = Calendar.getInstance();
                int mod = cal.get(Calendar.HOUR_OF_DAY) * 60 + cal.get(Calendar.MINUTE);
                int dow = cal.get(Calendar.DAY_OF_WEEK);
                int bit = (dow == Calendar.SUNDAY) ? 6 : dow - 2; // Mon=bit0 .. Sun=bit6
                boolean dayOk = c.v2 == 0 || (c.v2 & (1 << bit)) != 0;
                return mod == c.v1 && dayOk;
            }
            default:
                return false;
        }
    }

    private static void fire(final Context ctx, Rule r) {
        try {
            MirrorApi.file(ctx, "RULE fired: " + r.describe());
            final Context app = ctx.getApplicationContext();
            for (final Act a : r.acts) {
                if (a.delay <= 0) {
                    runAct(app, a);
                } else {
                    MirrorApi.file(ctx, "RULE action delayed " + a.delay + "s: " + a.text());
                    Thread t = new Thread(() -> {
                        try { Thread.sleep(a.delay * 1000L); } catch (InterruptedException ignored) { return; }
                        runAct(app, a);
                    }, "rule-delay");
                    t.setDaemon(true);
                    t.start();
                }
            }
        } catch (Throwable t) {
            MirrorApi.file(ctx, "RULE error: " + MirrorApi.root(t));
        }
    }

    private static void runAct(Context ctx, Act a) {
        try {
            MirrorApi.file(ctx, "RULE action: " + a.text());
            switch (a.act) {
                case "fold": MirrorApi.fold(ctx); break;
                case "unfold": MirrorApi.unfold(ctx); break;
                case "ac_fan": MirrorApi.acFan(ctx); break;
                case "ac_auto": MirrorApi.acAuto(ctx, a.a1 > 0 ? a.a1 : 24); break;
                case "ac_off": MirrorApi.acOff(ctx); break;
                case "ac_temp_up": MirrorApi.acTempStep(ctx, 1); break;
                case "ac_temp_dn": MirrorApi.acTempStep(ctx, -1); break;
                case "ac_fan_up": MirrorApi.acFanStep(ctx, 1); break;
                case "ac_fan_dn": MirrorApi.acFanStep(ctx, -1); break;
                case "ac_cool_on": MirrorApi.acMaxCool(ctx, true); break;
                case "ac_cool_off": MirrorApi.acMaxCool(ctx, false); break;
                case "ac_recirc_on": MirrorApi.acRecirc(ctx, true); break;
                case "ac_recirc_off": MirrorApi.acRecirc(ctx, false); break;
                case "def_f_on": MirrorApi.acDefrost(ctx, true, true); break;
                case "def_f_off": MirrorApi.acDefrost(ctx, true, false); break;
                case "def_r_on": MirrorApi.acDefrost(ctx, false, true); break;
                case "def_r_off": MirrorApi.acDefrost(ctx, false, false); break;
                case "ac_comp_on": MirrorApi.acComp(ctx, true); break;
                case "ac_comp_off": MirrorApi.acComp(ctx, false); break;
                case "ac_on": MirrorApi.acOn(ctx, a.a1 > 0 ? a.a1 : 24); break;
                case "seat": MirrorApi.seatSet(ctx, a.a1, a.a2); break;
                case "drl_on": MirrorApi.setDrl(ctx, MirrorApi.DRL_OPEN); break;
                case "drl_off": MirrorApi.setDrl(ctx, MirrorApi.DRL_CLOSE); break;
                case "win": MirrorApi.winLevel(ctx, a.a1, a.a2); break;
                case "pano": MirrorApi.panoSet(ctx, a.a1, a.a2, 0); break;
                case "avm_open": MirrorApi.startAvm(ctx); break;
                case "mcu": MirrorApi.mcuPower(ctx, a.a1); break;
                case "vol_up": MirrorApi.volStep(ctx, 1); break;
                case "vol_dn": MirrorApi.volStep(ctx, -1); break;
                case "media_pp": MirrorApi.media(ctx, "playpause"); break;
                case "media_next": MirrorApi.media(ctx, "next"); break;
                case "media_prev": MirrorApi.media(ctx, "prev"); break;
                case "icc_on": MirrorApi.settingSet(ctx, "integrated_cruise_assist", 1); break;
                case "icc_off": MirrorApi.settingSet(ctx, "integrated_cruise_assist", 0); break;
                case "lka_on": MirrorApi.settingSet(ctx, "lane_keeping", 1); break;
                case "lka_off": MirrorApi.settingSet(ctx, "lane_keeping", 0); break;
                case "elka_on": MirrorApi.settingSet(ctx, "emergency_lane_keep_assist", 1); break;
                case "elka_off": MirrorApi.settingSet(ctx, "emergency_lane_keep_assist", 0); break;
            }
        } catch (Throwable t) {
            MirrorApi.file(ctx, "RULE action error: " + MirrorApi.root(t));
        }
    }
}
