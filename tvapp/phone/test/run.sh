#!/usr/bin/env bash
# Starts the game server on this machine, plays a whole game on simulated phones
# (play-a-game.mjs), and stops the server. Needs Java 17 and Node with Playwright
# (local in this folder via `npm install`, or global).
#
#   tvapp/phone/test/run.sh            SHOTS=<dir> also saves screenshots
set -euo pipefail
here=$(cd "$(dirname "$0")" && pwd)
port=${PORT:-8095}
cd "$here/../.."   # tvapp
setsid ./gradlew -q --no-daemon :core:runGame -Pport="$port" > "${TMPDIR:-/tmp}/dijo-game-server.log" 2>&1 &
server=$!
trap 'kill -- -$server 2>/dev/null || true' EXIT
for _ in $(seq 1 180); do
  curl -sf "http://127.0.0.1:$port/" > /dev/null && break
  kill -0 $server 2>/dev/null || { cat "${TMPDIR:-/tmp}/dijo-game-server.log"; exit 1; }
  sleep 1
done
BASE="http://127.0.0.1:$port" node "$here/play-a-game.mjs"
BASE="http://127.0.0.1:$port" node "$here/typing-games.mjs"
BASE="http://127.0.0.1:$port" node "$here/judge-games.mjs"
BASE="http://127.0.0.1:$port" node "$here/seats.mjs"
BASE="http://127.0.0.1:$port" node "$here/turn-games.mjs"
BASE="http://127.0.0.1:$port" node "$here/drawing-games.mjs"
BASE="http://127.0.0.1:$port" node "$here/trivia.mjs"
