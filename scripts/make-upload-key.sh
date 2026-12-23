#!/usr/bin/env bash
# Creates the Google Play upload key, once, on YOUR computer.
# Keep upload-key.jks and its password somewhere safe (password manager + backup).
set -euo pipefail
cd "$(dirname "$0")/.."
OUT="upload-key.jks"
[ -e "$OUT" ] && { echo "$OUT already exists — not overwriting it" >&2; exit 1; }
read -r -s -p "Password for the new upload key (6+ characters): " PASS; echo
keytool -genkeypair -v -keystore "$OUT" -storetype JKS -alias upload \
  -keyalg RSA -keysize 4096 -validity 10000 \
  -dname "CN=Fitness upload key" -storepass "$PASS" -keypass "$PASS"
umask 077
cat > keystore.properties <<PROPS
storeFile=$OUT
storePassword=$PASS
keyAlias=upload
keyPassword=$PASS
PROPS
echo
echo "Done: $OUT and keystore.properties (both ignored by git)."
echo "Build:  ./gradlew :app:bundleRelease :wear:bundleRelease"
echo "For GitHub Actions, add these repository secrets:"
echo "  UPLOAD_KEYSTORE_BASE64   (output of: base64 -w0 $OUT)"
echo "  UPLOAD_KEYSTORE_PASSWORD, UPLOAD_KEY_PASSWORD, UPLOAD_KEY_ALIAS=upload"
