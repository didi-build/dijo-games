#!/usr/bin/env bash
# Fails unless every phone page file and every game made it into the APK (assets/phone/,
# assets/games/). Android's asset packaging can drop files silently, so check the real APK.
#
#   tvapp/scripts/check-apk-assets.sh app.apk        (run from anywhere in the repo)
set -euo pipefail
apk=${1:?apk}
root=$(git -C "$(dirname "$0")" rev-parse --show-toplevel)
want=$( { (cd "$root/tvapp/phone" && find . -type f ! -path './test/*' | sed 's#^\./#phone/#')
          (cd "$root/games" && find . -maxdepth 1 -type f -name '*.md' | sed 's#^\./#games/#'); } | LC_ALL=C sort)
have=$(unzip -Z1 "$apk" | sed -n 's#^assets/##p' | LC_ALL=C sort)
missing=$(LC_ALL=C comm -23 <(echo "$want") <(echo "$have"))
if [ -n "$missing" ]; then
  echo "FAIL: $(echo "$missing" | wc -l) files are missing from $apk, e.g.:"; echo "$missing" | head -10; exit 1
fi
echo "OK: all $(echo "$want" | wc -l) phone and game files are in $(basename "$apk")"
