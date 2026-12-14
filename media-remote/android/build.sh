#!/usr/bin/env bash
# Builds MediaRemote.apk without Gradle, using the Android build tools from
# Ubuntu's archive:
#   sudo apt-get install android-sdk-platform-23 aapt dalvik-exchange zipalign apksigner
# (android-23's android.jar is only the compile-time API; the app targets SDK 34.)
#
# The signing key is read from $KEYSTORE (default ~/.mediaremote/release.jks)
# and created if missing. Keep it: an update signed with another key cannot be
# installed over the old app (you would have to uninstall it first).
set -euo pipefail
cd "$(dirname "$0")"

ANDROID_JAR=${ANDROID_JAR:-/usr/lib/android-sdk/platforms/android-23/android.jar}
KEYSTORE=${KEYSTORE:-$HOME/.mediaremote/release.jks}
KS_PASS=${KS_PASS:-mediaremote}
OUT=${OUT:-../release/MediaRemote.apk}

rm -rf build && mkdir -p build/gen build/classes

echo "== resources"
aapt2 compile --dir res -o build/res.zip
aapt2 link -I "$ANDROID_JAR" --manifest AndroidManifest.xml \
    --java build/gen -o build/app.unsigned.apk build/res.zip

echo "== java"
javac -source 8 -target 8 -bootclasspath "$ANDROID_JAR" -Xlint:-options -encoding UTF-8 \
    -d build/classes $(find src build/gen -name '*.java')

echo "== dex"
dalvik-exchange --dex --min-sdk-version=23 --output=build/classes.dex build/classes
(cd build && zip -q -j app.unsigned.apk classes.dex)

echo "== align + sign"
zipalign -f -p 4 build/app.unsigned.apk build/app.aligned.apk
if [ ! -f "$KEYSTORE" ]; then
    mkdir -p "$(dirname "$KEYSTORE")"
    keytool -genkeypair -keystore "$KEYSTORE" -storepass "$KS_PASS" -keypass "$KS_PASS" \
        -alias mediaremote -keyalg RSA -keysize 2048 -validity 10000 \
        -dname "CN=Media Remote" 2>&1 | grep -v "Picked up" || true
fi
mkdir -p "$(dirname "$OUT")"
apksigner sign --ks "$KEYSTORE" --ks-pass "pass:$KS_PASS" --ks-key-alias mediaremote \
    --v4-signing-enabled false --out "$OUT" build/app.aligned.apk
apksigner verify --verbose "$OUT" | head -5
echo "built $OUT"
