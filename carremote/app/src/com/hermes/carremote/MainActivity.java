package com.hermes.carremote;

import android.app.Activity;
import android.content.SharedPreferences;
import android.graphics.Color;
import android.graphics.drawable.GradientDrawable;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.text.InputType;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.ViewGroup;
import android.widget.Button;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.SeekBar;
import android.widget.TextView;

import org.json.JSONObject;

import java.io.BufferedReader;
import java.io.InputStreamReader;
import java.net.HttpURLConnection;
import java.net.URL;

/** Phone-side remote for the head-unit HTTP API (BYD Control, port 8088). */
public class MainActivity extends Activity {
  interface Cb { void done(boolean ok, String text); }

  private static final int BG = 0xFF0B1118, CARD = 0xFF16181C, STROKE = 0xFF2C2A22;
  private static final int TXT = 0xFFE6EDF5, MUTED = 0xFF9AA3AD;
  private static final int BTN = 0xFF1F2228, GREEN = 0xFF3DDC84, RED = 0xFFFF6B6B;
  private static int ACC = 0xFFE8D3A9;

  private EditText host, port, token, linkCode;
  private SeekBar limitSeek;
  private TextView limitVal;
  private LinearLayout settingsRow;
  private TextView socBig, socSub, chipCharge, chipEta, chipLimit, chipAc, chipHv, result;
  private final Handler ui = new Handler(Looper.getMainLooper());
  private SharedPreferences sp;
  private boolean relinking = false;
  private android.net.Uri scanUri;
  private static final int REQ_SCAN = 41;

