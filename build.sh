#!/usr/bin/env bash
# Fein Health — manual APK build (no Gradle needed).
# Needs: JDK 17+ and Android SDK build-tools 34 + platform android-34.
# Set JAVA_HOME and ANDROID_SDK, or place the toolchain at
# ~/workspace/toolchain-android/{jdk-*,sdk} (Muse's workspace layout).
set -euo pipefail
cd "$(dirname "$0")"
ROOT="$PWD"

if [ -z "${JAVA_HOME:-}" ]; then
  for d in "$HOME"/workspace/toolchain-android/jdk-*; do
    [ -d "$d" ] && JAVA_HOME="$d" && break
  done
fi
if [ -z "${ANDROID_SDK:-}" ] && [ -d "$HOME/workspace/toolchain-android/sdk" ]; then
  ANDROID_SDK="$HOME/workspace/toolchain-android/sdk"
fi
: "${JAVA_HOME:?Set JAVA_HOME to a JDK 17+}"
: "${ANDROID_SDK:?Set ANDROID_SDK to your Android SDK}"
export JAVA_HOME
export PATH="$JAVA_HOME/bin:$PATH"

BT="$ANDROID_SDK/build-tools/34.0.0"
ANDROID_JAR="$ANDROID_SDK/platforms/android-34/android.jar"
[ -x "$BT/aapt2" ] || { echo "Missing $BT/aapt2"; exit 1; }
[ -f "$ANDROID_JAR" ] || { echo "Missing $ANDROID_JAR"; exit 1; }
[ -f signing.properties ] || { echo "Missing signing.properties (keystore password)"; exit 1; }
# shellcheck disable=SC1091
source signing.properties

BUILD="$ROOT/build"
rm -rf "$BUILD"
mkdir -p "$BUILD/gen" "$BUILD/classes" "$BUILD/dex" "$BUILD/test-classes"

echo "== compile resources =="
"$BT/aapt2" compile --dir app/src/main/res -o "$BUILD/compiled.zip"
"$BT/aapt2" link -o "$BUILD/base.apk" \
  -I "$ANDROID_JAR" \
  --manifest app/src/main/AndroidManifest.xml \
  --java "$BUILD/gen" \
  --min-sdk-version 26 --target-sdk-version 34 \
  --version-code 5 --version-name 1.2.2 \
  "$BUILD/compiled.zip"

echo "== compile java =="
find app/src/main/java "$BUILD/gen" -name '*.java' > "$BUILD/sources.txt"
javac -encoding UTF-8 -source 8 -target 8 -nowarn -cp "$ANDROID_JAR" \
  -d "$BUILD/classes" @"$BUILD/sources.txt"

echo "== logic tests =="
javac -encoding UTF-8 -cp "$BUILD/classes:$ANDROID_JAR" -d "$BUILD/test-classes" tests/LogicTest.java
java -cp "$BUILD/test-classes:$BUILD/classes:$ANDROID_JAR" LogicTest

echo "== dex =="
"$BT/d8" --lib "$ANDROID_JAR" --min-api 26 --output "$BUILD/dex" \
  $(find "$BUILD/classes" -name '*.class')
jar uf "$BUILD/base.apk" -C "$BUILD/dex" classes.dex

echo "== align + sign =="
"$BT/zipalign" -f -p 4 "$BUILD/base.apk" "$BUILD/aligned.apk"
"$BT/apksigner" sign \
  --ks "$KEYSTORE" --ks-key-alias "$KEY_ALIAS" \
  --ks-pass "pass:$KEYSTORE_PASSWORD" --key-pass "pass:$KEYSTORE_PASSWORD" \
  --out "$ROOT/FeinHealth.apk" "$BUILD/aligned.apk"

echo "== verify =="
"$BT/apksigner" verify --verbose "$ROOT/FeinHealth.apk" > "$BUILD/verify.txt"
grep -E "Verifies|v2 scheme|v3 scheme" "$BUILD/verify.txt"
"$BT/aapt2" dump badging "$ROOT/FeinHealth.apk" > "$BUILD/badging.txt"
grep -E "^package:|^sdkVersion:|^targetSdkVersion:|^uses-permission:|^application-label:" "$BUILD/badging.txt"
ls -lh "$ROOT/FeinHealth.apk"
echo "BUILD OK: $ROOT/FeinHealth.apk"
