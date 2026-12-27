#!/usr/bin/env bash
# Build MirrorAuto: aapt2 -> javac -> d8 -> zipalign -> apksigner (no Gradle).
set -eu
ROOT="$(cd "$(dirname "$0")" && pwd)"
SDK=/home/ubuntu/.hermes/tmp/ka2-715/sdk
JDK=/home/ubuntu/.hermes/tmp/ka2-715/jdk
BT=$(ls -d "$SDK"/build-tools/* | head -1)
PLAT=$(ls -d "$SDK"/platforms/android-34 2>/dev/null || ls -d "$SDK"/platforms/* | head -1)
APP="$ROOT/app"; OUT="$ROOT/out"
export JAVA_HOME="$JDK"; export PATH="$JDK/bin:$PATH"
rm -rf "$OUT"; mkdir -p "$OUT/classes" "$OUT/dex"

"$BT/aapt2" compile --dir "$APP/res" -o "$OUT/res.zip"
"$BT/aapt2" link -o "$OUT/base.apk" -I "$PLAT/android.jar" --manifest "$APP/AndroidManifest.xml" \
  --min-sdk-version 23 --target-sdk-version 25 "$OUT/res.zip"

javac -source 11 -target 11 -classpath "$PLAT/android.jar:$ROOT/full.jar" -d "$OUT/classes" $(find "$APP/src" -name '*.java')
"$BT/d8" --lib "$PLAT/android.jar" --min-api 26 --output "$OUT/dex" $(find "$OUT/classes" -name '*.class')

python3 - "$OUT/base.apk" "$OUT/dex/classes.dex" "$ROOT/BydAutoService.apk" <<'PY'
import sys, zipfile, io
apk, dex, sdkapk = sys.argv[1], sys.argv[2], sys.argv[3]
with zipfile.ZipFile(sdkapk) as z:
    sdk = z.read("classes.dex")
with zipfile.ZipFile(apk, "a", zipfile.ZIP_DEFLATED) as z:
    z.write(dex, "classes.dex")
    z.writestr("classes2.dex", sdk)
print("   classes.dex + classes2.dex (BYD SDK) added")
PY

"$BT/zipalign" -f 4 "$OUT/base.apk" "$OUT/aligned.apk"
PASS=$(cat /home/ubuntu/.hermes/keys/ka2_v2_pw)
"$BT/apksigner" sign --ks /home/ubuntu/.hermes/apk/ka2.keystore --ks-pass "pass:$PASS" \
  --key-pass "pass:$PASS" --out "$OUT/MirrorAuto.apk" "$OUT/aligned.apk"
echo "built: $OUT/MirrorAuto.apk $(stat -c%s "$OUT/MirrorAuto.apk") bytes"
