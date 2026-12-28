package com.hermes.mirrorauto;

import android.content.Context;
import android.content.SharedPreferences;

import org.json.JSONObject;

import java.io.BufferedReader;
import java.io.InputStreamReader;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.InetAddress;
import java.net.ServerSocket;
import java.net.URL;
import java.net.Socket;
import java.net.URLDecoder;
import java.util.Calendar;

/**
 * Small HTTP API for the phone app / Home Assistant / curl.
 *
 *   GET /status                       -> SoC, power, gun, AC limit, charge limit
 *   GET /aclimit?value=N              -> AC current limit state 1..5 (1=6A ... 5=MAX)
 *   GET /limit?thr=N                  -> charge-guard threshold (10..100), clears the 20 h latch
 *   GET /limit/on?val=0|1             -> charge-guard master switch
 *   GET /stop                         -> stop charging now (schedule now+10h / 5 min / state 1)
 *   GET /start                        -> resume charging (schedule state 0)
 *   GET /guard?thr=N&reset=1          -> run one charge-guard pass
 *   GET /chginfo                      -> dump all charging getters
 *   GET /soc                          -> SoC / range line
 *
 * Auth: token=hermes123 as query parameter or X-Token header.
 */
public class HttpApi {
  public static final int PORT = 8088;
  private static final String TOKEN = "hermes123";
  private static volatile boolean started = false;

  public static void start(final Context ctx) {
    if (started) return;
    started = true;
    final Context app = ctx.getApplicationContext();
    Thread t = new Thread(() -> {
      try (ServerSocket ss = new ServerSocket(PORT, 16, InetAddress.getByName("0.0.0.0"))) {
        MirrorApi.file(app, "http api listening " + PORT);
        while (true) {
          Socket s = ss.accept();
          try { handle(app, s); } catch (Throwable ignored) { }
          try { s.close(); } catch (Throwable ignored) { }
        }
      } catch (Throwable e) {
        MirrorApi.file(app, "http api ERR " + MirrorApi.root(e));
        started = false;
      }
    }, "hermes-http");
    t.setDaemon(true);
    t.start();
  }

  private static void handle(Context ctx, Socket s) throws Exception {
    BufferedReader in = new BufferedReader(new InputStreamReader(s.getInputStream(), "UTF-8"));
    String line = in.readLine();
    if (line == null) return;
    String token = null;
    while (true) {
      String h = in.readLine();
      if (h == null || h.isEmpty()) break;
      if (h.toLowerCase().startsWith("x-token:")) token = h.substring(8).trim();
    }
    String[] p = line.split(" ");
    if (p.length < 2) return;
    String path = p[1];
    String query = "";
    int q = path.indexOf('?');
    if (q >= 0) { query = path.substring(q + 1); path = path.substring(0, q); }
    if (token == null) token = param(query, "token");

    JSONObject out = new JSONObject();
    try {
      if (!TOKEN.equals(token)) {
        send(s, 401, new JSONObject().put("ok", false).put("error", "token"));
        return;
      }
      out.put("ok", true);
      if (path.equals("/status")) {
        out.put("status", status(ctx));
      } else if (path.equals("/aclimit")) {
        out.put("result", MirrorApi.acLimit(ctx, (int) num(param(query, "value"), -1)));
      } else if (path.equals("/limit")) {
        int thr = clamp((int) num(param(query, "thr"), -1), 10, 100);
        ctx.getSharedPreferences("mirror", Context.MODE_PRIVATE).edit()
            .putInt("cg_thr", thr).putLong("cg_last", 0L).apply();
        out.put("thr", thr);
        out.put("status", status(ctx));
      } else if (path.equals("/limit/on")) {
        boolean on = "1".equals(param(query, "val")) || "true".equalsIgnoreCase(param(query, "val"));
        ctx.getSharedPreferences("mirror", Context.MODE_PRIVATE).edit().putBoolean("cg_on", on).apply();
        out.put("status", status(ctx));
      } else if (path.equals("/stop") || path.equals("/start")) {
        boolean stop = path.equals("/stop");
        String args = scheduleArgs(stop ? 1 : 0);
        out.put("args", args);
        if (stop) {
            out.put("result", MirrorApi.plan(ctx, args));
        } else {
            out.put("mode", MirrorApi.chargeMode(ctx, 1));
            out.put("result", MirrorApi.plan(ctx, args));
        }
      } else if (path.equals("/guard")) {
        SharedPreferences sp = ctx.getSharedPreferences("mirror", Context.MODE_PRIVATE);
        android.content.SharedPreferences.Editor ed = sp.edit();
        if (param(query, "thr") != null) ed.putInt("cg_thr", clamp((int) num(param(query, "thr"), 60), 10, 100));
        if ("1".equals(param(query, "reset")) || "true".equalsIgnoreCase(param(query, "reset"))) ed.putLong("cg_last", 0L);
        ed.apply();
        out.put("result", String.valueOf(MirrorApi.chargeGuard(ctx)));
      } else if (path.equals("/chginfo")) {
        out.put("result", MirrorApi.chgInfo(ctx));
      } else if (path.equals("/soc")) {
        out.put("result", MirrorApi.socInfo(ctx));
      } else {
        send(s, 404, new JSONObject().put("ok", false).put("error", "unknown path"));
        return;
      }
    } catch (Throwable t) {
      out = new JSONObject();
      try { out.put("ok", false).put("error", MirrorApi.root(t)); } catch (Throwable ignored) { }
    }
    send(s, 200, out);
  }

