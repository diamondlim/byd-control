package com.hermes.mirrorauto;

import android.content.Context;

import java.io.BufferedReader;
import java.io.File;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;

/** Cloudflare quick tunnel via PRoot (bind resolv.conf + CA bundle), with a public ntfy bulletin for the pairing code. */
public final class Tunnel {
    public static volatile String url = "";
    public static volatile String log = "";
    public static volatile boolean running = false;
    private static Process proc;
    private static Thread beat;

    private Tunnel() { }

    public static String topic(Context ctx) {
        android.content.SharedPreferences sp = ctx.getSharedPreferences("mirror", Context.MODE_PRIVATE);
        String c = sp.getString("link_code", "");
        if (c == null || c.length() < 6) {
            StringBuilder sb = new StringBuilder();
            java.util.Random r = new java.util.Random();
            for (int i = 0; i < 10; i++) sb.append("0123456789abcdef".charAt(r.nextInt(16)));
            c = sb.toString();
            sp.edit().putString("link_code", c).apply();
        }
        return c;
    }

    public static String newCode(Context ctx) {
        StringBuilder sb = new StringBuilder();
        java.util.Random r = new java.util.Random();
        for (int i = 0; i < 10; i++) sb.append("0123456789abcdef".charAt(r.nextInt(16)));
        String c = sb.toString();
        ctx.getSharedPreferences("mirror", Context.MODE_PRIVATE).edit().putString("link_code", c).apply();
        return c;
    }

    private static void asset(Context ctx, String name, File out) throws Exception {
        InputStream in = ctx.getAssets().open(name);
        FileOutputStream fo = new FileOutputStream(out);
        byte[] b = new byte[1 << 16];
        int n;
        while ((n = in.read(b)) > 0) fo.write(b, 0, n);
        fo.close();
        in.close();
    }

    public static synchronized void start(Context ctx) {
        if (running) return;
        running = true;
        url = "";
        log = "starting...";
        final Context app = ctx.getApplicationContext();
        new Thread(() -> runProc(app), "cf-tunnel").start();
    }

    public static synchronized void stop() {
        running = false;
        try { if (proc != null) proc.destroy(); } catch (Throwable ignored) { }
        proc = null;
        url = "";
        log = "stopped";
    }

    private static void publish(Context ctx, String u) {
        try {
            String code = topic(ctx);
            MirrorApi.file(ctx, "TUNNEL code=" + code);
            String token = ctx.getSharedPreferences("mirror", Context.MODE_PRIVATE).getString("token", "hermes123");
            String body = "{\"url\":\"" + u + "\",\"token\":\"" + token + "\",\"ts\":" + System.currentTimeMillis() + "}";
            HttpURLConnection c = (HttpURLConnection) new URL("https://ntfy.sh/" + code).openConnection();
            c.setRequestMethod("POST");
            c.setDoOutput(true);
            c.setConnectTimeout(10000);
            c.setReadTimeout(10000);
            OutputStream os = c.getOutputStream();
            os.write(body.getBytes("UTF-8"));
            os.close();
            c.getResponseCode();
            c.disconnect();
        } catch (Throwable t) {
            log = "publish err " + t;
        }
    }

    private static void runProc(Context ctx) {
        try {
            File d = new File(ctx.getFilesDir(), "cf");
            if (!d.exists()) d.mkdirs();
            File bin = new File(d, "cloudflared");
            File pr = new File(d, "pr/proot");
            File ld = new File(d, "pr/loader");
            File rc = new File(d, "resolv.conf");
            File ca = new File(d, "cacerts.pem");
            File prd = new File(d, "pr");
            if (!prd.exists()) prd.mkdirs();
            File lib = new File(d, "lib");
            if (!lib.exists()) lib.mkdirs();
            File tl = new File(lib, "libtalloc.so.2");
            File sh = new File(lib, "libandroid-shmem.so");
            if (!bin.exists() || bin.length() < 1000000) asset(ctx, "cloudflared", bin);
            if (!pr.exists() || pr.length() < 1000) asset(ctx, "proot.bin", pr);
            if (!ld.exists() || ld.length() < 1000) asset(ctx, "loader.bin", ld);
            if (!tl.exists()) asset(ctx, "libtalloc.so.2", tl);
            if (!sh.exists()) asset(ctx, "libandroid-shmem.so", sh);
            if (!rc.exists()) asset(ctx, "resolv.conf", rc);
            if (!ca.exists()) asset(ctx, "cacerts.pem", ca);
            MirrorApi.file(ctx, "TUNNEL files pr=" + pr.exists() + "/" + pr.length() + " ld=" + ld.exists()
                    + " lib=" + tl.exists() + " bin=" + bin.exists() + "/" + bin.length());
            pr.setExecutable(true);
            ld.setExecutable(true);
            bin.setExecutable(true);
            File tmp = new File(d, "tmp");
            if (!tmp.exists()) tmp.mkdirs();
            ProcessBuilder pb = new ProcessBuilder(pr.getAbsolutePath(),
                    "-b", rc.getAbsolutePath() + ":/etc/resolv.conf",
                    bin.getAbsolutePath(), "tunnel", "--url", "http://127.0.0.1:8088", "--no-autoupdate");
            pb.environment().put("PROOT_TMP_DIR", tmp.getAbsolutePath());
            pb.environment().put("PROOT_LOADER", ld.getAbsolutePath());
            pb.environment().put("SSL_CERT_FILE", ca.getAbsolutePath());
            pb.redirectErrorStream(true);
            MirrorApi.file(ctx, "TUNNEL exec can=" + pr.canExecute() + " " + pr.getAbsolutePath());
            proc = pb.start();
            startBeat(ctx);
            BufferedReader r = new BufferedReader(new InputStreamReader(proc.getInputStream()));
            String l;
            StringBuilder tail = new StringBuilder();
            int lines = 0;
            while ((l = r.readLine()) != null) {
                tail.append(l).append('\n');
                if (tail.length() > 1200) tail.delete(0, tail.length() - 1200);
                int i = l.indexOf("https://");
                if (lines++ < 25 || l.contains("trycloudflare")) MirrorApi.file(ctx, "TUNNEL " + l);
                if (i >= 0 && l.contains(".trycloudflare.com") && !l.contains("api.")) {
                    String u = l.substring(i).trim();
                    int sp = u.indexOf(' ');
                    if (sp > 0) u = u.substring(0, sp);
                    if (!u.equals(url)) {
                        url = u;
                        log = "tunnel up";
                        publish(ctx, url);
                    }
                }
            }
            if (running) log = "cloudflared exited\n" + tail;
        } catch (Throwable t) {
            log = "ERR " + t;
            MirrorApi.file(ctx, "TUNNEL EXC " + t);
        }
    }

    private static void startBeat(Context ctx) {
        if (beat != null && beat.isAlive()) return;
        beat = new Thread(() -> {
            while (running) {
                try { Thread.sleep(120000); } catch (Exception e) { return; }
                if (running && !url.isEmpty()) publish(ctx, url);
            }
        }, "cf-beat");
        beat.start();
    }
}
