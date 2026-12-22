#!/usr/bin/env bash
# Records the launcher touring the catalog (each game's still picture, then its tutorial playing
# silently in the blob), as the TV shows it, with the music at the launcher's
# level, and cuts it into one clip per game: what you see while that game is selected.
#
#   tvapp/scripts/launcher-video.sh   -> tvapp/app/build/launcher-video/launcher-<game id>.mp4
#
# Needs: the Android SDK (as for the app's tests) and ffmpeg. Takes a few minutes.
set -euo pipefail
root=$(git -C "$(dirname "$0")" rev-parse --show-toplevel)
cd "$root/tvapp"
./gradlew -q :app:testDebugUnitTest --tests '*LauncherVideoTest*' -PlauncherVideo=1 --rerun
dir=app/build/launcher-video
level=$(sed -n 's/.*const val VOLUME = \([0-9.]*\)f.*/\1/p' core/src/main/kotlin/build/didi/dijo/tv/core/music/LauncherMusic.kt)
ffmpeg -v error -y -framerate 31.25 -i "$dir/frame-%05d.jpg" -stream_loop -1 -i app/src/main/res/raw/launcher_music.ogg \
  -filter_complex "[1:a]volume=$level[a]" -map 0:v -map '[a]' -shortest -c:v libx264 -pix_fmt yuv420p -crf 20 -c:a aac "$dir/tour.mp4"
# Each game's clip: from when it's selected to when the next one is.
prev=
while read -r _ ms id; do
  if [ -n "$prev" ]; then
    set -- $prev
    ffmpeg -nostdin -v error -y -ss "$(awk "BEGIN{print $1/1000}")" -t "$(awk "BEGIN{print ($ms-$1)/1000}")" -i "$dir/tour.mp4" \
      -c:v libx264 -pix_fmt yuv420p -crf 20 -c:a aac "$dir/launcher-$2.mp4"
    echo "$dir/launcher-$2.mp4"
  fi
  prev="$ms $id"
done < "$dir/events.txt"
