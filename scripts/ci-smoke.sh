#!/usr/bin/env bash
# Installs each APK on the running emulator, opens it the ways it can be opened,
# and fails on a crash. usage: ci-smoke.sh <package> <apk>...
set -euo pipefail
PKG="$1"; shift

check() {
  sleep 12
  if adb logcat -d | grep -A25 "FATAL EXCEPTION" ; then
    echo "::error::crash after: $1"; exit 1
  fi
  adb shell pidof "$PKG" >/dev/null || { echo "::error::not running after: $1"; exit 1; }
  echo "ok: $1"
}

for apk in "$@"; do
  adb uninstall "$PKG" >/dev/null 2>&1 || true
  adb install "$apk"
  adb logcat -c
  adb shell am start -W -n "$PKG/com.fitness.app.MainActivity"
  check "launch $apk"
  adb shell am force-stop "$PKG"
  adb shell "am start -W -a android.intent.action.VIEW -d 'fitness://workout?minutes=12&id=ci' $PKG"
  check "workout link $apk"
  adb shell am force-stop "$PKG"
  adb shell am start -W -a androidx.health.ACTION_SHOW_PERMISSIONS_RATIONALE -p "$PKG"
  check "health rationale $apk"
done
