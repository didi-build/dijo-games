#!/usr/bin/env bash
# Run the TV pieces on this machine and check they interoperate:
#   relay  = the arm64 Android build under qemu-user (RELAY=qemu-arm64, default),
#            the armv7 build (RELAY=qemu-armv7) or a native x86_64 build (RELAY=/path/to/clasp-relay)
#   server = the :core Kotlin server on a JVM (same code the APK runs)
#   client = headless Chromium via Playwright, using this machine's non-loopback IP like a phone
# Ports default to 8091/7331/7361 so they don't clash with a real relay on 7330/7360.
set -euo pipefail
cd "$(dirname "$0")/../.."
HTTP_PORT=${HTTP_PORT:-8091} WS_PORT=${WS_PORT:-7331} HEALTH_PORT=${HEALTH_PORT:-7361}
IP=${IP:-$(hostname -I | awk '{print $1}')}
JNI=tvapp/app/src/main/jniLibs
case "${RELAY:-qemu-arm64}" in
  qemu-arm64) RELAY_CMD=(qemu-aarch64-static "$JNI/arm64-v8a/libclasprelay.so") ;;
  qemu-armv7) RELAY_CMD=(qemu-arm-static "$JNI/armeabi-v7a/libclasprelay.so") ;;
  *)          RELAY_CMD=("$RELAY") ;;
esac
LOGS=${LOGS:-$(mktemp -d)}
for p in "$HTTP_PORT" "$WS_PORT" "$HEALTH_PORT"; do
  if (echo >"/dev/tcp/127.0.0.1/$p") 2>/dev/null; then echo "port $p is busy" >&2; exit 1; fi
done
"${RELAY_CMD[@]}" --ws-port "$WS_PORT" --health-port "$HEALTH_PORT" --param-ttl 28800 --signal-ttl 28800 \
  --rendezvous-port 0 --drain-timeout 1 >"$LOGS/relay.log" 2>&1 & RELAY_PID=$!
(cd tvapp && ./gradlew -q :core:runSite -Pport="$HTTP_PORT" -PrelayPort="$WS_PORT" ${SITE:+-Psite="$SITE"}) \
  >"$LOGS/server.log" 2>&1 & SERVER_PID=$!
trap 'kill $RELAY_PID $SERVER_PID 2>/dev/null; pkill -f "runSite|DevMainKt" 2>/dev/null || true' EXIT
for _ in $(seq 60); do curl -sf "http://127.0.0.1:$HTTP_PORT/games/" >/dev/null && break; sleep 2; done
for _ in $(seq 15); do curl -sf "http://127.0.0.1:$HEALTH_PORT/healthz" >/dev/null && break; sleep 1; done
echo "relay health: $(curl -s "http://127.0.0.1:$HEALTH_PORT/healthz")"
NODE_PATH=${NODE_PATH:-/opt/node-tools/node_modules} node spikes/tv-host/interop.mjs "http://$IP:$HTTP_PORT" "ws://$IP:$WS_PORT"
grep -c "WebSocket client connected" "$LOGS/relay.log" | sed 's/^/relay saw connections: /'
echo "logs in $LOGS"
