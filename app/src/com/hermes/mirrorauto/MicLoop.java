package com.hermes.mirrorauto;

import android.media.AudioFormat;
import android.media.AudioManager;
import android.media.AudioRecord;
import android.media.AudioTrack;
import android.media.MediaRecorder;

/** Loops the built-in mic into the speakers, with a 5-band peaking EQ, master gain and a soft limiter. */
public final class MicLoop {
    private static final int FS = 48000;
    private static final int BANDS = 5;
    private static final double[] FREQ = {80, 250, 1000, 4000, 10000};
    private static final double Q = 1.2;

    private static volatile boolean on;
    private static volatile double[] bandDb = {0, 0, 0, 0, 0};
    private static volatile float gain = 1f;
    private static volatile int levelDbfs = -100;
    private static volatile boolean ns;
    private static volatile float echoMix = 0f, echoFb = 0.35f;
    private static volatile boolean gate;
    private static volatile double gateThr = Math.pow(10, -45 / 20.0);
    public static void setGate(boolean v) { gate = v; }
    public static void setGateThrDb(int db) { gateThr = Math.pow(10, db / 20.0); }
    private static volatile boolean afc;
    private static volatile boolean aecOn;
    private static final int AEC_M = 512;
    public static void setAec(boolean v) { aecOn = v; }
    public static void setAfc(boolean v) { afc = v; }
    private static volatile android.media.AudioDeviceInfo dev;
    public static void setDevice(android.media.AudioDeviceInfo d) { dev = d; }
    private static final int ECHO_D = 8640; // ~180 ms at 48 kHz
    private static volatile String nsState = "off";
    private static Thread thread;
    public static volatile java.util.function.Consumer<String> logger;

    public static void setNs(boolean v) {
        ns = v;
    }

    public static String nsState() {
        return nsState;
    }

    private MicLoop() {
    }

    public static void setBands(int d0, int d1, int d2, int d3, int d4) {
        bandDb = new double[] {d0, d1, d2, d3, d4};
    }

    public static void setEcho(float mix, float fb) {
        echoMix = Math.max(0f, Math.min(1f, mix));
        echoFb = Math.max(0f, Math.min(0.8f, fb));
    }

    public static void setGain(float g) {
        gain = Math.max(0f, Math.min(4f, g));
    }

    public static int level() {
        return levelDbfs;
    }

    public static boolean isOn() {
        return on;
    }

    private static final class Biquad {
        double b0 = 1, b1, b2, a1, a2;
        double x1, x2, y1, y2;

        void peak(double f, double db, double q) {
            double a = Math.pow(10, db / 40);
            double w0 = 2 * Math.PI * f / FS;
            double alpha = Math.sin(w0) / (2 * q);
            double c = Math.cos(w0);
            double b0n = 1 + alpha * a, b1n = -2 * c, b2n = 1 - alpha * a;
            double a0n = 1 + alpha / a, a1n = -2 * c, a2n = 1 - alpha / a;
            b0 = b0n / a0n;
            b1 = b1n / a0n;
            b2 = b2n / a0n;
            a1 = a1n / a0n;
            a2 = a2n / a0n;
        }

        double run(double x) {
            double y = b0 * x + b1 * x1 + b2 * x2 - a1 * y1 - a2 * y2;
            x2 = x1;
            x1 = x;
            y2 = y1;
            y1 = y;
            return y;
        }
    }

    private static double goertzel(double[] b, int n, double f) {
        double coeff = 2 * Math.cos(2 * Math.PI * f / FS);
        double s1 = 0, s2 = 0;
        for (int i = 0; i < n; i++) {
            double s0 = b[i] + coeff * s1 - s2;
            s2 = s1;
            s1 = s0;
        }
        return s1 * s1 + s2 * s2 - coeff * s1 * s2;
    }