  @Override
  protected void onCreate(Bundle b) {
    super.onCreate(b);
    sp = getSharedPreferences("carremote", MODE_PRIVATE);
    ACC = Color.parseColor("#" + sp.getString("accent", "E8D3A9"));
    if (getIntent() != null && getIntent().getStringExtra("host") != null) {
      sp.edit().putString("host", getIntent().getStringExtra("host")).apply();
    }

    ScrollView sv = new ScrollView(this);
    android.graphics.drawable.Drawable bgImg = getResources().getDrawable(R.drawable.bg);
    android.graphics.drawable.LayerDrawable layers = new android.graphics.drawable.LayerDrawable(
        new android.graphics.drawable.Drawable[] { bgImg, new android.graphics.drawable.ColorDrawable(0xC80B1118) });
    sv.setBackground(layers);
    LinearLayout root = new LinearLayout(this);
    root.setOrientation(LinearLayout.VERTICAL);
    root.setPadding(dp(18), dp(24), dp(18), dp(32));
    sv.addView(root, new ViewGroup.LayoutParams(-1, -2));
    setContentView(sv);

    // header
    LinearLayout head = new LinearLayout(this);
    head.setOrientation(LinearLayout.HORIZONTAL);
    head.setGravity(Gravity.CENTER_VERTICAL);
    TextView title = text("CarRemote", 26, TXT);
    title.setTypeface(null, android.graphics.Typeface.BOLD);
    head.addView(title, new LinearLayout.LayoutParams(0, -2, 1f));
    TextView gear = text("⚙", 22, ACC);
    gear.setPadding(dp(12), dp(4), dp(4), dp(4));
    head.addView(gear);
    root.addView(head);
    root.addView(text("BYD Control · remote", 12, MUTED));

    // settings (hidden by default)
    settingsRow = new LinearLayout(this);
    settingsRow.setOrientation(LinearLayout.VERTICAL);
    settingsRow.setVisibility(android.view.View.GONE);
    settingsRow.setPadding(0, dp(10), 0, 0);
    settingsRow.addView(label("Head-unit IP"));
    host = field(sp.getString("host", "100.98.155.52"), false);
    settingsRow.addView(host);
    LinearLayout r1 = new LinearLayout(this);
    r1.setOrientation(LinearLayout.HORIZONTAL);
    LinearLayout c1 = new LinearLayout(this); c1.setOrientation(LinearLayout.VERTICAL);
    c1.setLayoutParams(new LinearLayout.LayoutParams(0, -2, 1f));
    c1.addView(label("Port"));
    port = field(sp.getString("port", "8088"), true);
    c1.addView(port);
    LinearLayout c2 = new LinearLayout(this); c2.setOrientation(LinearLayout.VERTICAL);
    c2.setLayoutParams(new LinearLayout.LayoutParams(0, -2, 1f));
    c2.addView(label("Token"));
    token = field(sp.getString("token", "hermes123"), false);
    c2.addView(token);
    r1.addView(c1); r1.addView(c2);
    settingsRow.addView(r1);
    settingsRow.addView(label("Link code (from the car's Link tab)"));
    LinearLayout lr = new LinearLayout(this);
    lr.setOrientation(LinearLayout.HORIZONTAL);
    linkCode = field(sp.getString("code", ""), false);
    lr.addView(linkCode, new LinearLayout.LayoutParams(0, -2, 1f));
    lr.addView(button("Link", ACC, 0xFF15120C, () -> { sp.edit().putString("code", linkCode.getText().toString().trim()).apply(); lookupCode(); }),
        new LinearLayout.LayoutParams(dp(90), -2));
    lr.addView(button("Scan", BTN, TXT, () -> scanQr()), new LinearLayout.LayoutParams(dp(90), -2));
    settingsRow.addView(lr);

    settingsRow.addView(label("Accent colour"));
    LinearLayout ar = new LinearLayout(this);
    ar.setOrientation(LinearLayout.HORIZONTAL);
    String[] acols = {"E8D3A9", "6FD3C0", "5FB4FF", "3DDC84", "FF6B6B", "B58CFF"};
    for (String hex : acols) {
      android.view.View dot = new android.view.View(this);
      GradientDrawable d = new GradientDrawable();
      d.setShape(GradientDrawable.OVAL);
      d.setColor(Color.parseColor("#" + hex));
      dot.setBackground(d);
      LinearLayout.LayoutParams dl = new LinearLayout.LayoutParams(0, dp(34), 1f);
      dl.setMargins(dp(4), dp(6), dp(4), dp(6));
      dot.setOnClickListener(v -> {
        sp.edit().putString("accent", hex).apply();
        recreate();
      });
      ar.addView(dot, dl);
    }
    settingsRow.addView(ar);
    settingsRow.addView(button("Refresh", ACC, 0xFF15120C, () -> status_in_background()));
    root.addView(settingsRow);

    gear.setOnClickListener(v -> settingsRow.setVisibility(
        settingsRow.getVisibility() == android.view.View.GONE ? android.view.View.VISIBLE : android.view.View.GONE));

    // SoC hero card
    LinearLayout hero = card();
    socBig = text("SoC --%", 40, TXT);
    socBig.setTypeface(null, android.graphics.Typeface.BOLD);
    hero.addView(socBig);
    socSub = text("range -- km", 15, MUTED);
    hero.addView(socSub);
    root.addView(hero, lp());

    // status chips card
    LinearLayout st = card();
    chipCharge = row(st, "Charging");
    chipEta = row(st, "ETA");
    chipLimit = row(st, "Charge limit");
    chipAc = row(st, "AC current");
    chipHv = row(st, "HV pack");
    root.addView(st, lp());

    // charging controls
    LinearLayout ch = card();
    ch.addView(sectionTitle("CHARGING"));
    LinearLayout rS = new LinearLayout(this);
    rS.setOrientation(LinearLayout.HORIZONTAL);
    rS.addView(button("Stop", RED, 0xFF1A0D0D, () -> act("/stop")), new LinearLayout.LayoutParams(0, dp(54), 1f));
    rS.addView(button("Start", GREEN, 0xFF0C1A12, () -> act("/start")), new LinearLayout.LayoutParams(0, dp(54), 1f));
    ch.addView(rS);
    root.addView(ch, lp());

    // AC current
    LinearLayout ac = card();
    ac.addView(sectionTitle("AC CHARGING CURRENT"));
    LinearLayout rA = new LinearLayout(this);
    rA.setOrientation(LinearLayout.HORIZONTAL);
    String[] labels = {"6A", "8A", "10A", "16A", "MAX"};
    for (int i = 0; i < 5; i++) {
      final int v = i + 1;
      Button ab = button(labels[i], BTN, TXT, () -> act("/aclimit?value=" + v));
      ab.setTextSize(12f);
      rA.addView(ab, new LinearLayout.LayoutParams(0, dp(48), 1f));
    }
    ac.addView(rA);
    root.addView(ac, lp());

    // charge limit
    LinearLayout lim = card();
    lim.addView(sectionTitle("STOP CHARGING AT SoC %"));
    LinearLayout rL = new LinearLayout(this);
    rL.setOrientation(LinearLayout.HORIZONTAL);
    limitSeek = new SeekBar(this);
    limitSeek.setMax(60);
    limitSeek.setProgress(20);
    limitVal = text("60%", 14, TXT);
    limitVal.setPadding(dp(6), 0, dp(4), 0);
    rL.addView(limitSeek, new LinearLayout.LayoutParams(0, dp(48), 1f));
    rL.addView(limitVal);
    limitSeek.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
      public void onProgressChanged(SeekBar sb, int prog, boolean fromUser) { limitVal.setText((40 + prog) + "%"); }
      public void onStartTrackingTouch(SeekBar sb) { }
      public void onStopTrackingTouch(SeekBar sb) { }
    });
    rL.addView(button("Set", ACC, 0xFF15120C, () -> act("/limit?thr=" + (40 + limitSeek.getProgress()))),
        new LinearLayout.LayoutParams(0, dp(48), 1f));
    lim.addView(rL);
    LinearLayout rO = new LinearLayout(this);
    rO.setOrientation(LinearLayout.HORIZONTAL);
    rO.addView(button("Limit ON", BTN, GREEN, () -> act("/limit/on?val=1")), new LinearLayout.LayoutParams(0, dp(48), 1f));
    rO.addView(button("Limit OFF", BTN, RED, () -> act("/limit/on?val=0")), new LinearLayout.LayoutParams(0, dp(48), 1f));
    lim.addView(rO);
    lim.addView(button("Run guard now", BTN, ACC, () -> act("/guard")),
        new LinearLayout.LayoutParams(-1, dp(48)));
    root.addView(lim, lp());

    result = text("", 12, MUTED);
    result.setPadding(dp(4), dp(12), dp(4), 0);
    root.addView(result);

    status_in_background();
  }

  // ---- UI helpers ----
  private int dp(int v) { return (int) (v * getResources().getDisplayMetrics().density + 0.5f); }

  private TextView text(String s, float size, int color) {
    TextView t = new TextView(this);
    t.setText(s);
    t.setTextSize(TypedValue.COMPLEX_UNIT_SP, size);
    t.setTextColor(color);
    return t;
  }

  private TextView label(String s) {
    TextView t = text(s, 11, MUTED);
    t.setPadding(0, dp(8), 0, dp(3));
    return t;
  }

  private TextView sectionTitle(String s) {
    TextView t = text(s, 11, ACC);
    t.setLetterSpacing(0.08f);
    t.setPadding(0, 0, 0, dp(8));
    return t;
  }

  private EditText field(String v, boolean number) {
    EditText e = new EditText(this);
    e.setText(v);
    e.setTextSize(15f);
    e.setSingleLine(true);
    e.setTextColor(TXT);
    e.setBackground(round(0xFF101317, 0xFF2A2E35, 12, 0));
    e.setPadding(dp(10), dp(8), dp(10), dp(8));
    if (number) e.setInputType(InputType.TYPE_CLASS_NUMBER);
    return e;
  }

  private GradientDrawable round(int fill, int stroke, int radius, int strokeW) {
    GradientDrawable g = new GradientDrawable();
    g.setColor(fill);
    g.setCornerRadius(dp(radius));
    if (strokeW > 0) g.setStroke(dp(strokeW), stroke);
    return g;
  }

  private LinearLayout card() {
    LinearLayout c = new LinearLayout(this);
    c.setOrientation(LinearLayout.VERTICAL);
    c.setBackground(round(CARD, STROKE, 16, 1));
    c.setPadding(dp(14), dp(12), dp(14), dp(12));
    return c;
  }

  private LinearLayout.LayoutParams lp() {
    LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(-1, -2);
    p.setMargins(0, dp(10), 0, 0);
    return p;
  }

  private TextView row(LinearLayout card, String name) {
    LinearLayout r = new LinearLayout(this);
    r.setOrientation(LinearLayout.HORIZONTAL);
    r.setPadding(0, dp(5), 0, dp(5));
    r.addView(text(name, 13, MUTED), new LinearLayout.LayoutParams(0, -2, 1f));
    TextView v = text("--", 14, TXT);
    r.addView(v);
    card.addView(r);
    return v;
  }

  private Button button(String s, int fill, int fg, Runnable r) {
    Button b = new Button(this);
    b.setText(s);
    b.setTextSize(14f);
    b.setTextColor(fg);
    b.setAllCaps(false);
    b.setBackground(round(fill, 0, 12, 0));
    b.setOnClickListener(v -> r.run());
    return b;
  }

  private void lookupCode() {
    final String code = linkCode.getText().toString().trim();
    if (code.isEmpty()) { status_in_background(); return; }
    new Thread(() -> {
      try {
        HttpURLConnection c = (HttpURLConnection) new URL("https://ntfy.sh/" + code + "/json?poll=1").openConnection();
        c.setConnectTimeout(8000);
        c.setReadTimeout(8000);
        BufferedReader r = new BufferedReader(new InputStreamReader(c.getInputStream(), "UTF-8"));
        String last = null, l;
        while ((l = r.readLine()) != null) last = l;
        r.close();
        if (last == null) { ui.post(() -> result.setText("no bulletin for " + code)); return; }
        JSONObject o = new JSONObject(last);
        JSONObject m = new JSONObject(o.optString("message", "{}"));
        final String u = m.optString("url", ""), tk = m.optString("token", "");
        ui.post(() -> {
          if (!u.isEmpty()) {
            host.setText(u.replace("https://", "").replace("http://", ""));
            sp.edit().putString("host", host.getText().toString()).apply();
          }
          if (!tk.isEmpty()) { token.setText(tk); sp.edit().putString("token", tk).apply(); }
          relinking = false;
          status_in_background();
        });
      } catch (Throwable t) {
        ui.post(() -> result.setText("lookup err " + t));
      }
    }, "lookup").start();
  }

  private void scanQr() {
    try {
      android.content.ContentValues cv = new android.content.ContentValues();
      cv.put(android.provider.MediaStore.Images.Media.TITLE, "carremote_scan");
      cv.put(android.provider.MediaStore.Images.Media.MIME_TYPE, "image/jpeg");
      scanUri = getContentResolver().insert(android.provider.MediaStore.Images.Media.EXTERNAL_CONTENT_URI, cv);
      android.content.Intent i = new android.content.Intent(android.provider.MediaStore.ACTION_IMAGE_CAPTURE);
      i.putExtra(android.provider.MediaStore.EXTRA_OUTPUT, scanUri);
      startActivityForResult(i, REQ_SCAN);
    } catch (Throwable t) {
      result.setText("scan err " + t);
    }
  }

  @Override
  protected void onActivityResult(int req, int res, android.content.Intent data) {
    super.onActivityResult(req, res, data);
    if (req != REQ_SCAN || res != RESULT_OK || scanUri == null) return;
    try {
      android.graphics.Bitmap bm = android.graphics.BitmapFactory.decodeStream(
          getContentResolver().openInputStream(scanUri));
      if (bm == null) { result.setText("scan: no image"); return; }
      int w = bm.getWidth(), h = bm.getHeight();
      int[] px = new int[w * h];
      bm.getPixels(px, 0, w, 0, 0, w, h);
      com.google.zxing.BinaryBitmap bb = new com.google.zxing.BinaryBitmap(
          new com.google.zxing.common.HybridBinarizer(new com.google.zxing.RGBLuminanceSource(w, h, px)));
      String txt = new com.google.zxing.MultiFormatReader().decode(bb).getText();
      int ci = txt.indexOf("code=");
      String code = ci >= 0 ? txt.substring(ci + 5) : txt.trim();
      int amp = code.indexOf('&');
      if (amp > 0) code = code.substring(0, amp);
      linkCode.setText(code);
      sp.edit().putString("code", code).apply();
      result.setText("scanned: " + txt);
      lookupCode();
    } catch (Throwable t) {
      result.setText("no QR found: " + t);
    }
  }

  // ---- networking ----
  private void status_in_background() {
    get("/status", (ok, body) -> {
      if (!ok) {
        String code = sp.getString("code", "");
        if (!code.isEmpty() && !relinking) {
          relinking = true;
          result.setText("link lost — re-resolving…");
          lookupCode();
        } else {
          result.setText("error: " + body);
        }
        return;
      }
      relinking = false;
      try {
        JSONObject st = new JSONObject(body).getJSONObject("status");
        int soc = st.optInt("soc", -1);
        socBig.setText("SoC " + soc + "%");
        socSub.setText("range " + st.optInt("range", -1) + " km");
        boolean charging = st.optBoolean("charging", false);
        double pw = st.optDouble("power", 0);
        chipCharge.setText(charging ? String.format(java.util.Locale.US, "%.1f kW", pw) : "not charging");
        chipCharge.setTextColor(charging ? GREEN : MUTED);
        chipEta.setText(st.optString("eta", "--"));
        chipLimit.setText(st.optInt("chargeLimit", -1) + "% " + (st.optBoolean("chargeLimitOn", true) ? "ON" : "OFF"));
        if (!limitSeek.isPressed()) {
          limitSeek.setProgress(Math.max(0, Math.min(60, st.optInt("chargeLimit", 60) - 40)));
          limitVal.setText(st.optInt("chargeLimit", 60) + "%");
        }
        chipLimit.setTextColor(st.optBoolean("chargeLimitOn", true) ? ACC : MUTED);
        chipAc.setText(st.optString("acLimitLabel", "?"));
        double hv = st.optDouble("hv", -1);
        chipHv.setText(hv > 0 ? String.format(java.util.Locale.US, "%.0f V", hv) : "--");
      } catch (Throwable t) {
        result.setText(body);
      }
    });
  }

  private void act(String path) {
    get(path, (ok, body) -> {
      result.setText(body.length() > 200 ? body.substring(0, 200) : body);
      status_in_background();
    });
  }

  private void get(String path, Cb cb) {
    String h = host.getText().toString().trim();
    String p = port.getText().toString().trim();
    String tk = token.getText().toString().trim();
    sp.edit().putString("host", h).putString("port", p).putString("token", tk).apply();
    String sep = path.contains("?") ? "&" : "?";
    boolean https = h.contains("trycloudflare.com") || h.startsWith("https://");
    String hostOnly = h.replace("https://", "").replace("http://", "");
    String base = https ? "https://" + hostOnly : "http://" + hostOnly + ":" + p;
    final String url = base + path + sep + "token=" + tk;
    new Thread(() -> {
      String body = "";
      boolean ok = false;
      try {
        HttpURLConnection c = (HttpURLConnection) new URL(url).openConnection();
        c.setConnectTimeout(6000);
        c.setReadTimeout(8000);
        int code = c.getResponseCode();
        BufferedReader r = new BufferedReader(new InputStreamReader(
            code >= 400 ? c.getErrorStream() : c.getInputStream(), "UTF-8"));
        StringBuilder sb = new StringBuilder();
        String l;
        while ((l = r.readLine()) != null) sb.append(l);
        r.close();
        body = sb.toString();
        ok = code == 200;
      } catch (Throwable t) {
        body = String.valueOf(t);
      }
      final String b2 = body;
      final boolean o2 = ok;
      ui.post(() -> cb.done(o2, b2));
    }, "carremote").start();
  }
}
