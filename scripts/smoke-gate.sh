#!/usr/bin/env bash
# Gate smoke test (D11): the spike-02 curl matrix against a running stack.
#
#   scripts/smoke-gate.sh [base-url]        # default http://localhost:8080
#
# Secrets come from the environment (DIJO_KEY_TV, DIJO_KEY_ADMIN, DIJO_GATE_TOKEN),
# falling back to deploy/.env. Prints one line per check; exits 1 on any mismatch.
set -uo pipefail

BASE="${1:-${BASE_URL:-http://localhost:8080}}"
BASE="${BASE%/}"
ENV_FILE="$(cd "$(dirname "$0")/.." && pwd)/deploy/.env"

# Read KEY=value from deploy/.env without sourcing it (values are data, not shell).
from_env_file() {
  [[ -r "$ENV_FILE" ]] || return 0
  sed -n "s/^$1=//p" "$ENV_FILE" | tail -n 1
}
for name in DIJO_KEY_TV DIJO_KEY_ADMIN DIJO_GATE_TOKEN; do
  [[ -n "${!name:-}" ]] || printf -v "$name" '%s' "$(from_env_file "$name")"
  [[ -n "${!name:-}" ]] || { echo "missing $name (env or deploy/.env)" >&2; exit 2; }
done

GATE="dijo_gate=$DIJO_GATE_TOKEN"
TMP="$(mktemp -d)"
trap 'rm -rf "$TMP"' EXIT
pass=0
fail=0

# request <path> [cookie]: fetch once; sets CODE, LOCATION, and leaves headers/body in $TMP.
request() {
  local args=(-s -o "$TMP/body" -D "$TMP/headers" -w '%{http_code}' --max-time 15)
  [[ -n "${2:-}" ]] && args+=(-H "Cookie: $2")
  CODE="$(curl "${args[@]}" "$BASE$1")" || CODE="000"
  LOCATION="$(sed -n 's/^[Ll]ocation: *//p' "$TMP/headers" | tr -d '\r')"
}

report() { # <ok?> <label> <detail>
  if [[ "$1" == yes ]]; then
    pass=$((pass + 1)); printf 'ok    %-58s %s\n' "$2" "$3"
  else
    fail=$((fail + 1)); printf 'FAIL  %-58s %s\n' "$2" "$3"
  fi
}

# expect <label> <path> <cookie or ""> <code> [location]
expect() {
  local label="$1" path="$2" cookie="$3" want="$4" want_loc="${5:-}"
  request "$path" "$cookie"
  local got="$CODE${LOCATION:+ -> $LOCATION}"
  local wanted="$want${want_loc:+ -> $want_loc}"
  if [[ "$CODE" == "$want" && "$LOCATION" == "$want_loc" ]]; then
    report yes "$label" "$got"
  else
    report no "$label" "got $got, want $wanted"
  fi
}

# expect_header <label> <header name> <exact value>: checks a header of the last request.
expect_header() {
  local got; got="$(sed -n "s/^$2: *//Ip" "$TMP/headers" | tr -d '\r' | tail -n 1)"
  if [[ "$got" == "$3" ]]; then report yes "$1" "$2: $got"; else report no "$1" "$2: '$got', want '$3'"; fi
}

# expect_body <label> <exact body>: checks the body of the last request.
expect_body() {
  local body; body="$(cat "$TMP/body")"
  if [[ "$body" == "$2" ]]; then report yes "$1" "body '$2'"; else report no "$1" "body '${body:0:60}', want '$2'"; fi
}

echo "gate smoke test against $BASE"
echo "-- public, no cookie"
expect "/play/ABCD" /play/ABCD "" 200
nuxt_asset="$(grep -o '/_nuxt/[^"]*\.js' "$TMP/body" | head -n 1)"
if [[ -n "$nuxt_asset" ]]; then
  expect "/_nuxt asset from the /play page" "$nuxt_asset" "" 200
else
  report no "/_nuxt asset from the /play page" "no /_nuxt/*.js link in /play HTML"
fi
expect "/covers/backronym.jpg" /covers/backronym.jpg "" 200
expect "/favicon.svg" /favicon.svg "" 200
expect "/api/health" /api/health "" 200
expect "/api/ready" /api/ready "" 200
expect "/api/rooms/* reaches Doot (bad blob id: 400)" /api/rooms/ABCD/blobs/none "" 400
expect "/join (our join box)" /join "" 200
expect "/api/auth/get-session answered by Caddy" /api/auth/get-session "" 200
expect_body "/api/auth/get-session body" "null"

