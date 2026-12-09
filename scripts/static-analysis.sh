#!/usr/bin/env bash
# Runs the same static analysis locally and in CI. Downloads the pinned tools into build/tools
# on first use, so the versions cannot drift between a laptop and a runner.
set -euo pipefail

KT_LINT_VERSION="1.5.0"
DETEKT_VERSION="1.23.8"
TOOLS_DIR="${TOOLS_DIR:-build/tools}"

mkdir -p "$TOOLS_DIR" build/reports/detekt
KT_LINT_JAR="$TOOLS_DIR/ktlint-cli-$KT_LINT_VERSION-all.jar"
DETEKT_JAR="$TOOLS_DIR/detekt-cli-$DETEKT_VERSION-all.jar"

fetch() {
  local url="$1" dest="$2"
  if [ ! -s "$dest" ]; then
    echo "Downloading $(basename "$dest")"
    curl -fsSL --retry 3 -o "$dest" "$url"
  fi
}

fetch "https://repo1.maven.org/maven2/com/pinterest/ktlint/ktlint-cli/$KT_LINT_VERSION/ktlint-cli-$KT_LINT_VERSION-all.jar" "$KT_LINT_JAR"
fetch "https://github.com/detekt/detekt/releases/download/v$DETEKT_VERSION/detekt-cli-$DETEKT_VERSION-all.jar" "$DETEKT_JAR"

JAVA_BIN="${JAVA_HOME:+$JAVA_HOME/bin/}java"

echo "== ktlint =="
"$JAVA_BIN" -jar "$KT_LINT_JAR" "app/src/**/*.kt" "*.kts"

echo "== detekt =="
"$JAVA_BIN" -jar "$DETEKT_JAR" \
  --config config/detekt/detekt.yml \
  --baseline config/detekt/baseline.xml \
  --build-upon-default-config \
  --input app/src \
  --report xml:build/reports/detekt/detekt.xml \
  --report html:build/reports/detekt/detekt.html
