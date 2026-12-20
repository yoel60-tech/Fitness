#!/usr/bin/env bash
#
# Build the phone app and push it to both phones through Firebase App
# Distribution.
#
#   ./scripts/release.sh "מה השתנה בגרסה הזאת"
#
# Why this rather than adb: wireless debugging hands out a NEW port every
# time it reconnects, so installing over Wi-Fi meant re-pairing constantly,
# and Riki's phone needed a cable it never had. App Distribution pushes a
# notification to both phones instead — no cable, no pairing, no adb.
set -euo pipefail

NOTES="${1:-}"
if [ -z "$NOTES" ]; then
  echo "usage: ./scripts/release.sh \"what changed\"" >&2
  exit 1
fi

# The Firebase app id for com.fitness.app, from app/google-services.json.
APP_ID="1:634204552228:android:82b87f53e7b3a6bb8eecb1"
test -n "${TESTERS:-}" || { echo "Set TESTERS to a comma-separated list of approved testers" >&2; exit 1; }
APK="app/build/outputs/apk/debug/app-debug.apk"

cd "$(dirname "$0")/.."

# Android Studio's bundled JDK — the only one this machine is set up with.
export JAVA_HOME="${JAVA_HOME:-/c/Program Files/Android/Android Studio/jbr}"
export PATH="$JAVA_HOME/bin:$PATH"

# Every build gets its own version. Without this each release carried
# "0.1.0 (1)", so the tester app showed a column of identical rows and there
# was no way to tell a new build from the one already installed.
echo "==> bumping version"
python scripts/bump-version.py

echo "==> building"
./gradlew :app:assembleDebug --console=plain

echo "==> distributing"
firebase appdistribution:distribute "$APK" \
  --app "$APP_ID" \
  --release-notes "$NOTES" \
  --testers "$TESTERS"

echo
echo "Done — both phones get a notification. Riki accepts the invite once."
