#!/usr/bin/env bash
# Records every game's page (the lobby) as the TV shows it, alive: the stage's moving parts and the
# people on it. One silent clip per game.
#
#   tvapp/scripts/lobby-video.sh   -> tvapp/app/build/lobby-video/lobby-<game id>.mp4
#
# Needs: the Android SDK (as for the app's tests) and ffmpeg. Takes a few minutes.
set -euo pipefail
root=$(git -C "$(dirname "$0")" rev-parse --show-toplevel)
cd "$root/tvapp"
./gradlew -q :app:testDebugUnitTest --tests '*LobbyVideoTest*' -PlobbyVideo=1 --rerun
dir=app/build/lobby-video
ffmpeg -v error -y -framerate 31.25 -i "$dir/frame-%05d.jpg" -c:v libx264 -pix_fmt yuv420p -crf 20 "$dir/all.mp4"
while read -r _ ms id; do
  ffmpeg -nostdin -v error -y -ss "$(awk "BEGIN{print $ms/1000}")" -t 8 -i "$dir/all.mp4" -c:v libx264 -pix_fmt yuv420p -crf 20 "$dir/lobby-$id.mp4"
  echo "$dir/lobby-$id.mp4"
done < "$dir/events.txt"
