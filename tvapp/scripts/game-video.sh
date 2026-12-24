#!/usr/bin/env bash
# Films one game night as it plays: the TV (the real app, drawn by GameVideoTest from the real
# game server) across the top, three phones (real browser pages, film-a-game.mjs) in a row under
# it, lined up by the clock, with the TV's sound (music, How to play's voice, UI sounds) mixed in.
#
#   tvapp/scripts/game-video.sh [game id]   -> tvapp/app/build/game-video/<game id>.mp4 (Fake Out by default)
#
# Needs: the Android SDK (as for the app's tests), Node with Playwright, and ffmpeg. About 5 minutes.
set -euo pipefail
root=$(git -C "$(dirname "$0")" rev-parse --show-toplevel)
cd "$root/tvapp"
game=${1:-imposter}
port=${PORT:-8097}
dir=app/build/game-video
rm -rf "$dir"
./gradlew -q :app:testDebugUnitTest --tests '*GameVideoTest*' -PgameVideo="$port" --rerun > "${TMPDIR:-/tmp}/game-video.log" 2>&1 &
gradle=$!
trap 'kill $gradle 2>/dev/null || true' EXIT
for _ in $(seq 1 600); do
  [ -f "$dir/ready" ] && break
  kill -0 $gradle 2>/dev/null || { cat "${TMPDIR:-/tmp}/game-video.log"; exit 1; }
  sleep 1
done
GAME="$game" BASE="http://127.0.0.1:$port" OUT="$root/tvapp/$dir/phones" node phone/test/film-a-game.mjs
wait $gradle
trap - EXIT
python3 scripts/compose-game-video.py "$dir"
cp "$dir/game.mp4" "$dir/$game.mp4"
echo "$dir/$game.mp4"
