#!/usr/bin/env bash
# Checks a release's update.json against its APK before the release is created: the fields the app
# needs, the same versionCode/versionName as inside the APK, the APK's real SHA-256, and the exact
# download URL the release will serve the APK at.
#
#   tvapp/scripts/check-update-json.sh update.json dijo-games-v4.apk https://github.com/<o>/<r>/releases/download/v4/dijo-games-v4.apk
#
# Needs jq, sha256sum and aapt2 (Android build-tools via ANDROID_HOME).
set -euo pipefail
json=${1:?update.json}; apk=${2:?apk}; url=${3:?expected apkUrl}
fail() { echo "FAIL: $*"; exit 1; }
aapt2=$(ls -d "${ANDROID_HOME:?set ANDROID_HOME}"/build-tools/*/ | sort -V | tail -1)aapt2

jq -e 'type == "object"' "$json" >/dev/null || fail "$json is not a JSON object"
code=$(jq -r '.versionCode | if type == "number" and . > 0 and . == floor then tostring else "bad" end' "$json")
name=$(jq -r '.versionName | if type == "string" and length > 0 then . else "" end' "$json")
apk_url=$(jq -r '.apkUrl // ""' "$json")
sha=$(jq -r '.sha256 // ""' "$json")
[ "$code" != bad ] || fail "versionCode must be a positive whole number"
[ -n "$name" ] || fail "versionName missing"
[[ "$sha" =~ ^[0-9a-f]{64}$ ]] || fail "sha256 must be 64 lower-case hex digits"
[[ "$apk_url" == https://* ]] || fail "apkUrl must be https"

# Whole output first: piping into head would kill aapt2 with SIGPIPE (fatal under pipefail).
badging=$("$aapt2" dump badging "$apk") || fail "aapt2 could not read $apk"
badging=${badging%%$'\n'*}
apk_code=$(sed -n "s/.*versionCode='\([0-9]*\)'.*/\1/p" <<<"$badging")
apk_name=$(sed -n "s/.*versionName='\([^']*\)'.*/\1/p" <<<"$badging")
[ "$code" = "$apk_code" ] || fail "versionCode $code, but the APK says $apk_code"
[ "$name" = "$apk_name" ] || fail "versionName $name, but the APK says $apk_name"
actual=$(sha256sum "$apk" | cut -d' ' -f1)
[ "$sha" = "$actual" ] || fail "sha256 $sha, but the APK hashes to $actual"
[ "$apk_url" = "$url" ] || fail "apkUrl $apk_url, expected $url"
[ "$(basename "$apk_url")" = "$(basename "$apk")" ] || fail "apkUrl names $(basename "$apk_url"), the file is $(basename "$apk")"
echo "OK: update.json matches $(basename "$apk") (versionCode $code, $name)"
