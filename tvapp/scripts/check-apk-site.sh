#!/usr/bin/env bash
# Fails unless every file of the static site made it into the APK (assets/www/). Android's asset
# packaging can drop files silently (it skipped Doot's _nuxt/ once), so check the real APK.
#
#   tvapp/scripts/check-apk-site.sh app.apk <site dir>
set -euo pipefail
apk=${1:?apk}; site=${2:?site dir}
want=$(cd "$site" && find . -type f ! -name README.md | sed 's#^\./##' | LC_ALL=C sort)
have=$(unzip -Z1 "$apk" | sed -n 's#^assets/www/##p' | LC_ALL=C sort)
missing=$(LC_ALL=C comm -23 <(echo "$want") <(echo "$have"))
if [ -n "$missing" ]; then
  echo "FAIL: $(echo "$missing" | wc -l) site files are missing from $apk, e.g.:"; echo "$missing" | head -10; exit 1
fi
echo "OK: all $(echo "$want" | wc -l) site files are in $(basename "$apk")"
