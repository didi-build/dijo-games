#!/usr/bin/env bash
# Records a game's lobby tutorial as a video, as the TV plays it: the real screens, each beat
# waiting for its line, the recorded voice (where there is one) and the music at the app's levels.
# Lines with no recording yet are timed as the TV's own voice would read them, but silent, so a
# script can be watched before any credits are spent on it.
#
#   tvapp/scripts/tutorial-video.sh imposter            -> tvapp/app/build/tutorial-video/imposter.mp4
#   tvapp/scripts/tutorial-video.sh imposter <clips>    (try clips that aren't in the app yet)
#
# Needs: the Android SDK (as for the app's tests) and ffmpeg. Takes about 3 minutes.
set -euo pipefail
game=${1:?usage: tutorial-video.sh <game id> [clips folder]}
root=$(git -C "$(dirname "$0")" rev-parse --show-toplevel)
voice=${2:-$root/tvapp/app/src/main/assets/voice}
cd "$root/tvapp"
./gradlew -q :app:testDebugUnitTest --tests '*TutorialVideoTest*' -PtutorialVideo="$game" -PvoiceDir="$voice" --rerun
frames=app/build/tutorial-video
out=$frames/$game.mp4
python3 scripts/mix-tutorial.py "$frames" "$voice" app/src/main/res/raw/launcher_music.ogg "$out"
echo "$out ($(ffprobe -v error -show_entries format=duration -of csv=p=0 "$out" | cut -d. -f1) s)"
