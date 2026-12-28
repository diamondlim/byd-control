#!/usr/bin/env bash
# Build CarRemote phone app: aapt2 -> javac -> d8 -> zipalign -> apksigner (no Gradle).
set -eu
ROOT="$(cd "$(dirname "$0")" && pwd)"
SDK=/home/ubuntu/.hermes/tmp/ka2-715/sdk
JDK=/home/ubuntu/.hermes/tmp/ka2-715/jdk
BT=$(ls -d "$SDK"/build-tools/* | head -1)
PLAT=$(ls -d "$SDK"/platforms/android-34 2>/dev/null || ls -d "$SDK"/platforms/* | head -1)
APP="$ROOT/app"; OUT="$ROOT/out"
export JAVA_HOME="$JDK"; export PATH="$JDK/bin:$PATH"
rm -rf "$OUT"; mkdir -p "$OUT/classes" "$OUT/dex"

mkdir -p "$OUT/resc" "$OUT/gen"
if [ -d "$APP/res" ]; then "$BT/aapt2" compile --dir "$APP/res" -o "$OUT/resc/res.zip"; fi
"$BT/aapt2" link -o "$OUT/base.apk" -I "$PLAT/android.jar" --manifest "$APP/AndroidManifest.xml" \
  --min-sdk-version 23 --target-sdk-version 25 --java "$OUT/gen" -R "$OUT/resc/res.zip"

javac -source 11 -target 11 -classpath "$PLAT/android.jar:$ROOT/zxing.jar" -d "$OUT/classes" $(find "$APP/src" -name '*.java') $(find "$OUT/gen" -name '*.java')
"$BT/d8" --lib "$PLAT/android.jar" --min-api 23 --output "$OUT/dex" $(find "$OUT/classes" -name '*.class') "$ROOT/zxing.jar"

python3 - "$OUT/base.apk" "$OUT/dex/classes.dex" <<'PY'
import sys, zipfile
apk, dex = sys.argv[1], sys.argv[2]
with zipfile.ZipFile(apk, "a", zipfile.ZIP_DEFLATED) as z:
    z.write(dex, "classes.dex")
print("   classes.dex added")
PY

"$BT/zipalign" -f 4 "$OUT/base.apk" "$OUT/aligned.apk"
PASS=$(cat /home/ubuntu/.hermes/keys/ka2_v2_pw)
"$BT/apksigner" sign --ks /home/ubuntu/.hermes/apk/ka2.keystore --ks-pass "pass:$PASS" \
  --key-pass "pass:$PASS" --out "$OUT/CarRemote.apk" "$OUT/aligned.apk"
echo "built: $OUT/CarRemote.apk $(stat -c%s "$OUT/CarRemote.apk") bytes"
