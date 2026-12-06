#!/usr/bin/env bash
# Restore Doot's database from a backup in the private R2 bucket (docs/ops.md, Restore).
# Runs ON the VM from its directory (/opt/dijo):
#
#   ./restore-db.sh list                      # what is in the bucket, newest first
#   ./restore-db.sh latest|<object-key> [--yes]
#
# 1. Downloads the backup into the data volume and verifies it (gzip, integrity_check,
#    Doot tables) while the site keeps running. A corrupt backup stops here.
# 2. Asks for confirmation (unless --yes), stops doot (games in progress end).
# 3. Moves the live file to doot.sqlite.pre-restore-<stamp> (kept, never overwritten)
#    and the verified backup into its place.
# 4. Starts doot, waits for it to be healthy, and checks /api/health and /api/ready
#    through Caddy on this machine.
#
# Optional env: DIJO_HEALTH_URL (default https://dijo.didi.build), as remote-deploy.sh.
set -euo pipefail

DIR="$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)"
# shellcheck source-path=SCRIPTDIR source=ops/common.sh
. "$DIR/ops/common.sh"

WANT="${1:?usage: restore-db.sh list | latest | <object-key> [--yes]}"
YES="${2:-}"
BASE_URL="${DIJO_HEALTH_URL:-https://dijo.didi.build}"
BASE_URL="${BASE_URL%/api/health}"
say() { log dijo-restore "$*"; }

take_deploy_lock
DIJO_TAG="$(live_tag)"
export DIJO_TAG
restore() { compose run --rm --no-deps -T --pull never restore "$@"; }

if [[ "$WANT" == list ]]; then
  restore list
  exit 0
fi

stamp="$(date -u +%Y%m%dT%H%M%SZ)"
staged="restore/doot-$stamp.sqlite"

say "fetching and verifying $WANT (doot:$DIJO_TAG; the site stays up)"
restore fetch "$WANT" "$staged" || { say "nothing changed"; exit 2; }

if [[ "$YES" != --yes ]]; then
  read -r -p "Stop doot and replace the live database with this backup? [y/N] " answer
  [[ "$answer" == [yY]* ]] || { say "cancelled; staged file left at $staged in the volume"; exit 1; }
fi

say "stopping doot"
compose stop doot
if ! restore swap "$staged" "$stamp"; then
  say "swap FAILED; starting doot on the unchanged database"
  compose start doot
  exit 1
fi

say "starting doot"
compose up -d --no-deps --no-build --wait --wait-timeout 300 doot
# Through Caddy on this machine, like remote-deploy.sh (routing check, cert not verified).
for path in /api/health /api/ready; do
  curl -fsS --insecure --max-time 10 --retry 10 --retry-delay 3 --retry-all-errors \
    --connect-to ::127.0.0.1: -o /dev/null "$BASE_URL$path"
  say "  $BASE_URL$path: ok"
done
say "restored $WANT; previous database kept as doot.sqlite.pre-restore-$stamp in the volume"
