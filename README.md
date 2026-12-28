# BYD Control
<a href="https://www.buymeacoffee.com/diamondlim88" target="_blank"><img src="https://cdn.buymeacoffee.com/buttons/v2/default-violet.png" alt="Support My Work" style="height: 60px !important;width: 217px !important;" ></a>

A single Android app for the **BYD Sealion 7 (DiLink 5)** head unit. It replaces the old
*MirrorAuto* app and absorbs *MicFix*.

It puts the car's commonly used controls in one place — AC and seat ventilation, automation
rules, charging guard, mirror/window shortcuts, a live status dashboard — and adds a few
things BYD's own UI doesn't do (DiKey panel LED colours following the gear, reverse ambient
warning, charge-current limit).

```
+-----------------------------------------------------------+
|  BYD Control                         [status list]  TABS   |
|  Gear P   AC ON · Fan 1 · 23°C    +---------------+  AC   |
|  Charging 3.59 kW  SoC 56% · 301  |  page content |  Main |
|  HV 563 V   Windows FL0 FR0 ...   |               |  ...  |
+-----------------------------------------------------------+
```

## Install

1. Enable ADB on the head unit (wireless ADB, port 5555).
2. `adb install -r -g BYDControl.apk`
3. Open **BYD Control**. Grant nothing extra — all BYD permissions are declared in the manifest
   and granted at install time (`-g`).

The APK is at the repo root (`BYDControl.apk`); the phone app is `CarRemote.apk`.

## Tabs

| Tab | What it does |
|-----|--------------|
| **AC** | AC power (Fan only / Auto 24 / Off), temperature −/+, fan −/+, Max cool, Recirc, front & rear defrost, seat ventilation for **driver and passenger** (Off / Low / High). |
| **Main** | Automation master switch, charge limit (threshold + on/off), **MIC FIX** button, window presets for all four windows (0/10/30/50/100 %). |
| **Rules** | Your own automation rules. A rule = trigger(s) combined with **AND / OR**, an optional hold delay, then one or more actions each with its own delay. Triggers: gear P/R/N/D/S/M, gear ≠ P, power on, indicator L/R/any, speed above/below, time, AVM open. Actions: fold, unfold, fan only, AC auto, AC off, temp ±, fan ±, max cool, recirc, defrost, comp on/off, AC on, seat vent, DRL on/off, windows, sunroof, AVM, MCU power, volume, media, ICC/LKA/ELKA, … |
| **Auto** | Parked and Driving switches side by side: Parked — fold, fan only, seat off, DRL off, close windows. Driving — unfold, AC auto 24, seat on, DRL on, AVM auto on slow. Below: mirror fold/unfold. |
| **Remote** | The CarRemote panel: stop/start charging, AC charge-current limit 6/8/10/16 A/MAX, set the SoC stop threshold, charge-limit on/off, run the charge guard now, and read status. Talks to the app's own HTTP API. |
| **BYD** | Shortcuts to BYD's system apps (Vehicle Settings, My Car, AC/HVAC, Scene Mode, File Manager, Engineer Mode, Assistant, Karaoke) and a way back. |
| **Apps** | Grid of every launcher app installed on the head unit (icon + name, tap to launch). |
| **Theme** | Accent colour (Gold/Teal/Blue/Green/Red/Purple/Pink); separate **tab**, **panel** and **card** opacity sliders; background photo is a blurred studio shot of the car. |

## Live status (left column)

- **Automation** ON/OFF
- **Gear** P / R / N / D / M / S
- **AC** ON/OFF · Fan level · cabin temperature (°C)
- **Mirrors** folded / open
- **DRL** on / off
- **Speed** km/h
- **HV** pack voltage (V) — comes from the motor-MCU push, so it appears once the car is awake;
  shows `--` while the unit is parked/asleep (a real reading is ~563 V)
- **Windows** FL / FR / RL / RR open %
- **Charge limit** threshold %, or `100%` when the limit is switched off
- **Power** charging power in kW, `0.00 kW` when the gun is not plugged in
- **SoC** % · range km

Messages from actions (e.g. `rc=0`, MIC FIX result) print at the bottom of that column.

## HTTP API (Remote / automation)

The app listens on port **8088**, token `hermes123` (`?token=hermes123`):

- `GET /status` — SoC, power, gun, AC limit, charge limit, HV
- `GET /aclimit?value=1..5` — AC charge current 6/8/10/16 A/MAX
- `GET /limit?thr=N` — charge-guard stop SoC %
- `GET /limit/on?val=0|1`
- `GET /stop`, `GET /start` — stop / resume charging by moving the charge schedule
- `GET /guard?thr=N&reset=1` — run one charge-guard pass
- `GET /chginfo`, `GET /soc`