    /** Returns >0 = new notch frequency, -1 = release, 0 = no change. */
    private static double afcAnalyze(double[] blk, double[] st) {
        int n = blk.length;
        double sum = 0, rms = 0, best = 0, bestF = 0;
        int cnt = 0;
        for (double f = 400; f <= 6000; f *= 1.06) {
            double m = goertzel(blk, n, f);
            sum += m;
            cnt++;
            if (m > best) { best = m; bestF = f; }
        }
        for (double v : blk) rms += v * v;
        rms = Math.sqrt(rms / n);
        boolean sus = rms > 0.003 && best > 8 * (sum / cnt);
        if (sus) {
            if (st[0] > 0 && Math.abs(bestF - st[0]) / st[0] < 0.06) st[1]++;
            else { st[1] = 1; st[0] = bestF; }
            st[0] = bestF;
            st[2] = 0;
            if (st[1] >= 3) {
                st[1] = 0;
                if (st[3] <= 0 || Math.abs(st[3] - bestF) / st[3] > 0.06) {
                    st[3] = bestF;
                    return bestF;
                }
            }
        } else {
            st[1] = 0;
            st[2]++;
            if (st[2] > 30 && st[3] > 0) {
                st[3] = 0;
                return -1;
            }
        }
        return 0;
    }

