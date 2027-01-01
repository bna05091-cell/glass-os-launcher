#!/usr/bin/env bash
# Compiles the pure-Java GlassOS launcher logic with JDK 17 and runs the plain-JVM unit tests.
set -euo pipefail
ROOT="$(cd "$(dirname "$0")/.." && pwd)"
JDK="${JAVA_HOME:-/workspace/.tmp/toolchain/jdk-17.0.21.1+2}"
JAVAC="$JDK/bin/javac"
JAVA="$JDK/bin/java"
OUT="$ROOT/build/jvm-tests"
mkdir -p "$OUT"
SRC="$ROOT/app/src/main/java/com/yejun/glasslauncher"
"$JAVAC" -encoding UTF-8 -d "$OUT" \
  "$SRC/MiniJson.java" "$SRC/LauncherConfig.java" "$SRC/LauncherLogic.java" "$SRC/AppLayout.java" \
  "$SRC/AppFolder.java" "$SRC/BadgeLogic.java" \
  "$ROOT/jvm-tests/GlassLauncherTest.java"
"$JAVA" -Dfile.encoding=UTF-8 -cp "$OUT" GlassLauncherTest