echo "-- gated, no cookie"
for path in / /explore /games /games/ /games/catalog.json /games/assets/index.js /host/votebox /editor/new /login /create /account /decks /mcp /watch/ABCD; do
  expect "$path" "$path" "" 302 /join
done
expect "/api/games" /api/games "" 403
expect "/api/auth/sign-in/email" /api/auth/sign-in/email "" 403

echo "-- wrong cookie"
expect "/ with a wrong token" / "dijo_gate=wrong-$DIJO_GATE_TOKEN" 302 /join
expect "/api/games with a wrong token" /api/games "dijo_gate=wrong-$DIJO_GATE_TOKEN" 403
expect "/host/votebox with a token prefix" /host/votebox "dijo_gate=${DIJO_GATE_TOKEN:0:8}" 302 /join

echo "-- with the gate cookie"
expect "/" / "$GATE" 302 /games/
expect "/explore" /explore "$GATE" 302 /games/
expect "/games/ (launcher)" /games/ "$GATE" 200
expect_header "/games/ is revalidated (no-cache)" Cache-Control "private, no-cache"
launcher_asset="$(grep -o '/games/assets/[^"]*\.js' "$TMP/body" | head -n 1)"
if [[ -n "$launcher_asset" ]]; then
  report yes "/games/ is the built launcher" "$launcher_asset"
  expect "launcher asset" "$launcher_asset" "$GATE" 200
  expect_header "launcher asset is long-cached" Cache-Control "private, max-age=31536000, immutable"
  expect "launcher asset, no cookie" "$launcher_asset" "" 302 /join
else
  report no "/games/ is the built launcher" "no /games/assets/*.js link in the HTML"
fi
expect "/games/catalog.json" /games/catalog.json "$GATE" 200
expect_header "/games/catalog.json is revalidated (no-cache)" Cache-Control "private, no-cache"
if grep -q '"version": 1' "$TMP/body"; then report yes "/games/catalog.json is a v1 catalog" "version 1"; else report no "/games/catalog.json is a v1 catalog" "no \"version\": 1"; fi
expect "/games/assets/<missing> is not long-cached" /games/assets/missing.js "$GATE" 404
expect_header "missing asset Cache-Control" Cache-Control "private, no-cache"
expect "/games redirects to /games/" /games "$GATE" 308 /games/
expect "/games/ among other cookies" /games/ "a=1; $GATE; b=2" 200
for path in /host/votebox /editor/new /login /create /account /decks /play/ABCD /join; do
  expect "$path" "$path" "$GATE" 200
done
expect "/api/games" /api/games "$GATE" 200
expect "/api/auth/get-session (Doot)" /api/auth/get-session "$GATE" 200

echo "-- /enter/<device key>"
for key_name in DIJO_KEY_TV DIJO_KEY_ADMIN; do
  expect "/enter/<$key_name>" "/enter/${!key_name}" "" 302 /games/
  cookie="$(sed -n 's/^[Ss]et-[Cc]ookie: *//p' "$TMP/headers" | tr -d '\r')"
  want_cookie="$GATE; Path=/; Max-Age=31536000; HttpOnly; SameSite=Lax"
  [[ "$BASE" == https://* ]] && want_cookie+="; Secure"
  if [[ "$cookie" == "$want_cookie" ]]; then
    report yes "Set-Cookie from <$key_name>" "dijo_gate=<token>; ...${want_cookie##*Max-Age=31536000}"
  else
    report no "Set-Cookie from <$key_name>" "got '${cookie//$DIJO_GATE_TOKEN/<token>}'"
  fi
done
expect "/enter/<wrong key>" "/enter/wrong-$DIJO_KEY_TV" "" 302 /join
expect "/enter/ (no key)" /enter/ "" 302 /join
if grep -qi '^set-cookie' "$TMP/headers"; then report no "/enter/ sets no cookie" "a cookie was set"; else report yes "/enter/ sets no cookie" "none"; fi

echo "-- relay"
ws_code="$(curl -s -o /dev/null -w '%{http_code}' --http1.1 --max-time 3 \
  -H 'Connection: Upgrade' -H 'Upgrade: websocket' -H 'Sec-WebSocket-Version: 13' \
  -H 'Sec-WebSocket-Key: ZGlqby1zbW9rZS10ZXN0IQ==' -H 'Sec-WebSocket-Protocol: clasp' \
  "$BASE/relay")"
if [[ "$ws_code" == 101 ]]; then report yes "/relay WebSocket upgrade, no cookie" 101; else report no "/relay WebSocket upgrade, no cookie" "got $ws_code, want 101"; fi

echo "== $pass passed, $fail failed"
[[ "$fail" -eq 0 ]]