    public static synchronized void start() {
        if (on) return;
        on = true;
        thread = new Thread(() -> {
            int min = AudioRecord.getMinBufferSize(FS, AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT);
            if (min <= 0) min = 4096;
            AudioRecord rec = null;
            AudioTrack trk = null;
            android.media.audiofx.NoiseSuppressor noise = null;
            android.media.audiofx.AcousticEchoCanceler aec = null;
            try {
                rec = new AudioRecord.Builder()
                        .setAudioSource(MediaRecorder.AudioSource.MIC)
                        .setAudioFormat(new AudioFormat.Builder().setSampleRate(FS)
                                .setEncoding(AudioFormat.ENCODING_PCM_16BIT)
                                .setChannelMask(AudioFormat.CHANNEL_IN_MONO).build())
                        .setBufferSizeInBytes(min)
                        .build();
                trk = new AudioTrack.Builder()
                        .setAudioAttributes(new android.media.AudioAttributes.Builder()
                                .setUsage(android.media.AudioAttributes.USAGE_MEDIA)
                                .setContentType(android.media.AudioAttributes.CONTENT_TYPE_MUSIC).build())
                        .setAudioFormat(new AudioFormat.Builder().setSampleRate(FS)
                                .setEncoding(AudioFormat.ENCODING_PCM_16BIT)
                                .setChannelMask(AudioFormat.CHANNEL_OUT_MONO).build())
                        .setBufferSizeInBytes(min)
                        .setTransferMode(AudioTrack.MODE_STREAM)
                        .setPerformanceMode(AudioTrack.PERFORMANCE_MODE_LOW_LATENCY)
                        .build();
                rec.startRecording();
                android.media.AudioDeviceInfo d0 = dev;
                if (d0 != null) trk.setPreferredDevice(d0);
                trk.play();
                if (ns) {
                    nsState = "aecAvail=" + android.media.audiofx.AcousticEchoCanceler.isAvailable();
                    try {
                        aec = android.media.audiofx.AcousticEchoCanceler.create(rec.getAudioSessionId());
                        if (aec != null) { aec.setEnabled(true); nsState += " aec=" + aec.getEnabled(); }
                        else nsState += " aec=null";
                    } catch (Throwable t) {
                        nsState += " aecERR";
                    }
                    try {
                        noise = android.media.audiofx.NoiseSuppressor.create(rec.getAudioSessionId());
                        nsState += " ns=" + (noise == null ? "null" : noise.getEnabled());
                    } catch (Throwable t) {
                        nsState += " nsERR";
                    }
                } else {
                    nsState = "off";
                }
                byte[] data = new byte[Math.min(min, 1024)];
                Biquad[] f = new Biquad[BANDS];
                for (int i = 0; i < BANDS; i++) f[i] = new Biquad();
                double[] last = {999, 999, 999, 999, 999};
                double peak = 0;
                int buffers = 0;
                double[] echoBuf = new double[ECHO_D];
                int echoPos = 0;
                double env = 0, gs = 1;
                double[] blk = new double[2048];
                int bpos = 0;
                Biquad notch = new Biquad();
                double[] st = new double[4];
                double[] aecW = new double[AEC_M];
                double[] aecRef = new double[AEC_M];
                int aecPos = 0;
                double aecPow = 1e-4;
                int aecCnt = 0;
                while (on) {
                    int n = rec.read(data, 0, data.length);
                    if (n <= 0) continue;
                    double[] cur = bandDb;
                    for (int i = 0; i < BANDS; i++) {
                        if (cur[i] != last[i]) {
                            f[i].peak(FREQ[i], cur[i], Q);
                            last[i] = cur[i];
                        }
                    }
                    float g = gain;
                    for (int k = 0; k + 1 < n; k += 2) {
                        int s = (data[k] & 0xff) | (data[k + 1] << 8);
                        double x = s / 32768.0;
                        for (int i = 0; i < BANDS; i++) x = f[i].run(x);
                        if (aecOn) {
                            double est = 0;
                            for (int i = 0; i < AEC_M; i++) {
                                int idx = aecPos - i - 1;
                                if (idx < 0) idx += AEC_M;
                                est += aecW[i] * aecRef[idx];
                            }
                            double res = x - est;
                            if (Double.isNaN(res) || Double.isInfinite(res) || Math.abs(res) > 1.5 * Math.abs(x) + 0.01) {
                                // diverging filter: softly shrink the weights instead of hard resetting
                                for (int i = 0; i < AEC_M; i++) aecW[i] *= 0.5;
                                res = x;
                            }
                            double micP = x * x, estP = est * est;
                            if (micP < 3.0 * estP + 1e-6 && (aecCnt++ & 7) == 0) {
                                double ak = 0.02 * res / (aecPow + 1e-6);
                                for (int i = 0; i < AEC_M; i++) {
                                    int idx = aecPos - i - 1;
                                    if (idx < 0) idx += AEC_M;
                                    aecW[i] += ak * aecRef[idx];
                                }
                            }
                            x = res;
                        }
                        if (afc) {
                            blk[bpos++] = x;
                            if (bpos >= blk.length) {
                                bpos = 0;
                                double fr = afcAnalyze(blk, st);
                                if (fr > 0) {
                                    notch.peak(fr, -15, 8);
                                    java.util.function.Consumer<String> lg = logger;
                                    if (lg != null) lg.accept("AFC notch f=" + (int) fr);
                                } else if (fr < 0) {
                                    notch.peak(1000, 0, 1);
                                    java.util.function.Consumer<String> lg = logger;
                                    if (lg != null) lg.accept("AFC notch released");
                                }
                            }
                            x = notch.run(x);
                        }
                        x *= g;
                        if (gate) {
                            double ax0 = Math.abs(x);
                            env = ax0 > env ? ax0 : env * 0.9997;
                            double target = env < gateThr ? 0.12 : 1.0;
                            gs += (target - gs) * 0.002;
                            x *= gs;
                        }
                        if (echoMix > 0) {
                            double d = echoBuf[echoPos];
                            echoBuf[echoPos] = x + echoFb * d;
                            if (++echoPos >= ECHO_D) echoPos = 0;
                            x += echoMix * d;
                        }
                        if (x > 0.95) x = 0.95 + 0.05 * Math.tanh((x - 0.95) / 0.05);
                        else if (x < -0.95) x = -(0.95 + 0.05 * Math.tanh((-x - 0.95) / 0.05));
                        double ax = Math.abs(x);
                        if (ax > peak) peak = ax;
                        int os = (int) Math.round(x * 32767.0);
                        if (aecOn) {
                            aecRef[aecPos] = x;
                            if (++aecPos >= AEC_M) aecPos = 0;
                            aecPow = aecPow * 0.999 + 0.001 * x * x;
                        }
                        if (os > 32767) os = 32767;
                        if (os < -32768) os = -32768;
                        data[k] = (byte) (os & 0xff);
                        data[k + 1] = (byte) ((os >> 8) & 0xff);
                    }
                    int w = trk.write(data, 0, n);
                    if ((++buffers % 40) == 0) {
                        java.util.function.Consumer<String> lg = logger;
                        if (lg != null) lg.accept("n=" + n + " lvl=" + levelDbfs + " ns=" + nsState + " rec=" + rec.getRecordingState() + " trk=" + trk.getPlayState() + " w=" + w);
                    }
                    levelDbfs = peak < 1e-5 ? -100 : (int) Math.round(20 * Math.log10(peak));
                    if (levelDbfs > 0) levelDbfs = 0;
                    peak *= 0.85;
                }
            } catch (Throwable ignored) {
            } finally {
                try { if (rec != null) { rec.stop(); rec.release(); } } catch (Throwable ignored) { }
                try { if (trk != null) { trk.stop(); trk.release(); } } catch (Throwable ignored) { }
                try { if (noise != null) noise.release(); } catch (Throwable ignored) { }
                try { if (aec != null) aec.release(); } catch (Throwable ignored) { }
                levelDbfs = -100;
            }
        }, "micloop");
        thread.start();
    }

    public static synchronized void stop() {
        on = false;
    }
}
