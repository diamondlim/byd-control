# BYD Control

Android head-unit app for BYD Sealion 7 (DiLink 5) — replaces the older "MirrorAuto" name.
Single APK, tabs on the right, status list on the left.

## Tabs

- **AC** – AC power, temperature, fan, air mode, defrost, max cool, seat vent (driver + passenger)
- **Main** – automation master switch, charge limit, MIC FIX, window presets
- **Rules** – user-defined automation rules (AND/OR conditions, delays, multiple actions)
- **Auto** – parked / driving automation (fold, fan, seat, DRL, AVM), mirror fold/unfold
- **Remote** – CarRemote functions over the local HTTP API (`:8088`, token `hermes123`)
- **BYD** – shortcuts to BYD system apps
- **Apps** – grid of installed apps
- **Theme** – accent colour, tab / panel / card opacity, background

## Status (left column, live)

Automation on/off, gear (P/R/N/D/M/S), AC on/off · fan · cabin °C, mirrors folded/open,
DRL, speed, HV pack voltage, window open % per side, charge limit, charging power, SoC · range.

## Features

- Reverse-red ambient warning (ambient via `BYDAutoSettingDevice.setIALColor(area, colour, src)`)
- DiKey panel LED gear sync (Room row touch + `n3.c1` state nudge)
- Charge guard (stop at SoC %), AC charge-current limit, schedule plan
- MIC FIX (folded in from the old MicFix app): restarts `com.byd.sing` over USB adb
- Background photo, custom icon, full screen

## Build

    bash build.sh

Needs the Android SDK (aapt2, d8, zipalign, apksigner), `full.jar` (BYD SDK stubs, included)
and `BydAutoService.apk` (the system app whose dex becomes `classes2.dex`, not included —
pull it from the head unit at `/system/app/BydAutoService/BydAutoService.apk`).
Keystore path is set in `build.sh` (change it to your own).
