package com.hermes.mirrorauto;

import android.app.Activity;
import android.content.Intent;
import android.graphics.Color;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.util.TypedValue;
import android.view.View;
import android.widget.Button;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

public class MainActivity extends Activity {
    private TextView out;
    private final Handler h = new Handler();
    private LinearLayout rulesBox;
    private Button chargeLimitBtn;
    private TextView remoteOut;
    private TextView chipGear, chipAc, chipSoc, chipAuto, chipMirror, chipDrl, chipSpeed, chipHv, chipWin, chipChg, chipPow, chipEta;
    private volatile String winLine = "";
    private TextView micLvl, remoteEta, tunnelUrl, tunnelCode;
    private android.widget.ImageView tunnelImg;
    private double lastPowLog = -999;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        requestWindowFeature(android.view.Window.FEATURE_NO_TITLE);
        super.onCreate(savedInstanceState);
        getWindow().setBackgroundDrawable(new android.graphics.drawable.ColorDrawable(0xFF0C0C0E));
        goFullScreen();

        // Opening the app must leave the foreground service running: without it the process is
        // just a cached activity, and the car's power manager kills it when the task is removed.
        // Automation runs inside the vendor app now; this screen only publishes the switches.
        applyThemePrefs();
        MicLoop.logger = s -> MirrorApi.file(MainActivity.this, "MICLOOP " + s);
        MicLoop.setNs(getSharedPreferences("mirror", MODE_PRIVATE).getBoolean("mic_ns", false));
        MicLoop.setGate(getSharedPreferences("mirror", MODE_PRIVATE).getBoolean("mic_gate", false));
        MicLoop.setGateThrDb(getSharedPreferences("mirror", MODE_PRIVATE).getInt("mic_gate_db", -45));
        MicLoop.setAfc(getSharedPreferences("mirror", MODE_PRIVATE).getBoolean("mic_afc", true));
        applyMicEq();
        if (getSharedPreferences("mirror", MODE_PRIVATE).getBoolean("mic_loop", false)) MicLoop.start();
        if (getIntent() != null && getIntent().getBooleanExtra("cf", false)) {
            getSharedPreferences("mirror", MODE_PRIVATE).edit().putBoolean("link_cf", true).apply();
        }
        if (getSharedPreferences("mirror", MODE_PRIVATE).getBoolean("link_cf", false)) Tunnel.start(this);
        pushAll();

        LinearLayout outer = new LinearLayout(this);
        outer.setOrientation(LinearLayout.VERTICAL);
        int bgId = getResources().getIdentifier("bg", "drawable", getPackageName());
        java.io.File bgf = new java.io.File(getFilesDir(), "bg_photo.jpg");
        if (getSharedPreferences("mirror", MODE_PRIVATE).getBoolean("bg_custom", false) && bgf.exists()) {
            android.graphics.Bitmap bmp = android.graphics.BitmapFactory.decodeFile(bgf.getAbsolutePath());
            android.graphics.drawable.BitmapDrawable bd = new android.graphics.drawable.BitmapDrawable(getResources(), bmp);
            bd.setGravity(android.view.Gravity.FILL);
            outer.setBackground(bd);
        } else if (bgId != 0) outer.setBackground(getResources().getDrawable(bgId));
        else outer.setBackgroundColor(C_BG);
        outer.setPadding(dp(20), dp(16), dp(20), dp(8));

        TextView title = new TextView(this);
        title.setText("BYD Control");
        title.setTextSize(TypedValue.COMPLEX_UNIT_SP, 24);
        title.setTextColor(0xFFF4EFE4);
        title.setTypeface(title.getTypeface(), android.graphics.Typeface.BOLD);
        outer.addView(title);

