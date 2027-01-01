#!/usr/bin/env bash
# Compiles the pure-Java logic classes with JDK 17 and runs the plain-JVM unit tests.
set -euo pipefail
ROOT="$(cd "$(dirname "$0")/.." && pwd)"
JDK="${JAVA_HOME:-/workspace/.tmp/toolchain/jdk-17.0.21.1+2}"
JAVAC="$JDK/bin/javac"
JAVA="$JDK/bin/java"
OUT="$ROOT/build/jvm-tests"
mkdir -p "$OUT"
SRC="$ROOT/app/src/main/java/com/yejun/rescene"
"$JAVAC" -encoding UTF-8 -d "$OUT" \
  "$SRC/MiniJson.java" "$SRC/ResceneData.java" "$SRC/ReleaseLogic.java" "$SRC/HttpFetcher.java" \
  "$SRC/PlaybackLogic.java" "$SRC/WidgetData.java" \
  "$SRC/OfflineLogic.java" "$SRC/OfflinePageStore.java" "$SRC/WidgetLogic.java" \
  "$ROOT/jvm-tests/ResceneDataTest.java"
"$JAVA" -Dfile.encoding=UTF-8 -cp "$OUT" ResceneDataTest "${1:-/workspace/rescene-web-deploy/index.html}"
