#!/usr/bin/env bash
# Fail unless an APK is signed by exactly one certificate with the expected SHA-256.
#
#   tvapp/scripts/verify-apk-cert.sh app-release.apk "$(cat tvapp/release-cert.sha256)"
#
# The fingerprint is public (it identifies the key, it doesn't unlock it). Colons and case
# don't matter. Needs apksigner (Android build-tools) via ANDROID_HOME.
set -euo pipefail
apk=${1:?apk}; expected=${2:?expected sha-256}
norm() { tr -d ':[:space:]' | tr '[:upper:]' '[:lower:]'; }
want=$(printf '%s' "$expected" | norm)
[[ "$want" =~ ^[0-9a-f]{64}$ ]] || { echo "FAIL: expected fingerprint is not a SHA-256 (got '$expected')"; exit 1; }
apksigner=$(ls -d "${ANDROID_HOME:?set ANDROID_HOME}"/build-tools/*/ | sort -V | tail -1)apksigner
out=$("$apksigner" verify --verbose --print-certs "$apk")
echo "$out" | grep -q "^Verified using v2 scheme (APK Signature Scheme v2): true" \
  || { echo "FAIL: not signed with APK Signature Scheme v2"; exit 1; }
signers=$(echo "$out" | grep -c "certificate SHA-256 digest:" || true)
[ "$signers" = 1 ] || { echo "FAIL: expected exactly 1 signer, found $signers"; exit 1; }
got=$(echo "$out" | grep "certificate SHA-256 digest:" | sed 's/.*digest: //' | norm)
if [ "$got" != "$want" ]; then
  echo "FAIL: $apk is signed by $got, expected $want"; exit 1
fi
echo "OK: $apk is signed by $want"