        out = new TextView(this);
        out.setTextColor(0xFFB7AE9C);
        out.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12);
        out.setPadding(dp(10), dp(6), dp(10), dp(6));
        out.setBackground(rrect(0x99101012, 0x00000000));

        LinearLayout chips = new LinearLayout(this);
        chips.setOrientation(LinearLayout.VERTICAL);
        chipAuto = chip("Automation");
        chipGear = chip("Gear");
        chipAc = chip("AC");
        chipMirror = chip("Mirrors");
        chipDrl = chip("DRL");
        chipSoc = chip("SoC");
        chipSpeed = chip("Speed");
        chipHv = chip("HV");
        chipWin = chip("Windows");
        chipChg = chip("Charge limit");
        chipPow = chip("Power");
        chipEta = chip("Charging ETA");
        chips.addView(chipAuto); chips.addView(chipGear); chips.addView(chipAc);
        chips.addView(chipMirror); chips.addView(chipDrl); chips.addView(chipSpeed);
        chips.addView(chipHv); chips.addView(chipWin); chips.addView(chipChg);
        chips.addView(chipPow); chips.addView(chipEta); chips.addView(chipSoc);
        chips.addView(out);
        chips.setPadding(0, dp(4), 0, 0);

        final ScrollView[] pages = new ScrollView[] {pageAC(), pageMain(), pageRules(), pageAuto(), pageRemote(), pageByD(), pageApps(), pageLink(), pageTheme()};
        final String[] tabNames = {"AC", "Main", "Rules", "Auto", "Remote", "BYD", "Apps", "Link", "Theme"};
        LinearLayout tabs = new LinearLayout(this);
        tabs.setOrientation(LinearLayout.VERTICAL);
        final android.widget.FrameLayout box = new android.widget.FrameLayout(this);
        final Button[] tabBtns = new Button[pages.length];
        final View[] tabBars = new View[pages.length];
        for (int i = 0; i < pages.length; i++) {
            final int idx = i;
            Button tb = new Button(this);
            tb.setText(tabNames[i]);
            tb.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12);
            tb.setAllCaps(false);
            tb.setSingleLine(true);
            tb.setStateListAnimator(null);
            tabBtns[i] = tb;
            tb.setOnClickListener(v -> {
                box.removeAllViews();
                pages[idx].setAlpha(0f);
                box.addView(pages[idx]);
                pages[idx].animate().alpha(1f).setDuration(180).start();
                for (int k = 0; k < tabBtns.length; k++) {
                    boolean sel = k == idx;
                    tabBtns[k].setTextColor(sel ? 0xFFE8D3A9 : 0xFF9A9284);
                    tabBtns[k].setBackground(rrect((C_TAB_A << 24) | (sel ? 0x2A2418 : 0x131315), sel ? C_ACCENT : 0xFF2A2822));
                    tabBars[k].setVisibility(sel ? View.VISIBLE : View.INVISIBLE);
                }
            });
            LinearLayout.LayoutParams tp = new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
            tp.setMargins(dp(8), dp(4), 0, dp(4));
            LinearLayout wrap = new LinearLayout(this);
            wrap.setOrientation(LinearLayout.HORIZONTAL);
            wrap.setGravity(android.view.Gravity.CENTER_VERTICAL);
            View bar = new View(this);
            bar.setBackgroundColor(C_ACCENT);
            bar.setVisibility(idx == 0 ? View.VISIBLE : View.INVISIBLE);
            tabBars[i] = bar;
            wrap.addView(bar, new LinearLayout.LayoutParams(dp(4), dp(30)));
            wrap.addView(tb, new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f));
            tabs.addView(wrap, tp);
        }
        LinearLayout body = new LinearLayout(this);
        body.setOrientation(LinearLayout.HORIZONTAL);
        body.addView(chips, new LinearLayout.LayoutParams(dp(150), LinearLayout.LayoutParams.MATCH_PARENT));
        body.addView(box, new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.MATCH_PARENT, 1f));
        body.addView(tabs, new LinearLayout.LayoutParams(dp(132), LinearLayout.LayoutParams.MATCH_PARENT));
        outer.addView(body, new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, 0, 1f));
        setContentView(outer);
        box.addView(pages[0]);
        for (int k = 0; k < tabBtns.length; k++) {
            boolean sel = k == 0;
            tabBtns[k].setTextColor(sel ? 0xFFE8D3A9 : 0xFF9A9284);
            tabBtns[k].setBackground(rrect((C_TAB_A << 24) | (sel ? 0x2A2418 : 0x131315), sel ? C_ACCENT : 0xFF2A2822));
        }

        MirrorApi.init(this);
        MirrorJobService.schedule(this);
        tick();
    }

    private void goFullScreen() {
        try {
            getWindow().addFlags(android.view.WindowManager.LayoutParams.FLAG_FULLSCREEN
                    | android.view.WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS);
            getWindow().getDecorView().setSystemUiVisibility(
                    View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY
                    | View.SYSTEM_UI_FLAG_FULLSCREEN
                    | View.SYSTEM_UI_FLAG_HIDE_NAVIGATION
                    | View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN
                    | View.SYSTEM_UI_FLAG_LAYOUT_HIDE_NAVIGATION
                    | View.SYSTEM_UI_FLAG_LAYOUT_STABLE);
        } catch (Throwable ignored) {
        }
    }

    @Override
    public void onWindowFocusChanged(boolean hasFocus) {
        super.onWindowFocusChanged(hasFocus);
        if (hasFocus) goFullScreen();
    }

    @Override
    protected void onResume() {
        super.onResume();
        goFullScreen();
    }

    private void bigTitle(LinearLayout p, String title) {
        TextView t = new TextView(this);
        t.setText(title);
        t.setTextSize(TypedValue.COMPLEX_UNIT_SP, 26);
        t.setTextColor(0xFFF5F0E5);
        t.setTypeface(t.getTypeface(), android.graphics.Typeface.BOLD);
        t.setPadding(dp(4), dp(10), 0, dp(2));
        p.addView(t);
    }

    private ScrollView pageWrap(LinearLayout p) {
        p.setBackground(rrect(C_PANEL, 0xFF3B3428));
        p.setPadding(dp(16), dp(6), dp(16), dp(18));
        ScrollView sv = new ScrollView(this);
        sv.setPadding(0, dp(4), 0, 0);
        sv.addView(p);
        return sv;
    }

    private LinearLayout pageCol() {
        LinearLayout p = new LinearLayout(this);
        p.setOrientation(LinearLayout.VERTICAL);
        return p;
    }

    private ScrollView pageAC() {
        LinearLayout p = pageCol();
        bigTitle(p, "AC");

        header(p, "Power");
        p.addView(row(
            button("Fan only", () -> out.setText(MirrorApi.acFan(MainActivity.this))),
            button("Auto 24", () -> out.setText(MirrorApi.acAuto(MainActivity.this, 24))),
            button("Off", () -> out.setText(MirrorApi.acOff(MainActivity.this)))));

        header(p, "Temperature");
        p.addView(row(
            button("Temp -", () -> out.setText(MirrorApi.acTempStep(MainActivity.this, -1))),
            button("Temp +", () -> out.setText(MirrorApi.acTempStep(MainActivity.this, 1)))));

        header(p, "Fan");
        p.addView(row(
            button("Fan -", () -> out.setText(MirrorApi.acFanStep(MainActivity.this, -1))),
            button("Fan +", () -> out.setText(MirrorApi.acFanStep(MainActivity.this, 1)))));

        header(p, "Air");
        p.addView(row(
            button("Max cool", () -> out.setText(MirrorApi.acMaxCool(MainActivity.this, true))),
            button("Recirc", () -> out.setText(MirrorApi.acRecirc(MainActivity.this, true))),
            button("Defrost F", () -> out.setText(MirrorApi.acDefrost(MainActivity.this, true, true))),
            button("Defrost R", () -> out.setText(MirrorApi.acDefrost(MainActivity.this, false, true)))));

        header(p, "Seat vent — driver");
        p.addView(row(
            button("Off", () -> out.setText(MirrorApi.seatSet(MainActivity.this, 1, 1))),
            button("Low", () -> out.setText(MirrorApi.seatSet(MainActivity.this, 1, 2))),
            button("High", () -> out.setText(MirrorApi.seatSet(MainActivity.this, 1, 3)))));
        header(p, "Seat vent — passenger");
        p.addView(row(
            button("Off", () -> out.setText(MirrorApi.seatSet(MainActivity.this, 2, 1))),
            button("Low", () -> out.setText(MirrorApi.seatSet(MainActivity.this, 2, 2))),
            button("High", () -> out.setText(MirrorApi.seatSet(MainActivity.this, 2, 3)))));
        return pageWrap(p);
    }

    private ScrollView pageMain() {
        LinearLayout p = pageCol();
        bigTitle(p, "Dashboard");

        LinearLayout ms = cardRow("Automation master switch");
        final android.widget.Switch sw = goldSwitch(
                getSharedPreferences("mirror", MODE_PRIVATE).getBoolean("enabled", true));
        sw.setOnCheckedChangeListener((b, checked) ->
            getSharedPreferences("mirror", MODE_PRIVATE).edit().putBoolean("enabled", checked).apply());
        ms.addView(sw);
        ms.setOnClickListener(v -> sw.toggle());
        p.addView(ms, new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT));

        header(p, "Charging");
        remoteEta = new TextView(this);
        remoteEta.setText("Charging ETA --");
        remoteEta.setTextColor(C_TEXT);
        remoteEta.setTextSize(12);
        p.addView(remoteEta);
        chargeLimitBtn = button(chargeLimitLabel(), this::chargeLimitDialog);
        final android.widget.Switch cgSw = goldSwitch(
                getSharedPreferences("mirror", MODE_PRIVATE).getBoolean("cg_on", true));
        cgSw.setOnCheckedChangeListener((b, checked) ->
            getSharedPreferences("mirror", MODE_PRIVATE).edit().putBoolean("cg_on", checked).apply());
        LinearLayout cgRow = cardRow("Charge limit on");
        cgRow.addView(chargeLimitBtn, new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f));
        cgRow.addView(cgSw);
        cgRow.setOnClickListener(v -> cgSw.toggle());
        p.addView(cgRow, new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT));

        LinearLayout ml = cardRow("Mic to speakers");
        final android.widget.Switch mlSw = goldSwitch(
                getSharedPreferences("mirror", MODE_PRIVATE).getBoolean("mic_loop", false));
        mlSw.setOnCheckedChangeListener((b, checked) -> {
            getSharedPreferences("mirror", MODE_PRIVATE).edit().putBoolean("mic_loop", checked).apply();
            if (checked) MicLoop.start(); else MicLoop.stop();
        });
        ml.addView(mlSw);
        ml.setOnClickListener(v -> mlSw.toggle());
        p.addView(ml, new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT));

        LinearLayout nsl = cardRow("Noise suppression");
        final android.widget.Switch nsSw = goldSwitch(
                getSharedPreferences("mirror", MODE_PRIVATE).getBoolean("mic_ns", false));
        nsSw.setOnCheckedChangeListener((b, checked) -> {
            getSharedPreferences("mirror", MODE_PRIVATE).edit().putBoolean("mic_ns", checked).apply();
            MicLoop.setNs(checked);
            if (MicLoop.isOn()) { MicLoop.stop(); try { Thread.sleep(150); } catch (Exception ignored) { } MicLoop.start(); }
        });
        nsl.addView(nsSw);
        nsl.setOnClickListener(v -> nsSw.toggle());
        p.addView(nsl, new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT));
        MicLoop.setNs(getSharedPreferences("mirror", MODE_PRIVATE).getBoolean("mic_ns", false));

        LinearLayout gt = cardRow("Noise gate");
        final android.widget.Switch gtSw = goldSwitch(
                getSharedPreferences("mirror", MODE_PRIVATE).getBoolean("mic_gate", false));
        gtSw.setOnCheckedChangeListener((b, checked) -> {
            getSharedPreferences("mirror", MODE_PRIVATE).edit().putBoolean("mic_gate", checked).apply();
            MicLoop.setGate(checked);
        });
        gt.addView(gtSw);
        gt.setOnClickListener(v -> gtSw.toggle());
        p.addView(gt, new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT));
        final android.widget.SeekBar ths = new android.widget.SeekBar(this);
        ths.setMax(40);
        final int th0 = getSharedPreferences("mirror", MODE_PRIVATE).getInt("mic_gate_db", -45);
        ths.setProgress(th0 + 70);
        final TextView thv = new TextView(this);
        thv.setText(th0 + " dB");
        thv.setTextColor(C_TEXT);
        thv.setTextSize(11);
        LinearLayout throwRow = new LinearLayout(this);
        throwRow.setOrientation(LinearLayout.HORIZONTAL);
        TextView thn = new TextView(this);
        thn.setText("Gate threshold");
        thn.setTextColor(C_TEXT);
        thn.setTextSize(11);
        throwRow.addView(thn, new LinearLayout.LayoutParams(140, LinearLayout.LayoutParams.WRAP_CONTENT));
        throwRow.addView(ths, new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f));
        throwRow.addView(thv, new LinearLayout.LayoutParams(80, LinearLayout.LayoutParams.WRAP_CONTENT));
        ths.setOnSeekBarChangeListener(new android.widget.SeekBar.OnSeekBarChangeListener() {
            public void onProgressChanged(android.widget.SeekBar s, int prog, boolean fromUser) {
                int db = prog - 70;
                getSharedPreferences("mirror", MODE_PRIVATE).edit().putInt("mic_gate_db", db).apply();
                thv.setText(db + " dB");
                MicLoop.setGateThrDb(db);
            }
            public void onStartTrackingTouch(android.widget.SeekBar s) { }
            public void onStopTrackingTouch(android.widget.SeekBar s) { }
        });
        p.addView(throwRow);
        MicLoop.setGateThrDb(th0);
        MicLoop.setGate(getSharedPreferences("mirror", MODE_PRIVATE).getBoolean("mic_gate", false));

        LinearLayout af = cardRow("Auto feedback notch");
        final android.widget.Switch afSw = goldSwitch(
                getSharedPreferences("mirror", MODE_PRIVATE).getBoolean("mic_afc", true));
        afSw.setOnCheckedChangeListener((b, checked) -> {
            getSharedPreferences("mirror", MODE_PRIVATE).edit().putBoolean("mic_afc", checked).apply();
            MicLoop.setAfc(checked);
        });
        af.addView(afSw);
        af.setOnClickListener(v -> afSw.toggle());
        p.addView(af, new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT));
        MicLoop.setAfc(getSharedPreferences("mirror", MODE_PRIVATE).getBoolean("mic_afc", true));

        header(p, "Mic speaker (BYD bus)");
        final java.util.List<android.media.AudioDeviceInfo> outs = new java.util.ArrayList<>();
        android.media.AudioManager spkAm = (android.media.AudioManager) getSystemService(AUDIO_SERVICE);
        for (android.media.AudioDeviceInfo d : spkAm.getDevices(android.media.AudioManager.GET_DEVICES_OUTPUTS)) {
            if (d.getType() == 21) outs.add(d);
        }
        final android.widget.SeekBar spkSb = new android.widget.SeekBar(this);
        spkSb.setMax(outs.size());
        int spkCur = Math.min(getSharedPreferences("mirror", MODE_PRIVATE).getInt("mic_spk", 0), outs.size());
        spkSb.setProgress(spkCur);
        final TextView spkV = new TextView(this);
        spkV.setTextColor(C_TEXT);
        spkV.setTextSize(11);
        spkV.setText(spkCur == 0 ? "All" : ("id " + outs.get(spkCur - 1).getId()));
        LinearLayout spkRow = new LinearLayout(this);
        spkRow.setOrientation(LinearLayout.HORIZONTAL);
        TextView spkN = new TextView(this);
        spkN.setText("Output");
        spkN.setTextColor(C_TEXT);
        spkN.setTextSize(11);
        spkRow.addView(spkN, new LinearLayout.LayoutParams(140, LinearLayout.LayoutParams.WRAP_CONTENT));
        spkRow.addView(spkSb, new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f));
        spkRow.addView(spkV, new LinearLayout.LayoutParams(80, LinearLayout.LayoutParams.WRAP_CONTENT));
        spkSb.setOnSeekBarChangeListener(new android.widget.SeekBar.OnSeekBarChangeListener() {
            public void onProgressChanged(android.widget.SeekBar s, int prog, boolean fromUser) {
                if (!fromUser) return;
                getSharedPreferences("mirror", MODE_PRIVATE).edit().putInt("mic_spk", prog).apply();
                if (prog == 0) {
                    MicLoop.setDevice(null);
                    spkV.setText("All");
                } else {
                    MicLoop.setDevice(outs.get(prog - 1));
                    spkV.setText("id " + outs.get(prog - 1).getId());
                }
                if (MicLoop.isOn()) {
                    MicLoop.stop();
                    try { Thread.sleep(150); } catch (Exception ignored) { }
                    MicLoop.start();
                }
            }
            public void onStartTrackingTouch(android.widget.SeekBar s) { }
            public void onStopTrackingTouch(android.widget.SeekBar s) { }
        });
        p.addView(spkRow);
        if (spkCur > 0) MicLoop.setDevice(outs.get(spkCur - 1));

        applyMicEq();
        header(p, "Mic EQ — 5 band (dB)");
        final int[] freqs = {80, 250, 1000, 4000, 10000};
        final String[] fnames = {"Bass 80", "Low 250", "Mid 1k", "High 4k", "Treble 10k"};
        for (int i = 0; i < 5; i++) {
            final int idx = i;
            LinearLayout br = new LinearLayout(this);
            br.setOrientation(LinearLayout.HORIZONTAL);
            TextView nm = new TextView(this);
            nm.setText(fnames[i]);
            nm.setTextColor(C_TEXT);
            nm.setTextSize(11);
            br.addView(nm, new LinearLayout.LayoutParams(140, LinearLayout.LayoutParams.WRAP_CONTENT));
            final android.widget.SeekBar sb = new android.widget.SeekBar(this);
            sb.setMax(24);
            sb.setProgress(getSharedPreferences("mirror", MODE_PRIVATE).getInt("mic_eq" + i, 12));
            final TextView val = new TextView(this);
            val.setText((sb.getProgress() - 12 > 0 ? "+" : "") + (sb.getProgress() - 12) + " dB");
            val.setTextColor(C_TEXT);
            val.setTextSize(11);
            br.addView(sb, new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f));
            br.addView(val, new LinearLayout.LayoutParams(80, LinearLayout.LayoutParams.WRAP_CONTENT));
            sb.setOnSeekBarChangeListener(new android.widget.SeekBar.OnSeekBarChangeListener() {
                public void onProgressChanged(android.widget.SeekBar s, int prog, boolean fromUser) {
                    getSharedPreferences("mirror", MODE_PRIVATE).edit().putInt("mic_eq" + idx, prog).apply();
                    val.setText((prog - 12 > 0 ? "+" : "") + (prog - 12) + " dB");
                    applyMicEq();
                }
                public void onStartTrackingTouch(android.widget.SeekBar s) { }
                public void onStopTrackingTouch(android.widget.SeekBar s) { }
            });
            p.addView(br);
        }
        header(p, "Mic gain");
        final android.widget.SeekBar gsb = new android.widget.SeekBar(this);
        gsb.setMax(300);
        gsb.setProgress(getSharedPreferences("mirror", MODE_PRIVATE).getInt("mic_gain", 100));
        final TextView gval = new TextView(this);
        gval.setText(getSharedPreferences("mirror", MODE_PRIVATE).getInt("mic_gain", 100) + "%");
        gval.setTextColor(C_TEXT);
        gval.setTextSize(11);
        LinearLayout grow = new LinearLayout(this);
        grow.setOrientation(LinearLayout.HORIZONTAL);
        grow.addView(gsb, new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f));
        grow.addView(gval, new LinearLayout.LayoutParams(80, LinearLayout.LayoutParams.WRAP_CONTENT));
        gsb.setOnSeekBarChangeListener(new android.widget.SeekBar.OnSeekBarChangeListener() {
            public void onProgressChanged(android.widget.SeekBar s, int prog, boolean fromUser) {
                getSharedPreferences("mirror", MODE_PRIVATE).edit().putInt("mic_gain", prog).apply();
                gval.setText(prog + "%");
                applyMicEq();
            }
            public void onStartTrackingTouch(android.widget.SeekBar s) { }
            public void onStopTrackingTouch(android.widget.SeekBar s) { }
        });
        p.addView(grow);
        header(p, "Mic echo");
        final android.widget.SeekBar esb = new android.widget.SeekBar(this);
        esb.setMax(100);
        esb.setProgress(getSharedPreferences("mirror", MODE_PRIVATE).getInt("mic_echo", 0));
        final TextView eval = new TextView(this);
        eval.setText(getSharedPreferences("mirror", MODE_PRIVATE).getInt("mic_echo", 0) + "%");
        eval.setTextColor(C_TEXT);
        eval.setTextSize(11);
        LinearLayout erow = new LinearLayout(this);
        erow.setOrientation(LinearLayout.HORIZONTAL);
        erow.addView(esb, new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f));
        erow.addView(eval, new LinearLayout.LayoutParams(80, LinearLayout.LayoutParams.WRAP_CONTENT));
        esb.setOnSeekBarChangeListener(new android.widget.SeekBar.OnSeekBarChangeListener() {
            public void onProgressChanged(android.widget.SeekBar s, int prog, boolean fromUser) {
                getSharedPreferences("mirror", MODE_PRIVATE).edit().putInt("mic_echo", prog).apply();
                eval.setText(prog + "%");
                applyMicEq();
            }
            public void onStartTrackingTouch(android.widget.SeekBar s) { }
            public void onStopTrackingTouch(android.widget.SeekBar s) { }
        });
        p.addView(erow);
        micLvl = new TextView(this);
        micLvl.setText("Mic level --");
        micLvl.setTextColor(C_TEXT);
        micLvl.setTextSize(11);
        p.addView(micLvl);

        p.addView(button("MIC FIX", () -> {
            out.setText("Mic fixing...");
            MicFix.fixInBackground(getApplicationContext(), r -> h.post(() -> out.setText("MIC " + r)));
        }));

        header(p, "Windows");
        winRow(p, "All windows", 0);
        winRow(p, "Front left", MirrorApi.WIN_FL);
        winRow(p, "Front right", MirrorApi.WIN_FR);
        winRow(p, "Rear left", MirrorApi.WIN_RL);
        winRow(p, "Rear right", MirrorApi.WIN_RR);
        return pageWrap(p);
    }

    private ScrollView pageRules() {
        LinearLayout p = pageCol();
        bigTitle(p, "Rules");
        header(p, "Rules (tap to edit)");
        rulesBox = new LinearLayout(this);
        rulesBox.setOrientation(LinearLayout.VERTICAL);
        p.addView(rulesBox);
        p.addView(button("+ Add rule", this::addRuleDialog));
        renderRules();
        return pageWrap(p);
    }

    private ScrollView pageAuto() {
        LinearLayout p = pageCol();
        bigTitle(p, "Automation");

        LinearLayout cols = new LinearLayout(this);
        cols.setOrientation(LinearLayout.HORIZONTAL);
        LinearLayout left = new LinearLayout(this);
        left.setOrientation(LinearLayout.VERTICAL);
        LinearLayout right = new LinearLayout(this);
        right.setOrientation(LinearLayout.VERTICAL);

        header(left, "Parked");
        toggle(left, "Fold", "park_fold");
        toggle(left, "Fan only", "park_ac_fan");
        toggle(left, "Seat off", "park_seat_off");
        toggle(left, "DRL off", "park_drl_off");
        toggle(left, "Close windows", "park_win_close");

        header(right, "Driving");
        toggle(right, "Unfold", "drive_unfold");
        toggle(right, "AC auto 24", "drive_ac_auto");
        toggle(right, "Seat on", "drive_seat_on");
        toggle(right, "DRL on", "drive_drl_on");
        toggle(right, "AVM auto on slow", "avmAuto");

        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f);
        lp.setMargins(0, 0, dp(6), 0);
        cols.addView(left, lp);
        LinearLayout.LayoutParams rp = new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f);
        rp.setMargins(dp(6), 0, 0, 0);
        cols.addView(right, rp);
        p.addView(cols);


        header(p, "Mirror");
        p.addView(row(
            button("Fold", () -> out.setText("rc=" + MirrorApi.fold(MainActivity.this))),
            button("Unfold", () -> out.setText("rc=" + MirrorApi.unfold(MainActivity.this)))));
        return pageWrap(p);
    }

    private ScrollView pageByD() {
        LinearLayout p = pageCol();
        bigTitle(p, "BYD apps");
        header(p, "BYD apps");
        p.addView(row(button("Vehicle Settings", () -> launchApp("com.byd.carsettings")),
                      button("My Car", () -> launchApp("com.byd.mycar"))));
        p.addView(row(button("AC / HVAC", () -> launchApp("com.byd.hvac")),
                      button("Scene Mode", () -> launchApp("com.byd.scenemode"))));
        p.addView(row(button("File Manager", () -> launchApp("com.byd.filemanager")),
                      button("Engineer Mode", () -> launchApp("com.byd.engineermode"))));
        p.addView(row(button("Assistant", () -> launchApp("com.byd.vrassistant.xf")),
                      button("Karaoke", () -> launchApp("com.stingray.karaoke.car.byd8155f"))));
        p.addView(button("Back to MirrorAuto", () -> {
            Intent back = new Intent(MainActivity.this, MainActivity.class);
            back.addFlags(Intent.FLAG_ACTIVITY_REORDER_TO_FRONT);
            startActivity(back);
        }));
        return pageWrap(p);
    }

    private void launchApp(String pkg) {
        try {
            Intent i = getPackageManager().getLaunchIntentForPackage(pkg);
            if (i == null) { out.setText("no launch intent: " + pkg); return; }
            i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
            startActivity(i);
        } catch (Throwable t) {
            out.setText("launch err: " + t);
        }
    }

    private ScrollView pageApps() {
        LinearLayout p = pageCol();
        bigTitle(p, "Apps");
        header(p, "Installed apps");
        java.util.List<android.content.pm.ResolveInfo> list = getPackageManager()
                .queryIntentActivities(new Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER), 0);
        java.util.List<android.content.pm.ResolveInfo> sorted = new java.util.ArrayList<>(list);
        java.util.Collections.sort(sorted, (a, b) -> String.CASE_INSENSITIVE_ORDER.compare(
                String.valueOf(a.loadLabel(getPackageManager())), String.valueOf(b.loadLabel(getPackageManager()))));
        java.util.Set<String> seen = new java.util.HashSet<>();
        int cols = 8;
        LinearLayout gridRow = null;
        int gi = 0;
        for (final android.content.pm.ResolveInfo ri : sorted) {
            final String pkg = ri.activityInfo.packageName;
            if (pkg.equals(getPackageName())) continue;
            if (!seen.add(pkg)) continue;
            LinearLayout cell = new LinearLayout(this);
            cell.setOrientation(LinearLayout.VERTICAL);
            cell.setGravity(android.view.Gravity.CENTER_HORIZONTAL);

            ImageView iv = new ImageView(this);
            try {
                iv.setImageDrawable(ri.loadIcon(getPackageManager()));
            } catch (Throwable ignored) {
            }
            cell.addView(iv, new LinearLayout.LayoutParams(dp(56), dp(56)));

            TextView name = new TextView(this);
            name.setText(String.valueOf(ri.loadLabel(getPackageManager())));
            name.setTextSize(TypedValue.COMPLEX_UNIT_SP, 10);
            name.setTextColor(C_TEXT);
            name.setGravity(android.view.Gravity.CENTER);
            name.setMaxLines(1);
            name.setEllipsize(android.text.TextUtils.TruncateAt.END);
            LinearLayout.LayoutParams nlp = new LinearLayout.LayoutParams(dp(84), LinearLayout.LayoutParams.WRAP_CONTENT);
            nlp.setMargins(0, dp(6), 0, 0);       // space between icon and name
            cell.addView(name, nlp);

            if (gi % cols == 0) {
                gridRow = new LinearLayout(this);
                gridRow.setOrientation(LinearLayout.HORIZONTAL);
                p.addView(gridRow);
            }
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f);
            lp.setMargins(dp(4), dp(10), dp(4), dp(10));
            cell.setLayoutParams(lp);
            cell.setOnClickListener(v -> launchApp(pkg));
            gridRow.addView(cell);
            gi++;
        }
        // pad the last row so columns keep the same width
        if (gridRow != null) {
            int rem = cols - (gi % cols);
            if (rem > 0 && rem < cols) {
                for (int k = 0; k < rem; k++) {
                    View sp = new View(this);
                    LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, 1, 1f);
                    lp.setMargins(dp(4), 0, dp(4), 0);
                    gridRow.addView(sp, lp);
                }
            }
        }
        return pageWrap(p);
    }

    private android.graphics.Bitmap qr(String s) {
        try {
            java.util.Map<com.google.zxing.EncodeHintType, Object> hints = new java.util.HashMap<>();
            hints.put(com.google.zxing.EncodeHintType.MARGIN, 1);
            com.google.zxing.common.BitMatrix m = new com.google.zxing.qrcode.QRCodeWriter()
                    .encode(s, com.google.zxing.BarcodeFormat.QR_CODE, 460, 460, hints);
            int w = m.getWidth(), h = m.getHeight();
            int[] px = new int[w * h];
            for (int y = 0; y < h; y++) for (int x = 0; x < w; x++)
                px[y * w + x] = m.get(x, y) ? 0xFF000000 : 0xFFFFFFFF;
            return android.graphics.Bitmap.createBitmap(px, w, h, android.graphics.Bitmap.Config.ARGB_8888);
        } catch (Throwable t) {
            return null;
        }
    }

    private ScrollView pageLink() {
        LinearLayout p = pageCol();
        bigTitle(p, "Link");
        header(p, "CarRemote pairing");
        tunnelCode = new TextView(this);
        tunnelCode.setTextColor(C_ACCENT);
        tunnelCode.setTextSize(16);
        tunnelCode.setText("Pairing code: " + Tunnel.topic(this));
        p.addView(tunnelCode);
        tunnelImg = new android.widget.ImageView(this);
        android.graphics.Bitmap q = qr("bydctl://pair?code=" + Tunnel.topic(this));
        if (q != null) tunnelImg.setImageBitmap(q);
        tunnelImg.setAdjustViewBounds(true);
        p.addView(tunnelImg, new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, 380));
        p.addView(button("New pairing code", () -> {
            Tunnel.newCode(MainActivity.this);
            tunnelCode.setText("Pairing code: " + Tunnel.topic(MainActivity.this));
            android.graphics.Bitmap q2 = qr("bydctl://pair?code=" + Tunnel.topic(MainActivity.this));
            if (q2 != null) tunnelImg.setImageBitmap(q2);
        }));

        header(p, "Cloudflare quick tunnel (no account)");
        LinearLayout c = cardRow("Tunnel");
        final android.widget.Switch sw = goldSwitch(
                getSharedPreferences("mirror", MODE_PRIVATE).getBoolean("link_cf", false));
        sw.setOnCheckedChangeListener((b, checked) -> {
            getSharedPreferences("mirror", MODE_PRIVATE).edit().putBoolean("link_cf", checked).apply();
            if (checked) Tunnel.start(MainActivity.this); else Tunnel.stop();
        });
        c.addView(sw);
        c.setOnClickListener(v -> sw.toggle());
        p.addView(c, new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT));

        tunnelUrl = new TextView(this);
        tunnelUrl.setTextColor(C_TEXT);
        tunnelUrl.setTextSize(11);
        tunnelUrl.setText("tunnel off");
        p.addView(tunnelUrl);
        return pageWrap(p);
    }

    private ScrollView pageTheme() {
        LinearLayout p = pageCol();
        bigTitle(p, "Theme");
        header(p, "Background photo");
        p.addView(row(
            button("Pick photo", () -> {
                android.content.Intent i = new android.content.Intent(android.content.Intent.ACTION_OPEN_DOCUMENT);
                i.addCategory(android.content.Intent.CATEGORY_OPENABLE);
                i.setType("image/*");
                startActivityForResult(i, 77);
            }),
            button("Reset", () -> {
                new java.io.File(getFilesDir(), "bg_photo.jpg").delete();
                getSharedPreferences("mirror", MODE_PRIVATE).edit().putBoolean("bg_custom", false).apply();
                recreate();
            })));
        header(p, "Accent colour");
        String[] names = {"Gold", "Teal", "Blue", "Green", "Red", "Purple", "Pink"};
        int[] vals = {0xFFC9A05C, 0xFF12B8C6, 0xFF4A90E2, 0xFF3FA96A, 0xFFD05050, 0xFF8E6FD8, 0xFFD06FA8};
        LinearLayout r = new LinearLayout(this);
        r.setOrientation(LinearLayout.HORIZONTAL);
        for (int i = 0; i < vals.length && i < 4; i++) {
            final int v = vals[i];
            Button b = button(names[i], () -> { setTheme(v, -1); });
            r.addView(b, new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f));
        }
        p.addView(r);
        LinearLayout r2 = new LinearLayout(this);
        r2.setOrientation(LinearLayout.HORIZONTAL);
        for (int i = 4; i < vals.length; i++) {
            final int v = vals[i];
            Button b = button(names[i], () -> { setTheme(v, -1); });
            r2.addView(b, new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f));
        }
        p.addView(r2);

        header(p, "Tab opacity");
        LinearLayout rt = new LinearLayout(this);
        rt.setOrientation(LinearLayout.HORIZONTAL);
        String[] tn = {"100%", "90%", "80%", "60%", "45%"};
        int[] tv = {0xFF, 0xE6, 0xCC, 0x99, 0x73};
        for (int i = 0; i < tn.length; i++) {
            final int v = tv[i];
            rt.addView(button(tn[i], () -> setTabAlpha(v)),
                    new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f));
        }
        p.addView(rt);

        header(p, "Panel opacity");
        LinearLayout rp = new LinearLayout(this);
        rp.setOrientation(LinearLayout.HORIZONTAL);
        String[] pn = {"100%", "90%", "80%", "60%", "45%"};
        int[] pv = {0xFF, 0xE6, 0xCC, 0x99, 0x73};
        for (int i = 0; i < pn.length; i++) {
            final int v = pv[i];
            rp.addView(button(pn[i], () -> setPanelAlpha(v)),
                    new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f));
        }
        p.addView(rp);

        header(p, "Card opacity");
        String[] an = {"40%", "60%", "75%", "88%", "95%"};
        int[] av = {0x66, 0x99, 0xC0, 0xE0, 0xF2};
        LinearLayout r3 = new LinearLayout(this);
        r3.setOrientation(LinearLayout.HORIZONTAL);
        for (int i = 0; i < an.length; i++) {
            final int v = av[i];
            Button b = button(an[i], () -> { setTheme(-1, v); });
            r3.addView(b, new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f));
        }
        p.addView(r3);
        return pageWrap(p);
    }

    private void setTabAlpha(int a) {
        getSharedPreferences("mirror", MODE_PRIVATE).edit().putInt("th_tab_alpha", a).apply();
        applyThemePrefs();
        recreate();
    }

    private void applyMicEq() {
        android.content.SharedPreferences sp = getSharedPreferences("mirror", MODE_PRIVATE);
        MicLoop.setBands(sp.getInt("mic_eq0", 12) - 12, sp.getInt("mic_eq1", 12) - 12,
                sp.getInt("mic_eq2", 12) - 12, sp.getInt("mic_eq3", 12) - 12,
                sp.getInt("mic_eq4", 12) - 12);
        MicLoop.setGain(sp.getInt("mic_gain", 100) / 100f);
        MicLoop.setEcho(sp.getInt("mic_echo", 0) / 100f, 0.35f);
    }

    private void setPanelAlpha(int a) {
        getSharedPreferences("mirror", MODE_PRIVATE).edit().putInt("th_panel_alpha", a).apply();
        applyThemePrefs();
        recreate();
    }

    private void setTheme(int accent, int alpha) {
        android.content.SharedPreferences.Editor ed = getSharedPreferences("mirror", MODE_PRIVATE).edit();
        if (accent != -1) ed.putInt("th_accent", accent);
        if (alpha != -1) ed.putInt("th_alpha", alpha);
        ed.apply();
        applyThemePrefs();
        recreate();
    }

    private ScrollView pageRemote() {
        LinearLayout p = pageCol();
        bigTitle(p, "Remote");
        header(p, "Remote (CarRemote)");
        remoteOut = new TextView(this);
        remoteOut.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13);
        remoteOut.setTextColor(Color.WHITE);
        remoteOut.setPadding(0, 8, 0, 8);
        p.addView(remoteOut);
        p.addView(row(
            button("Refresh status", () -> remoteAct("/status")),
            button("Chg info", () -> remoteAct("/chginfo")),
            button("SoC", () -> remoteAct("/soc"))));

        header(p, "Charging");
        p.addView(row(
            button("Stop charging", () -> remoteAct("/stop")),
            button("Start charging", () -> remoteAct("/start"))));

        header(p, "AC charging current");
        LinearLayout r = new LinearLayout(this);
        r.setOrientation(LinearLayout.HORIZONTAL);
        String[] labels = {"6A", "8A", "10A", "16A", "MAX"};
        for (int i = 0; i < labels.length; i++) {
            final int v = i + 1;
            Button b = button(labels[i], () -> remoteAct("/aclimit?value=" + v));
            r.addView(b, new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f));
        }
        p.addView(r);

        header(p, "Stop charging at SoC %");
        final android.widget.EditText limitIn = new android.widget.EditText(this);
        limitIn.setInputType(android.text.InputType.TYPE_CLASS_NUMBER);
        limitIn.setHint("60");
        limitIn.setTextColor(Color.WHITE);
        limitIn.setText(String.valueOf(getSharedPreferences("mirror", MODE_PRIVATE).getInt("cg_thr", 60)));
        p.addView(limitIn);
        p.addView(row(
            button("Set limit", () -> remoteAct("/limit?thr=" + limitIn.getText().toString().trim())),
            button("Limit ON", () -> remoteAct("/limit/on?val=1")),
            button("Limit OFF", () -> remoteAct("/limit/on?val=0"))));

        header(p, "Charge guard");
        p.addView(button("Run guard now", () -> remoteAct("/guard")));
        return pageWrap(p);
    }

    /** CarRemote's HTTP calls, made against the local API (same process). */
    private void remoteAct(final String path) {
        new Thread(() -> {
            String res;
            try {
                java.net.HttpURLConnection c = (java.net.HttpURLConnection) new java.net.URL(
                        "http://127.0.0.1:" + HttpApi.PORT + path
                        + (path.indexOf('?') >= 0 ? "&" : "?") + "token=hermes123").openConnection();
                c.setConnectTimeout(3000);
                c.setReadTimeout(8000);
                java.io.InputStream is = c.getInputStream();
                java.io.ByteArrayOutputStream bo = new java.io.ByteArrayOutputStream();
                byte[] buf = new byte[1024];
                int n;
                while ((n = is.read(buf)) > 0) bo.write(buf, 0, n);
                is.close();
                res = bo.toString("UTF-8");
            } catch (Throwable t) {
                res = "ERR " + t;
            }
            final String f = res.length() > 500 ? res.substring(0, 500) : res;
            h.post(() -> { if (remoteOut != null) remoteOut.setText(f); else out.setText(f); });
        }, "remote").start();
    }


    /** One persisted on/off switch per automation, so park and drive can be chosen separately. */

    private static final String[] KEYS = {"enabled", "drlAuto", "park_fold", "park_win_close",
            "park_ac_fan", "park_seat_off", "park_drl_off", "drive_unfold", "drive_ac_auto",
            "drive_seat_on", "drive_drl_on", "avmAuto"};

    /** Hand the switch to the vendor app, which is what actually applies the rules. */
    private void push(String key, boolean value) {
        Intent i = new Intent("com.hermes.auto.SET");
        i.setPackage("com.easytech.link");
        i.putExtra("k", key);
        i.putExtra("v", value ? 1 : 0);
        sendBroadcast(i);
    }

    private void pushAll() {
        for (String k : KEYS) {
            push(k, getSharedPreferences("mirror", MODE_PRIVATE)
                    .getBoolean(k, k.startsWith("park_") || k.startsWith("drive_") || k.equals("enabled")));
        }
    }
    private static String gearChar(int g) {
        switch (g) {
            case 1: return "P";
            case 2: return "R";
            case 3: return "N";
            case 4: return "D";
            case 5: return "M";
            case 6: return "S";
            default: return "--";
        }
    }

    private static int numOf(String s, String key) {
        int i = s.indexOf(key);
        if (i < 0) return -1;
        i += key.length();
        int j = i;
        while (j < s.length() && (s.charAt(j) == '-' || Character.isDigit(s.charAt(j)))) j++;
        try { return j > i ? Integer.parseInt(s.substring(i, j)) : -1; } catch (Throwable t) { return -1; }
    }

    private String iconFor(String label) {
        String l = label.toLowerCase();
        if (l.contains("master")) return "gear";
        if (l.contains("charge")) return "plug";
        if (l.contains("unfold") || l.contains("fold")) return "mirror";
        if (l.contains("fan") || l.contains("ac ")) return "snow";
        if (l.contains("seat")) return "seat";
        if (l.contains("drl")) return "bulb";
        if (l.contains("window")) return "window";
        if (l.contains("avm")) return "camera";
        return null;
    }

    private TextView chip(String txt) {
        TextView t = new TextView(this);
        t.setText(txt);
        t.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13);
        t.setTextColor(0xFFD9D1C0);
        t.setPadding(dp(12), dp(5), dp(12), dp(5));
        t.setBackground(rrect(0x99101012, C_STROKE));
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        lp.setMargins(0, dp(2), dp(8), dp(6));
        t.setLayoutParams(lp);
        return t;
    }

    private android.content.res.ColorStateList thumbTint() {
        return new android.content.res.ColorStateList(new int[][]{{android.R.attr.state_checked}, {}},
                new int[]{0xFFD9B36D, 0xFF6E675B});
    }

    private android.content.res.ColorStateList trackTint() {
        return new android.content.res.ColorStateList(new int[][]{{android.R.attr.state_checked}, {}},
                new int[]{0xFF4A3C21, 0xFF27272A});
    }

    /** Card row: label on the left, gold switch on the right; tapping the row toggles it. */
    private LinearLayout cardRow(String label) {
        LinearLayout r = new LinearLayout(this);
        r.setOrientation(LinearLayout.HORIZONTAL);
        r.setGravity(android.view.Gravity.CENTER_VERTICAL);
        r.setBackground(rrect(C_BTN, C_STROKE));
        r.setPadding(dp(14), dp(10), dp(10), dp(10));
        String ic = iconFor(label);
        if (ic != null) {
            int rid = getResources().getIdentifier("ic_" + ic, "drawable", getPackageName());
            if (rid != 0) {
                ImageView ico = new ImageView(this);
                ico.setImageResource(rid);
                ico.setColorFilter(C_HEAD);
                LinearLayout.LayoutParams ilp = new LinearLayout.LayoutParams(dp(26), dp(26));
                ilp.setMargins(dp(2), 0, dp(12), 0);
                r.addView(ico, ilp);
            }
        }
        TextView t = new TextView(this);
        t.setText(label);
        t.setTextColor(C_TEXT);
        t.setTextSize(TypedValue.COMPLEX_UNIT_SP, 16);
        r.addView(t, new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f));
        return r;
    }

    private android.widget.Switch goldSwitch(boolean checked) {
        android.widget.Switch sw = new android.widget.Switch(this);
        sw.setChecked(checked);
        sw.setThumbTintList(thumbTint());
        sw.setTrackTintList(trackTint());
        return sw;
    }

    private void toggle(LinearLayout root, String label, final String key) {
        LinearLayout r = cardRow(label);
        final android.widget.Switch sw = goldSwitch(
                getSharedPreferences("mirror", MODE_PRIVATE).getBoolean(key, true));
        sw.setOnCheckedChangeListener((b, checked) -> {
            getSharedPreferences("mirror", MODE_PRIVATE).edit().putBoolean(key, checked).apply();
            push(key, checked);
        });
        r.addView(sw);
        r.setOnClickListener(v -> sw.toggle());
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        lp.setMargins(0, dp(4), 0, dp(4));
        root.addView(r, lp);
    }

    /** One target (0 = all four windows) with the five opening presets. */
    private void winRow(LinearLayout root, String label, final int pos) {
        LinearLayout r = new LinearLayout(this);
        r.setOrientation(LinearLayout.HORIZONTAL);

        TextView t = new TextView(this);
        t.setText(label);
        t.setTextColor(Color.WHITE);
        t.setTextSize(TypedValue.COMPLEX_UNIT_SP, 14);
        t.setTextColor(C_TEXT);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(220,
                LinearLayout.LayoutParams.WRAP_CONTENT);
        r.addView(t, lp);

        final int[] pcts = {0, 10, 30, 50, 100};
        for (int pct : pcts) {
            final int p = pct;
            Button b = new Button(this);
            b.setText(pct + "%");
            b.setTextSize(TypedValue.COMPLEX_UNIT_SP, 11);
            b.setAllCaps(false);
            b.setTextColor(C_TEXT);
            b.setBackground(rrect(C_BTN, C_STROKE));
            b.setStateListAnimator(null);
            b.setPadding(dp(2), dp(6), dp(2), dp(6));
            b.setOnClickListener(v -> out.setText(MirrorApi.winLevel(MainActivity.this, pos, p)));
            LinearLayout.LayoutParams wp = new LinearLayout.LayoutParams(0,
                    LinearLayout.LayoutParams.WRAP_CONTENT, 1f);
            wp.setMargins(dp(2), 0, dp(2), 0);
            r.addView(b, wp);
        }
        root.addView(r);
    }
    private static final int C_BG = 0xFF0C0C0E, C_TEXT = 0xFFEDE9E1;
    private static int C_CARD = 0xB818181A, C_HEAD = 0xFFD6B16E;
    private static int C_BTN = 0xB8232326, C_STROKE = 0xCC4A4132, C_ACCENT = 0xFFC9A05C, C_PANEL = 0xFF151517;
    private static int C_TAB_A = 0xFF;

    private void applyThemePrefs() {
        android.content.SharedPreferences sp = getSharedPreferences("mirror", MODE_PRIVATE);
        int accent = sp.getInt("th_accent", 0xFFC9A05C);
        int alpha = sp.getInt("th_alpha", 0xB8);
        C_ACCENT = 0xFF000000 | (accent & 0xFFFFFF);
        C_HEAD = 0xFF000000 | (blend(0xFF000000 | accent, 0xFFFFFFFF, 0.22f) & 0xFFFFFF);
        C_CARD = (alpha << 24) | 0x18181A;
        C_BTN = (alpha << 24) | 0x232326;
        C_STROKE = (Math.min(255, alpha + 20) << 24) | 0x4A4132;
        int pa = sp.getInt("th_panel_alpha", 0xFF);
        C_PANEL = (pa << 24) | 0x151517;
        C_TAB_A = sp.getInt("th_tab_alpha", 0xFF);
    }

    private int dp(int v) {
        return (int) (v * getResources().getDisplayMetrics().density + 0.5f);
    }

    private android.graphics.drawable.GradientDrawable rrect(int fill, int stroke) {
        android.graphics.drawable.GradientDrawable g = new android.graphics.drawable.GradientDrawable();
        g.setOrientation(android.graphics.drawable.GradientDrawable.Orientation.TOP_BOTTOM);
        int top = blend(fill, 0xFFFFFFFF, 0.06f);
        int bot = blend(fill, 0xFF000000, 0.18f);
        g.setColors(new int[]{top, bot});
        g.setCornerRadius(dp(14));
        g.setStroke(dp(1), stroke);
        return g;
    }

    private static int blend(int a, int b, float t) {
        int ar = (a >> 16) & 0xFF, ag = (a >> 8) & 0xFF, ab = a & 0xFF;
        int br = (b >> 16) & 0xFF, bg = (b >> 8) & 0xFF, bb = b & 0xFF;
        int r = (int) (ar + (br - ar) * t), g = (int) (ag + (bg - ag) * t), bl = (int) (ab + (bb - ab) * t);
        int aa = (a >> 24) & 0xFF;
        return (aa << 24) | (r << 16) | (g << 8) | bl;
    }

    private void header(LinearLayout root, String text) {
        TextView t = new TextView(this);
        t.setText(text.toUpperCase());
        t.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13);
        t.setTextColor(C_HEAD);
        t.setLetterSpacing(0.14f);
        t.setPadding(dp(4), dp(22), 0, dp(6));
        root.addView(t);
        View line = new View(this);
        line.setBackgroundColor(C_STROKE);
        root.addView(line, new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, dp(1)));
    }

    private LinearLayout row(View... views) {
        LinearLayout r = new LinearLayout(this);
        r.setOrientation(LinearLayout.HORIZONTAL);
        for (View v : views) {
            LinearLayout.LayoutParams lp =
                new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f);
            r.addView(v, lp);
        }
        return r;
    }

    private volatile String socLine = "";
    private int tickN = 0;

    private void tick() {
        MirrorApi.refresh(this);
        boolean on = getSharedPreferences("mirror", MODE_PRIVATE).getBoolean("enabled", true);
        if (chipGear != null) {
            chipAuto.setText("Automation " + (on ? "ON" : "OFF"));
            chipGear.setText("Gear " + gearChar(MirrorApi.gear()));
            String ac = MirrorApi.acDescribe();
            int wind = numOf(ac, "wind="), comp = numOf(ac, "comp="), temp = numOf(ac, "temp=");
            chipAc.setText((comp == 1 ? "AC ON" : "AC OFF")
                    + (wind > 0 ? " · Fan " + wind : "")
                    + (temp > 0 ? " · " + temp + "°C" : ""));
            int f = MirrorApi.folded();
            chipMirror.setText(f == 1 ? "Mirrors folded" : f == 2 ? "Mirrors open" : "Mirrors --");
            int drl = MirrorApi.drl();
            chipDrl.setText(drl == 1 ? "DRL on" : drl == 2 ? "DRL off" : "DRL --");
            String sv = "--", rv = null;
            int ei = socLine.indexOf("elec=");
            if (ei >= 0) {
                String rest = socLine.substring(ei + 5);
                int sp2 = rest.indexOf(' ');
                sv = sp2 > 0 ? rest.substring(0, sp2) : rest;
                int ri = socLine.indexOf("range=");
                if (ri >= 0) rv = socLine.substring(ri + 6).trim();
            }
            int dip = sv.indexOf('.');
            if (dip > 0) sv = sv.substring(0, dip);
            chipSoc.setText("SoC " + sv + "%" + (rv != null ? " · " + rv + " km" : ""));
            if (remoteEta != null) {
                int lmt = getSharedPreferences("mirror", MODE_PRIVATE).getBoolean("cg_on", true)
                        ? getSharedPreferences("mirror", MODE_PRIVATE).getInt("cg_thr", 60) : 100;
                double pw2 = MirrorApi.chargingPower(MainActivity.this);
                if (pw2 > 100) pw2 /= 100.0;
                int gun2 = MirrorApi.chargingGun(MainActivity.this);
                int socV = -1;
                try { socV = Integer.parseInt(sv); } catch (Exception ignored) { }
                if ((gun2 == 1 || pw2 > 0.2) && pw2 > 0.2 && socV >= 0) {
                    if (socV >= lmt) remoteEta.setText("At limit " + lmt + "% · " + String.format(java.util.Locale.US, "%.2f", pw2) + " kW");
                    else {
                        double hrs = (lmt - socV) * 82.56 / 100.0 / pw2;
                        remoteEta.setText("To " + lmt + "% · " + String.format(java.util.Locale.US, "%.2f", pw2) + " kW · about "
                                + String.format(java.util.Locale.US, "%dh %02dm", (int) hrs, Math.round((hrs % 1) * 60)));
                    }
                } else {
                    remoteEta.setText("Charging ETA -- (not charging · limit " + lmt + "%)");
                }
                if (chipEta != null) chipEta.setText(remoteEta.getText());
            }
            chipSpeed.setText("Speed " + Math.max(0, Math.round(MirrorApi.speedKmh())) + " km/h");
            int hv = MirrorApi.hvLocal();
            if (hv <= 0) hv = MirrorApi.hvFromOta(MainActivity.this);
            chipHv.setText("HV " + (hv > 0 ? hv + " V" : "--"));
            chipWin.setText(winLine.isEmpty() ? "Windows --" : winLine);
            boolean cgOn = getSharedPreferences("mirror", MODE_PRIVATE).getBoolean("cg_on", true);
            int thr = getSharedPreferences("mirror", MODE_PRIVATE).getInt("cg_thr", 60);
            chipChg.setText("Charge limit " + (cgOn ? thr + "%" : "100%"));
            double pw = MirrorApi.chargingPower(MainActivity.this);
            if (pw > 100) pw /= 100.0;
            int gun = MirrorApi.chargingGun(MainActivity.this);
            if (tunnelUrl != null) tunnelUrl.setText(Tunnel.running
                    ? (Tunnel.url.isEmpty() ? "starting… " + Tunnel.log : Tunnel.url + "\n" + Tunnel.log)
                    : "tunnel off");
            if (micLvl != null) micLvl.setText(MicLoop.isOn() ? "Mic level " + MicLoop.level() + " dBFS · NS " + MicLoop.nsState() : "Mic loop off");
            chipPow.setText("Power " + (pw >= 0 && gun == 1
                    ? String.format(java.util.Locale.US, "%.2f kW", pw) : "0.00 kW"));
            if (pw >= 0 && Math.abs(pw - lastPowLog) > 20) { lastPowLog = pw; MirrorApi.file(MainActivity.this, "POWER raw=" + pw + " -> " + (pw / 100.0) + " kW"); }
        }
        if ((tickN++ % 6) == 0) {
            new Thread(() -> { socLine = MirrorApi.socInfo(MainActivity.this); }, "soc").start();
        }
        if ((tickN % 8) == 1) {
            new Thread(() -> {
                String w = MirrorApi.winRead(MainActivity.this);
                if (w != null && w.contains("p1=")) {
                    String[] names = {"FL", "FR", "RL", "RR"};
                    StringBuilder sb = new StringBuilder("Windows");
                    String[] parts = w.split(" ");
                    for (int k = 1; k <= 4; k++) {
                        String key = "p" + k + "=";
                        for (String p2 : parts) {
                            if (p2.startsWith(key)) sb.append("  ").append(names[k - 1]).append(" ").append(p2.substring(key.length()));
                        }
                    }
                    winLine = sb.toString();
                }
            }, "win").start();
        }
        h.postDelayed(this::tick, 2000);
    }

    // ---------------- user-defined automation rules ----------------

    private boolean existsRule(int id) {
        for (Rules.Rule x : Rules.load(this)) if (x.id == id) return true;
        return false;
    }

    private void saveRule(Rules.Rule r) {
        java.util.List<Rules.Rule> all = Rules.load(this);
        boolean found = false;
        for (int i = 0; i < all.size(); i++) {
            if (all.get(i).id == r.id) { all.set(i, r); found = true; break; }
        }
        if (!found) all.add(r);
        Rules.save(this, all);
        renderRules();
    }

    private void renderRules() {
        if (rulesBox == null) return;
        rulesBox.removeAllViews();
        java.util.List<Rules.Rule> rules = Rules.load(this);
        if (rules.isEmpty()) {
            TextView t = new TextView(this);
            t.setText("No rules yet — tap + Add rule.");
            t.setTextColor(Color.parseColor("#AAAAAA"));
            t.setTextSize(TypedValue.COMPLEX_UNIT_SP, 14);
            rulesBox.addView(t);
            return;
        }
        for (final Rules.Rule r : rules) {
            LinearLayout rl = new LinearLayout(this);
            rl.setOrientation(LinearLayout.HORIZONTAL);
            rl.setGravity(android.view.Gravity.CENTER_VERTICAL);

            android.widget.Switch sw = new android.widget.Switch(this);
            sw.setChecked(r.on);
            sw.setOnCheckedChangeListener((b, c) -> {
                java.util.List<Rules.Rule> all = Rules.load(MainActivity.this);
                for (Rules.Rule x : all) if (x.id == r.id) x.on = c;
                Rules.save(MainActivity.this, all);
            });
            rl.addView(sw);

            TextView tv = new TextView(this);
            tv.setText(r.describe());
            tv.setTextColor(Color.WHITE);
            tv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 14);
            tv.setPadding(12, 10, 12, 10);
            tv.setOnClickListener(v -> ruleDialog(r));
            rl.addView(tv, new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f));

            Button del = new Button(this);
            del.setText("✕");
            del.setOnClickListener(v -> {
                java.util.List<Rules.Rule> all = Rules.load(MainActivity.this);
                java.util.List<Rules.Rule> keep = new java.util.ArrayList<>();
                for (Rules.Rule x : all) if (x.id != r.id) keep.add(x);
                Rules.save(MainActivity.this, keep);
                renderRules();
            });
            rl.addView(del);
            rulesBox.addView(rl);
        }
    }

    private void addRuleDialog() {
        Rules.Rule r = new Rules.Rule();
        r.id = Rules.nextId(Rules.load(this));
        ruleDialog(r);
    }

    private static class CondRow {
        android.widget.Spinner trg;
        android.widget.EditText val;
        View row;
    }

    private void addCondRow(final LinearLayout box, Rules.Cond c, final java.util.List<CondRow> rows) {
        final LinearLayout rl = new LinearLayout(this);
        rl.setOrientation(LinearLayout.HORIZONTAL);
        rl.setGravity(android.view.Gravity.CENTER_VERTICAL);

        final android.widget.Spinner s = new android.widget.Spinner(this);
        android.widget.ArrayAdapter<String> ta = new android.widget.ArrayAdapter<>(this,
                android.R.layout.simple_spinner_item, Rules.TRG_LABELS);
        ta.setDropDownViewResource(android.R.layout.simple_spinner_dropdown_item);
        s.setAdapter(ta);
        s.setSelection(Rules.trgIndex(c.trg));

        final android.widget.EditText v = new android.widget.EditText(this);
        v.setInputType(android.text.InputType.TYPE_CLASS_TEXT);
        v.setText(prefillCond(c));

        final Runnable hint = () -> {
            String tk = Rules.TRG_KEYS[s.getSelectedItemPosition()];
            if (tk.equals("speed_above") || tk.equals("speed_below")) v.setHint("km/h, e.g. 80");
            else if (tk.equals("time")) v.setHint("HH:MM [1234567]  (1=Mon … 7=Sun)");
            else v.setHint("(no value)");
        };
        s.setOnItemSelectedListener(new android.widget.AdapterView.OnItemSelectedListener() {
            public void onItemSelected(android.widget.AdapterView<?> p, View view, int pos, long id) { hint.run(); }
            public void onNothingSelected(android.widget.AdapterView<?> p) { }
        });
        hint.run();

        Button x = new Button(this);
        x.setText("✕");
        final CondRow holder = new CondRow();
        holder.trg = s;
        holder.val = v;
        holder.row = rl;
        rows.add(holder);
        x.setOnClickListener(view -> {
            box.removeView(rl);
            rows.remove(holder);
        });

        rl.addView(s, new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f));
        rl.addView(v, new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f));
        rl.addView(x, new LinearLayout.LayoutParams(LinearLayout.LayoutParams.WRAP_CONTENT,
                LinearLayout.LayoutParams.WRAP_CONTENT));
        box.addView(rl);
    }

    private static class ActRow {
        android.widget.Spinner act;
        android.widget.EditText val;
        android.widget.EditText delay;
        View row;
    }

    private void addActRow(final LinearLayout box, Rules.Act a, final java.util.List<ActRow> rows) {
        final LinearLayout rl = new LinearLayout(this);
        rl.setOrientation(LinearLayout.HORIZONTAL);
        rl.setGravity(android.view.Gravity.CENTER_VERTICAL);

        final android.widget.Spinner s = new android.widget.Spinner(this);
        android.widget.ArrayAdapter<String> aa = new android.widget.ArrayAdapter<>(this,
                android.R.layout.simple_spinner_item, Rules.ACT_LABELS);
        aa.setDropDownViewResource(android.R.layout.simple_spinner_dropdown_item);
        s.setAdapter(aa);
        s.setSelection(Rules.actIndex(a.act));

        final android.widget.EditText v = new android.widget.EditText(this);
        v.setInputType(android.text.InputType.TYPE_CLASS_TEXT);
        v.setText(prefillAct(a));

        final android.widget.EditText d = new android.widget.EditText(this);
        d.setInputType(android.text.InputType.TYPE_CLASS_NUMBER);
        d.setHint("+s");
        d.setText(a.delay > 0 ? String.valueOf(a.delay) : "");

        final Runnable hint = () -> {
            String ak = Rules.ACT_KEYS[s.getSelectedItemPosition()];
            if (ak.equals("ac_auto") || ak.equals("ac_on")) v.setHint("°C");
            else if (ak.equals("seat")) v.setHint("pos lvl");
            else if (ak.equals("win")) v.setHint("pos %");
            else if (ak.equals("pano")) v.setHint("out mode");
            else if (ak.equals("mcu")) v.setHint("0/1");
            else v.setHint("value");
        };
        s.setOnItemSelectedListener(new android.widget.AdapterView.OnItemSelectedListener() {
            public void onItemSelected(android.widget.AdapterView<?> p, View view, int pos, long id) { hint.run(); }
            public void onNothingSelected(android.widget.AdapterView<?> p) { }
        });
        hint.run();

        Button x = new Button(this);
        x.setText("✕");
        final ActRow holder = new ActRow();
        holder.act = s;
        holder.val = v;
        holder.delay = d;
        holder.row = rl;
        rows.add(holder);
        x.setOnClickListener(view -> {
            box.removeView(rl);
            rows.remove(holder);
        });

        rl.addView(s, new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1.3f));
        rl.addView(v, new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f));
        rl.addView(d, new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 0.6f));
        rl.addView(x, new LinearLayout.LayoutParams(LinearLayout.LayoutParams.WRAP_CONTENT,
                LinearLayout.LayoutParams.WRAP_CONTENT));
        box.addView(rl);
    }

    private void ruleDialog(final Rules.Rule r) {
        final LinearLayout lay = new LinearLayout(this);
        lay.setOrientation(LinearLayout.VERTICAL);
        lay.setPadding(48, 24, 48, 16);

        lay.addView(label("When (combine conditions with):"));
        final android.widget.Spinner logic = new android.widget.Spinner(this);
        android.widget.ArrayAdapter<String> la = new android.widget.ArrayAdapter<>(this,
                android.R.layout.simple_spinner_item, new String[]{"ALL of these (AND)", "ANY of these (OR)"});
        la.setDropDownViewResource(android.R.layout.simple_spinner_dropdown_item);
        logic.setAdapter(la);
        logic.setSelection("or".equals(r.logic) ? 1 : 0);
        lay.addView(logic);

        final LinearLayout condBox = new LinearLayout(this);
        condBox.setOrientation(LinearLayout.VERTICAL);
        lay.addView(condBox);
        final java.util.List<CondRow> rows = new java.util.ArrayList<>();
        for (Rules.Cond c : r.conds) addCondRow(condBox, c, rows);
        if (r.conds.isEmpty()) addCondRow(condBox, new Rules.Cond(), rows);

        Button addCond = new Button(this);
        addCond.setText("+ Add condition");
        addCond.setOnClickListener(v -> addCondRow(condBox, new Rules.Cond(), rows));
        lay.addView(addCond);

        lay.addView(label("Delay before acting (seconds, 0 = now):"));
        final android.widget.EditText delay = new android.widget.EditText(this);
        delay.setInputType(android.text.InputType.TYPE_CLASS_NUMBER);
        delay.setHint("0");
        delay.setText(r.delay > 0 ? String.valueOf(r.delay) : "");
        lay.addView(delay);

        lay.addView(label("Then (one or more actions, each with its own delay):"));
        final LinearLayout actBox = new LinearLayout(this);
        actBox.setOrientation(LinearLayout.VERTICAL);
        lay.addView(actBox);
        final java.util.List<ActRow> actRows = new java.util.ArrayList<>();
        for (Rules.Act a : r.acts) addActRow(actBox, a, actRows);
        if (r.acts.isEmpty()) addActRow(actBox, new Rules.Act(), actRows);

        Button addAct = new Button(this);
        addAct.setText("+ Add action");
        addAct.setOnClickListener(v -> addActRow(actBox, new Rules.Act(), actRows));
        lay.addView(addAct);

        android.app.AlertDialog.Builder b = new android.app.AlertDialog.Builder(this)
                .setTitle("Automation rule")
                .setView(new ScrollView(this) {{ addView(lay); }})
                .setPositiveButton("Save", null)
                .setNegativeButton("Cancel", null);
        if (existsRule(r.id)) b.setNeutralButton("Delete", (d, w) -> {
            java.util.List<Rules.Rule> all = Rules.load(this);
            java.util.List<Rules.Rule> keep = new java.util.ArrayList<>();
            for (Rules.Rule x : all) if (x.id != r.id) keep.add(x);
            Rules.save(this, keep);
            renderRules();
        });
        final android.app.AlertDialog dlg = b.create();
        dlg.setOnShowListener(d -> dlg.getButton(android.app.AlertDialog.BUTTON_POSITIVE)
                .setOnClickListener(v -> {
                    try {
                        Rules.Rule nr = new Rules.Rule();
                        nr.id = r.id;
                        nr.on = true;
                        nr.logic = logic.getSelectedItemPosition() == 1 ? "or" : "and";
                        nr.delay = delay.getText().toString().trim().isEmpty() ? 0
                                : Integer.parseInt(delay.getText().toString().trim());
                        if (nr.delay < 0 || nr.delay > 86400) throw new IllegalArgumentException("delay 0..86400 s");
                        for (CondRow cr : rows) {
                            Rules.Cond c = new Rules.Cond();
                            c.trg = Rules.TRG_KEYS[cr.trg.getSelectedItemPosition()];
                            parseCond(c, cr.val.getText().toString());
                            nr.conds.add(c);
                        }
                        if (nr.conds.isEmpty()) throw new IllegalArgumentException("add at least one condition");
                        for (ActRow ar : actRows) {
                            Rules.Act a = new Rules.Act();
                            a.act = Rules.ACT_KEYS[ar.act.getSelectedItemPosition()];
                            parseAction(a, ar.val.getText().toString());
                            String dt = ar.delay.getText().toString().trim();
                            a.delay = dt.isEmpty() ? 0 : Integer.parseInt(dt);
                            if (a.delay < 0 || a.delay > 86400) throw new IllegalArgumentException("action delay 0..86400 s");
                            nr.acts.add(a);
                        }
                        if (nr.acts.isEmpty()) throw new IllegalArgumentException("add at least one action");
                        saveRule(nr);
                        dlg.dismiss();
                    } catch (Throwable t) {
                        out.setText("bad value: " + t.getMessage());
                    }
                }));
        dlg.show();
        // keep the keyboard down until a field is tapped, and let the dialog shrink above it
        dlg.getWindow().setSoftInputMode(
                android.view.WindowManager.LayoutParams.SOFT_INPUT_STATE_HIDDEN
                        | android.view.WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE);
        lay.setFocusableInTouchMode(true);
        lay.requestFocus();
    }

    private TextView label(String s) {
        TextView t = new TextView(this);
        t.setText(s);
        t.setTextColor(Color.WHITE);
        t.setTextSize(TypedValue.COMPLEX_UNIT_SP, 15);
        t.setPadding(0, 12, 0, 0);
        return t;
    }

    private String prefillCond(Rules.Cond c) {
        if (c.trg.equals("speed_above") || c.trg.equals("speed_below")) return String.valueOf(c.v1);
        if (c.trg.equals("time")) return String.format("%02d:%02d", c.v1 / 60, c.v1 % 60) + (c.v2 == 0 ? "" : " " + daysString(c.v2));
        return "";
    }

    private String prefillAct(Rules.Act a) {
        if (a.act.equals("ac_auto") || a.act.equals("ac_on")) return String.valueOf(a.a1);
        if (a.act.equals("seat") || a.act.equals("win") || a.act.equals("pano")) return a.a1 + " " + a.a2;
        if (a.act.equals("mcu")) return String.valueOf(a.a1);
        return "";
    }

    private static String daysString(int mask) {
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < 7; i++) if ((mask & (1 << i)) != 0) sb.append(i + 1);
        return sb.toString();
    }

    private void parseCond(Rules.Cond c, String s) {
        s = s.trim();
        if (c.trg.equals("speed_above") || c.trg.equals("speed_below")) {
            c.v1 = Integer.parseInt(s.trim());
            if (c.v1 < 0) throw new IllegalArgumentException("speed must be >= 0");
        } else if (c.trg.equals("time")) {
            String[] p = s.split("\\s+");
            String[] hm = p[0].split(":");
            int hh = Integer.parseInt(hm[0]), mm = Integer.parseInt(hm[1]);
            if (hh < 0 || hh > 23 || mm < 0 || mm > 59) throw new IllegalArgumentException("bad time");
            c.v1 = hh * 60 + mm;
            c.v2 = 0;
            if (p.length > 1) {
                for (char ch : p[1].toCharArray()) {
                    int d = ch - '0';
                    if (d < 1 || d > 7) throw new IllegalArgumentException("days 1..7");
                    c.v2 |= 1 << (d - 1);
                }
            }
        } else {
            c.v1 = 0;
            c.v2 = 0;
        }
    }

    private void parseAction(Rules.Act a, String s) {
        s = s.trim();
        switch (a.act) {
            case "ac_auto":
            case "ac_on":
                a.a1 = Integer.parseInt(s);
                if (a.a1 < 16 || a.a1 > 32) throw new IllegalArgumentException("temp 16..32");
                break;
            case "seat":
                parsePair(a, s);
                if (a.a1 < 1 || a.a1 > 2 || a.a2 < 1 || a.a2 > 3) throw new IllegalArgumentException("seat pos 1..2 level 1..3");
                break;
            case "win":
                parsePair(a, s);
                if (a.a1 < 0 || a.a1 > 4 || a.a2 < 0 || a.a2 > 100) throw new IllegalArgumentException("win pos 0..4 pct 0..100");
                break;
            case "pano":
                parsePair(a, s);
                break;
            case "mcu":
                a.a1 = Integer.parseInt(s);
                break;
            default:
                a.a1 = 0;
                a.a2 = 0;
        }
    }

    private static void parsePair(Rules.Act a, String s) {
        String[] p = s.split("\\s+");
        if (p.length < 2) throw new IllegalArgumentException("need two numbers");
        a.a1 = Integer.parseInt(p[0]);
        a.a2 = Integer.parseInt(p[1]);
    }

    private String chargeLimitLabel() {
        return "Charge limit: " + getSharedPreferences("mirror", MODE_PRIVATE).getInt("cg_thr", 60) + "%";
    }

    private void chargeLimitDialog() {
        final android.widget.EditText et = new android.widget.EditText(this);
        et.setInputType(android.text.InputType.TYPE_CLASS_NUMBER);
        et.setText(String.valueOf(getSharedPreferences("mirror", MODE_PRIVATE).getInt("cg_thr", 60)));
        new android.app.AlertDialog.Builder(this)
            .setTitle("Stop charging at SoC %")
            .setView(et)
            .setPositiveButton("Save", (d, w) -> {
                try {
                    int v = Integer.parseInt(et.getText().toString().trim());
                    if (v < 10 || v > 100) throw new NumberFormatException();
                    getSharedPreferences("mirror", MODE_PRIVATE).edit().putInt("cg_thr", v).putLong("cg_last", 0L).apply();
                    if (chargeLimitBtn != null) chargeLimitBtn.setText(chargeLimitLabel());
                    out.setText("Charge limit = " + v + "%");
                } catch (Exception e) {
                    out.setText("bad percent (10..100)");
                }
            })
            .setNegativeButton("Cancel", null)
            .show();
    }

    private Button button(String label, final Runnable action) {
        Button b = new Button(this);
        b.setText(label);
        b.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13);
        b.setAllCaps(false);
        b.setTextColor(C_TEXT);
        b.setBackground(rrect(C_BTN, C_STROKE));
        b.setStateListAnimator(null);
        b.setPadding(dp(6), dp(8), dp(6), dp(8));
        b.setOnClickListener(v -> action.run());
        return b;
    }
    @Override
    protected void onActivityResult(int req, int res, android.content.Intent data) {
        super.onActivityResult(req, res, data);
        if (req == 77 && res == RESULT_OK && data != null && data.getData() != null) {
            try {
                java.io.InputStream in = getContentResolver().openInputStream(data.getData());
                java.io.FileOutputStream fo = new java.io.FileOutputStream(new java.io.File(getFilesDir(), "bg_photo.jpg"));
                byte[] b = new byte[1 << 16];
                int n;
                while ((n = in.read(b)) > 0) fo.write(b, 0, n);
                fo.close();
                in.close();
                getSharedPreferences("mirror", MODE_PRIVATE).edit().putBoolean("bg_custom", true).apply();
                recreate();
            } catch (Throwable t) {
                out.setText("bg err " + t);
            }
        }
    }

}