  /** start = now+10h, end = start+5min, state 1 (stop outside window) / 0 (resume). */
  private static String scheduleArgs(int state) {
    Calendar c = Calendar.getInstance();
    c.add(Calendar.HOUR_OF_DAY, 10);
    String start = c.get(Calendar.YEAR) + "," + (c.get(Calendar.MONTH) + 1) + "," + c.get(Calendar.DAY_OF_MONTH)
        + "," + c.get(Calendar.HOUR_OF_DAY) + "," + c.get(Calendar.MINUTE);
    c.add(Calendar.MINUTE, 5);
    String end = c.get(Calendar.YEAR) + "," + (c.get(Calendar.MONTH) + 1) + "," + c.get(Calendar.DAY_OF_MONTH)
        + "," + c.get(Calendar.HOUR_OF_DAY) + "," + c.get(Calendar.MINUTE);
    return start + "|" + end + "|" + state;
  }

  private static JSONObject status(Context ctx) {
    JSONObject o = new JSONObject();
    try {
      Class<?> sc = Class.forName("android.hardware.bydauto.statistic.BYDAutoStatisticDevice");
      Object sdev = sc.getMethod("getInstance", Context.class).invoke(null, ctx.getApplicationContext());
      o.put("soc", read(sdev, "getElecPercentageValue", -1));
      o.put("range", read(sdev, "getElecDrivingRangeValue", -1));
    } catch (Throwable t) { try { o.put("socErr", MirrorApi.root(t)); } catch (Throwable ignored) { } }
    try {
      Class<?> cc = Class.forName("android.hardware.bydauto.charging.BYDAutoChargingDevice");
      Object cdev = cc.getMethod("getInstance", Context.class).invoke(null, ctx.getApplicationContext());
      double power = read(cdev, "getChargingPower", -1);
      int gun = (int) read(cdev, "getChargingGunState", -1);
      o.put("power", power);
      o.put("gun", gun);
      o.put("charger", (int) read(cdev, "getChargerState", -1));
      o.put("acLimit", (int) read(cdev, "getACChargingLimit", -1));
      o.put("charging", gun == 1 && power > 0);
    } catch (Throwable t) { try { o.put("chgErr", MirrorApi.root(t)); } catch (Throwable ignored) { } }
    SharedPreferences sp = ctx.getSharedPreferences("mirror", Context.MODE_PRIVATE);
    try {
      o.put("chargeLimit", sp.getInt("cg_thr", 60));
      o.put("chargeLimitOn", sp.getBoolean("cg_on", true));
      o.put("acLimitLabel", acLabel(o.optInt("acLimit", -1)));
      int socv = o.optInt("soc", -1);
      double pwv = o.optDouble("power", -1);
      int limv = o.optBoolean("chargeLimitOn", true) ? o.optInt("chargeLimit", 60) : 100;
      if (o.optBoolean("charging", false) && socv >= 0 && pwv > 0.2) {
        if (socv >= limv) {
          o.put("eta", "at limit " + limv + "%");
        } else {
          double hrs = (limv - socv) * 82.56 / 100.0 / pwv;
          o.put("eta", String.format(java.util.Locale.US, "%dh %02dm to %d%%", (int) hrs, Math.round((hrs % 1) * 60), limv));
        }
      } else {
        o.put("eta", "--");
      }
      o.put("ts", System.currentTimeMillis());
    } catch (Throwable ignored) { }
    addHv(ctx, o);
    return o;
  }