## Notes & known limits

- **Parking radar distances** (`BYDAutoRadarDevice`) return zeros on this car, so the
  distance-driven reverse warning is not available; the reverse ambient blink only fires on
  gear R today.
- **Ambient light**: controlled with `BYDAutoSettingDevice.setIALColor(area, colour, source)`
  (areas 1–3, source 0); red is colour index 104, purple is 5. The no-arg getters don't exist
  at runtime — use `getIALColor(area)`.
- **DiKey panel LED gear colours**: on a gear change the app touches `scene_light_config`
  (Room invalidation) and calls `n3.c1(0xDEC, fan, "official:ac:listener")` so the active-scene
  panel sync runs from any screen.
- **MIC FIX** force-stops and restarts `com.byd.sing` over USB adb to bring back the USB mic.
- Full screen, custom icon, background image.


## Link tab — remote access without Tailscale

No account, no server: the app runs **cloudflared** (Cloudflare Quick Tunnel) itself.

- `cloudflared` (arm64) + **PRoot** + `libtalloc`/`libandroid-shmem` + a `resolv.conf` (`nameserver 1.1.1.1`)
  + an Android CA bundle are bundled as assets and extracted on first use. PRoot bind-mounts the resolv.conf
  over `/etc/resolv.conf` (Android has none and apps can't bind port 53) and `SSL_CERT_FILE` points at the CA
  bundle, so the Go binary resolves and verifies TLS.
- The **pairing code** (10 hex chars) is generated once and kept in prefs — it survives app restarts. The QR
  encodes `bydctl://pair?code=<code>`.
- Each tunnel start yields a new `https://<random>.trycloudflare.com` URL; the app publishes
  `{url, token}` to `https://ntfy.sh/<code>` and re-posts every 2 min. The phone looks the code up and follows
  the URL, so the QR/code never changes. Reinstall → new code → re-link once.
- Read the current URL from any browser: `https://ntfy.sh/<code>`.

## CarRemote — phone app (`CarRemote.apk`)

- SoC hero card, status rows (charging kW, ETA, charge limit, AC current, HV), Stop/Start, AC current 6A…MAX,
  charge-limit **slider** (40–100 %), guard.
- ⚙ holds host/port/token, **Link code + Link**, **Scan** (camera → QR → code), accent colour (6 dots).
- Plain LAN: set host to the head unit IP (port 8088). Remote: Link/Scan — host becomes the tunnel host and
  the app uses https. On a link error it re-resolves the code from ntfy automatically.
- Source: `carremote/` (build with `carremote/build.sh`, needs `zxing.jar` in the repo root).

## Mic → speakers (Main tab)

- `Mic to speakers` loop (48 kHz mono, low-latency AudioTrack) with **5-band peaking EQ** (80/250/1k/4k/10k Hz
  ±12 dB), master gain 0–300 %, **echo** slider, **noise gate** with threshold slider (−70…−30 dB),
  **auto feedback notch** (Goertzel 400 Hz–6 kHz → −15 dB notch, auto release), live level meter (dBFS),
  and a **speaker picker** (Audiotrack `setPreferredDevice` across the 16 `TYPE_BUS` BYD outputs).
- Not available on this head unit: hardware `NoiseSuppressor`/`AcousticEchoCanceler` (avail=false),
  `VOICE_COMMUNICATION` source (silent). Software AEC (NLMS) was tried and removed.
- Phone-call-grade echo cancellation is inside BYD's voice stack and not reachable from apps.

## Other

- Charge limit slider, charging ETA (≈82.56 kWh pack) on the status list and Remote tab, Power in kW from
  `getChargingPower` (scale normalised), HV pack V from the motor-MCU push (~563–577 V).
- Theme: accent, separate tab/panel/card opacity, **Pick photo / Reset** for the background image (stored in
  app files as `bg_photo.jpg`).
- Seat vent: driver (pos 1) and passenger (pos 2). AC page with seat vent rows.

## Build

    bash build.sh

Needs Android SDK build-tools (aapt2, d8, zipalign, apksigner), `full.jar` (BYD SDK stubs,
included), `zxing.jar` (included), `app/assets/` (cloudflared arm64, proot.bin, loader.bin,
libtalloc.so.2, libandroid-shmem.so, resolv.conf, cacerts.pem — not all committed) and `BydAutoService.apk` (pull from the head unit:
`/system/app/BydAutoService/BydAutoService.apk`; its dex becomes `classes2.dex` — not included).
The keystore path/key password are at the top of `build.sh`; swap in your own keystore.
https://buymeacoffee.com/diamondlim88
