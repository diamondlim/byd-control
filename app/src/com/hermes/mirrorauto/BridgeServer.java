package com.hermes.mirrorauto;

import android.content.Context;
import org.json.JSONArray;
import org.json.JSONObject;

import java.io.BufferedReader;
import java.io.BufferedWriter;
import java.io.InputStreamReader;
import java.io.OutputStreamWriter;
import java.lang.reflect.Method;
import java.net.InetAddress;
import java.net.ServerSocket;
import java.net.Socket;

/**
 * Serves the EasyHome/DiKey vehicle-bridge protocol (JSON lines, protocolVersion 5) on loopback,
 * backed by BYDAutoDeviceManager, which only works from a real app context.
 */
public class BridgeServer {
    public static final int PORT = 39880;
    private static final String TOKEN = "hermes123";
    private static volatile boolean started = false;
    private static Object mgr;
    private static Method getInt, setInt;
    private static Method getIntArray, setIntArray;

    public static void start(Context ctx) {
        if (started) return;
        started = true;
        final Context app = ctx.getApplicationContext();
        init(app);
        Thread t = new Thread(() -> {
            try (ServerSocket ss = new ServerSocket(PORT, 8, InetAddress.getByName("127.0.0.1"))) {
                MirrorApi.file(app, "bridge listening " + PORT);
                while (true) {
                    Socket s = ss.accept();
                    try { handle(app, s); } catch (Throwable ignored) { }
                    try { s.close(); } catch (Throwable ignored) { }
                }
            } catch (Throwable e) {
                MirrorApi.file(app, "bridge ERR " + MirrorApi.root(e));
                started = false;
            }
        }, "hermes-bridge");
        t.setDaemon(true);
        t.start();
    }

    private static void init(Context ctx) {
        if (mgr != null) return;
        try {
            Class<?> c = Class.forName("android.hardware.bydauto.BYDAutoDeviceManager");
            mgr = c.getMethod("getInstance", Context.class).invoke(null, ctx);
            getInt = c.getMethod("getInt", int.class, int.class);
            setInt = c.getMethod("setInt", int.class, int.class, int.class);
            getIntArray = c.getMethod("getIntArray", int.class, int[].class);
            setIntArray = c.getMethod("setIntArray", int.class, int[].class, int[].class);
            MirrorApi.file(ctx, "bridge manager ready");
        } catch (Throwable t) {
            MirrorApi.file(ctx, "bridge manager ERR " + MirrorApi.root(t));
        }
    }

    private static void handle(Context ctx, Socket s) throws Exception {
        BufferedReader in = new BufferedReader(new InputStreamReader(s.getInputStream(), "UTF-8"));
        BufferedWriter out = new BufferedWriter(new OutputStreamWriter(s.getOutputStream(), "UTF-8"));
        String line;
        while ((line = in.readLine()) != null) {
            JSONObject resp = new JSONObject();
            resp.put("protocolVersion", 5);
            try {
                JSONObject req = new JSONObject(line.trim());
                if (!TOKEN.equals(req.optString("token", ""))) {
                    resp.put("success", false);
                    resp.put("message", "token mismatch");
                } else {
                    String cmd = req.optString("command", "");
                    if ("PING".equals(cmd)) {
                        resp.put("success", true);
                        resp.put("message", mgr == null ? "bridge up, manager missing" : "bridge up");
                    } else if ("GET_INT".equals(cmd)) {
                        int v = (int) getInt.invoke(mgr, req.getInt("device"), req.getInt("feature"));
                        resp.put("success", true);
                        resp.put("value", v);
                    } else if ("SET_INT".equals(cmd)) {
                        int rc = (int) setInt.invoke(mgr, req.getInt("device"), req.getInt("feature"), req.getInt("value"));
                        resp.put("success", rc == 0);
                        resp.put("value", rc);
                    } else if ("GET_INT_ARRAY".equals(cmd)) {
                        int[] f = toArray(req.getJSONArray("features"));
                        int[] v = (int[]) getIntArray.invoke(mgr, req.getInt("device"), f);
                        resp.put("success", true);
                        resp.put("values", toJson(v));
                    } else if ("SET_INT_ARRAY".equals(cmd)) {
                        int[] f = toArray(req.getJSONArray("features"));
                        int[] v = toArray(req.getJSONArray("values"));
                        int rc = (int) setIntArray.invoke(mgr, req.getInt("device"), f, v);
                        resp.put("success", rc == 0);
                        resp.put("value", rc);
                    } else {
                        resp.put("success", true);
                        resp.put("message", "acked");
                    }
                    MirrorApi.file(ctx, "bridge cmd " + cmd + " -> " + resp);
                }
            } catch (Throwable t) {
                resp.put("success", false);
                resp.put("message", String.valueOf(t.getMessage() == null ? t : t.getMessage()));
            }
            out.write(resp.toString());
            out.write("\n");
            out.flush();
        }
    }

    private static int[] toArray(JSONArray a) throws Exception {
        int[] r = new int[a.length()];
        for (int i = 0; i < r.length; i++) r[i] = a.getInt(i);
        return r;
    }

    private static JSONArray toJson(int[] v) {
        JSONArray a = new JSONArray();
        for (int x : v) a.put(x);
        return a;
    }
}