  /** HV pack voltage comes from the KA2 (CAN 0x345 -> its /hv endpoint). -1 when unreachable. */
  private static void addHv(Context ctx, JSONObject o) {
    int loc = MirrorApi.hvLocal();
    if (loc > 0) {
      try { o.put("hv", loc); o.put("hvSrc", "local"); return; } catch (Throwable ignored) { }
    }
    try {
      String url = ctx.getSharedPreferences("mirror", Context.MODE_PRIVATE)
          .getString("hv_url", "http://100.121.248.8:8089/hv");
      HttpURLConnection c = (HttpURLConnection) new URL(url).openConnection();
      c.setConnectTimeout(600);
      c.setReadTimeout(600);
      if (c.getResponseCode() == 200) {
        BufferedReader r = new BufferedReader(new InputStreamReader(c.getInputStream(), "UTF-8"));
        String l = r.readLine();
        r.close();
        JSONObject j = new JSONObject(l == null ? "{}" : l);
        o.put("hv", j.isNull("v") ? -1 : j.optDouble("v", -1));
        o.put("hvSrc", "box");
        o.put("hvAge", j.isNull("age") ? -1 : j.optDouble("age", -1));
      } else {
        o.put("hv", -1);
      }
    } catch (Throwable t) {
      try { o.put("hv", -1); } catch (Throwable ignored) { }
    }
  }

  private static String acLabel(int v) {
    switch (v) {
      case 1: return "6A";
      case 2: return "8A";
      case 3: return "10A";
      case 4: return "16A";
      case 5: return "MAX";
      default: return "?";
    }
  }

  private static double read(Object dev, String method, double dflt) {
    try {
      Object v = dev.getClass().getMethod(method).invoke(dev);
      return Double.parseDouble(String.valueOf(v));
    } catch (Throwable t) {
      return dflt;
    }
  }

  private static String param(String query, String name) {
    if (query == null) return null;
    for (String kv : query.split("&")) {
      int i = kv.indexOf('=');
      if (i > 0 && kv.substring(0, i).equals(name)) {
        try { return URLDecoder.decode(kv.substring(i + 1), "UTF-8"); } catch (Throwable t) { return kv.substring(i + 1); }
      }
    }
    return null;
  }

  private static double num(String s, double dflt) {
    try { return Double.parseDouble(s); } catch (Throwable t) { return dflt; }
  }

  private static int clamp(int v, int lo, int hi) {
    return Math.max(lo, Math.min(hi, v));
  }

  private static void send(Socket s, int code, JSONObject body) throws Exception {
    byte[] b = body.toString().getBytes("UTF-8");
    OutputStream os = s.getOutputStream();
    String head = "HTTP/1.1 " + code + (code == 200 ? " OK" : " ERR") + "\r\n"
        + "Content-Type: application/json; charset=utf-8\r\n"
        + "Content-Length: " + b.length + "\r\n"
        + "Connection: close\r\n\r\n";
    os.write(head.getBytes("UTF-8"));
    os.write(b);
    os.flush();
  }
}
