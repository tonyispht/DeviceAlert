#!/usr/bin/env bash
# Creates a new release signing key for DeviceAlert and prints the four values to store as GitHub repository secrets.
# Run it on your own device or computer (in Termux: pkg install openjdk-17 first). Never commit the .jks file.
#
#   bash tools/make-signing-key.sh [output-file]
#
# Back the .jks file up somewhere safe. If it is lost, later builds can no longer be installed over this one.
set -euo pipefail

OUT="${1:-devicealert-release.jks}"
ALIAS="devicealert"

if [ -e "$OUT" ]; then
  echo "$OUT already exists; not overwriting it." >&2
  exit 1
fi
if ! command -v keytool > /dev/null; then
  echo "keytool not found. In Termux run: pkg install openjdk-17" >&2
  exit 1
fi

PASS="$(head -c 96 /dev/urandom | base64 | tr -dc 'A-Za-z0-9' | head -c 24)"

keytool -genkeypair -keystore "$OUT" -storetype PKCS12 -alias "$ALIAS" \
  -keyalg RSA -keysize 4096 -validity 10000 \
  -storepass "$PASS" -keypass "$PASS" \
  -dname "CN=DeviceAlert, O=tonyispht" > /dev/null

echo
echo "Key created: $OUT  (back it up, never commit it)"
echo
echo "Add these four repository secrets (Settings > Secrets and variables > Actions):"
echo
echo "RELEASE_KEY_ALIAS=$ALIAS"
echo "RELEASE_KEYSTORE_PASSWORD=$PASS"
echo "RELEASE_KEY_PASSWORD=$PASS"
echo "RELEASE_KEYSTORE_BASE64=  (the long text printed next)"
echo
base64 -w0 "$OUT"
echo
