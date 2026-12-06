#!/usr/bin/env bash
# Weekly image cleanup on the VM (30 GB disk), via dijo-prune@<user>.timer:
#
#   ./prune-images.sh
#
# Every deploy pulls three new images. This removes our images except the live tag
# (state/good-tag) and the previous good one (newest other ok/rollback tag in
# state/history.log), so a rollback never needs a pull. Then it removes dangling
# layers. Images of running containers are never removed (docker refuses).
set -euo pipefail

DIR="$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)"
# shellcheck source-path=SCRIPTDIR source=ops/common.sh
. "$DIR/ops/common.sh"

current="$(live_tag)"
previous=""
if [[ -r "$STATE/history.log" ]]; then
  # Lines: "<time> ok|failed|rollback <tag>"; newest last.
  previous="$(awk -v cur="$current" '($2 == "ok" || $2 == "rollback") && $3 != cur { t = $3 } END { print t }' "$STATE/history.log")"
fi
log dijo-prune "keeping tags: $current ${previous:-(no previous)}"

removed=0
while read -r ref; do
  [[ "$ref" == "$DIJO_IMAGES/"* ]] || continue   # only our images
  tag="${ref##*:}"
  [[ "$tag" == "<none>" || "$tag" == "$current" || ( -n "$previous" && "$tag" == "$previous" ) ]] && continue
  if docker image rm "$ref" >/dev/null 2>&1; then
    log dijo-prune "removed $ref"
    removed=$((removed + 1))
  else
    log dijo-prune "kept $ref (in use)"
  fi
done < <(docker image ls --format '{{.Repository}}:{{.Tag}}')

docker image prune -f >/dev/null
log dijo-prune "removed $removed tagged image(s) and dangling layers; disk: $(df -h --output=avail / | tail -1 | tr -d ' ') free"
