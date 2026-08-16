#!/usr/bin/env bash
#
# Builds the Unciv Local Server APK without Gradle/AGP/AndroidX.
#
# Pipeline (mirrors what a standard Android build does under the hood):
#   aapt2 compile+link  -> base APK (manifest + resources)
#   javac               -> .class files (compiled against android.jar)
#   d8                  -> classes.dex
#   zip                 -> inject dex into APK
#   zipalign            -> 4-byte alignment
#   apksigner           -> sign with a debug keystore
#
# Set ANDROID_SDK_ROOT to point at your SDK if it is not in the default place.

set -euo pipefail

ROOT="$(cd "$(dirname "$0")" && pwd)"
APP="$ROOT/app"
OUT="$ROOT/build"

SDK_ROOT="${ANDROID_SDK_ROOT:-$HOME/Android/Sdk}"
BUILD_TOOLS="${ANDROID_BUILD_TOOLS:-$SDK_ROOT/build-tools/35.0.0}"
PLATFORM="${ANDROID_PLATFORM:-$SDK_ROOT/platforms/android-35}"

if [[ ! -x "$BUILD_TOOLS/aapt2" ]]; then
    echo "ERROR: build-tools not found at $BUILD_TOOLS" >&2
    echo "Set ANDROID_SDK_ROOT or ANDROID_BUILD_TOOLS." >&2
    exit 1
fi
if [[ ! -f "$PLATFORM/android.jar" ]]; then
    echo "ERROR: platform not found at $PLATFORM" >&2
    exit 1
fi

JAVAC="${JAVA_HOME:+$JAVA_HOME/bin/}javac"
JAR="${JAVA_HOME:+$JAVA_HOME/bin/}jar"
KEYTOOL="${JAVA_HOME:+$JAVA_HOME/bin/}keytool"

command -v "$JAVAC" >/dev/null || JAVAC=javac
command -v "$JAR" >/dev/null || JAR=jar
command -v "$KEYTOOL" >/dev/null || KEYTOOL=keytool

# Prefer the bundled JDK we set up if javac is not on PATH.
if ! command -v javac >/dev/null 2>&1; then
    jdk_dirs=($HOME/tools/jdk-17*)
    if [[ -d "${jdk_dirs[0]:-}" ]]; then
        JDK_DIR="${jdk_dirs[0]}"
        JAVAC="$JDK_DIR/bin/javac"
        JAR="$JDK_DIR/bin/jar"
        KEYTOOL="$JDK_DIR/bin/keytool"
    fi
fi

echo "==> Using:"
echo "    build-tools: $BUILD_TOOLS"
echo "    platform:    $PLATFORM"

rm -rf "$OUT"
mkdir -p "$OUT/classes" "$OUT/dex" "$OUT/apk"

echo "==> Compiling resources"
"$BUILD_TOOLS/aapt2" compile --dir "$APP/src/main/res" -o "$OUT/res.zip"

echo "==> Linking resources and manifest"
"$BUILD_TOOLS/aapt2" link \
    -o "$OUT/apk/unsigned.apk" \
    -I "$PLATFORM/android.jar" \
    --java "$OUT/gen" \
    --manifest "$APP/src/main/AndroidManifest.xml" \
    "$OUT/res.zip"

echo "==> Compiling Java sources"
find "$APP/src/main/java" "$APP/src/third_party" "$OUT/gen" -name '*.java' > "$OUT/sources.txt"
"$JAVAC" -source 8 -target 8 -Xlint:-options -encoding UTF-8 \
    -bootclasspath "$PLATFORM/android.jar" \
    -d "$OUT/classes" @"$OUT/sources.txt"

echo "==> Converting to classes.dex"
(cd "$OUT/classes" && "$JAR" cf "$OUT/classes.jar" .)
"$BUILD_TOOLS/d8" --lib "$PLATFORM/android.jar" --min-api 24 --release \
    --output "$OUT/dex" "$OUT/classes.jar"

echo "==> Injecting classes.dex into APK"
(cd "$OUT" && zip -j -q "$OUT/apk/unsigned.apk" "$OUT/dex/classes.dex")

echo "==> Aligning"
"$BUILD_TOOLS/zipalign" -f 4 "$OUT/apk/unsigned.apk" "$OUT/apk/aligned.apk"

echo "==> Signing"
KS="$OUT/debug.keystore"
if [[ ! -f "$KS" ]]; then
    "$KEYTOOL" -genkeypair -v -keystore "$KS" -storepass android -keypass android \
        -alias androiddebugkey -keyalg RSA -keysize 2048 -validity 10000 \
        -dname "CN=Android Debug,O=Android,C=US" >/dev/null
fi
"$BUILD_TOOLS/apksigner" sign --ks "$KS" --ks-pass pass:android --key-pass pass:android \
    --out "$ROOT/UncivLocalServer.apk" "$OUT/apk/aligned.apk"

echo ""
echo "==> Done: $ROOT/UncivLocalServer.apk"
