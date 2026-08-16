#!/usr/bin/env bash
#
# Compiles and runs the JVM-only protocol test. This exercises the real
# UncivHttpServer handler (with the bundled NanoHTTPD) without needing an
# Android device or emulator.

set -euo pipefail

ROOT="$(cd "$(dirname "$0")/.." && pwd)"

JDK_DIR=""
if ! command -v javac >/dev/null 2>&1; then
    jdk_dirs=($HOME/tools/jdk-17*)
    [[ -d "${jdk_dirs[0]:-}" ]] && JDK_DIR="${jdk_dirs[0]}"
fi
JAVAC="${JDK_DIR:+$JDK_DIR/bin/}javac"
JAVA="${JDK_DIR:+$JDK_DIR/bin/}java"

OUT="$ROOT/build/test-classes"
mkdir -p "$OUT"

echo "==> Compiling protocol test"
"$JAVAC" -encoding UTF-8 -d "$OUT" \
    "$ROOT/test/ProtocolTest.java" \
    "$ROOT/app/src/main/java/com/uncivserver/app/UncivHttpServer.java" \
    "$ROOT/app/src/third_party/fi/iki/elonen/NanoHTTPD.java"

echo "==> Running protocol test"
"$JAVA" -cp "$OUT" ProtocolTest
