#!/usr/bin/env bash
# Checks that only make sense on one emulator: the cold-start baseline, and the release APK a
# person actually installs. The emulator action runs each line of its script as its own command, so
# anything with a loop or an if belongs here instead of inline in the workflow.
set -uo pipefail

API="${1:?usage: emulator-extra.sh <api-level>}"
PKG=com.vex.multispace

if [ "$API" != "34" ]; then
  echo "no extra checks for API $API"
  exit 0
fi

# Cold start baseline on the debug build: install, then three launches, framework timings.
adb install -r -t app/build/outputs/apk/debug/app-debug.apk
for _ in 1 2 3; do
  adb shell am force-stop "$PKG"
  sleep 2
  adb shell am start -W -n "$PKG/.MainActivity" | grep -E "LaunchState|TotalTime|WaitTime" || true
done

# The release APK is minified by R8 and signed, and nothing above this line has started it. Install
# it over the debug build and prove it launches: a release build nobody ran is not a verified build.
REL=$(find release-apk -name 'app-release.apk' | head -1)
echo "release apk under test: $REL"
adb uninstall "$PKG" || true
adb install -r "$REL" || {
  echo "RELEASE BUILD DID NOT INSTALL"
  exit 1
}
adb logcat -c || true
adb shell am start -W -n "$PKG/.MainActivity" || true
sleep 6
if ! adb shell pidof "$PKG"; then
  echo "RELEASE BUILD IS NOT RUNNING"
  adb logcat -d -b crash | tail -60
  exit 1
fi
adb shell screencap -p /sdcard/Download/release-home.png
mkdir -p release-frames
adb pull /sdcard/Download/release-home.png release-frames || true
if adb logcat -d -b crash | grep -q "FATAL EXCEPTION"; then
  echo "RELEASE BUILD CRASHED"
  adb logcat -d -b crash | tail -60
  exit 1
fi
echo "release build launched and stayed up"
