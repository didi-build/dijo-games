#!/usr/bin/env bash
# Back up Doot's SQLite database to the private R2 bucket (docs/ops.md, Backups).
# Runs ON the VM from its directory (/opt/dijo), nightly via dijo-backup@<user>.timer:
#
#   ./backup-db.sh
#
# Starts a one-off container from the live Doot image (compose service `backup`,
# profile ops) with the data volume mounted read-only; ops/backup.mjs inside it does
# the snapshot, integrity check, upload, read-back check and retention. Nothing is
# built or pulled. If BACKUP_PING_URL is set in .env (e.g. a healthchecks.io check),
# success pings it and failure pings <url>/fail, so a missed backup sends an email.
set -euo pipefail

DIR="$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)"
# shellcheck source-path=SCRIPTDIR source=ops/common.sh
. "$DIR/ops/common.sh"

ping_url="$(env_value BACKUP_PING_URL)"
ping() {
  [[ -n "$ping_url" ]] || return 0
  curl -fsS -m 10 --retry 3 -o /dev/null "$ping_url$1" || log dijo-backup "ping $1 failed (ignored)"
}

# (Called as `if run`, where set -e is off: every step returns explicitly.)
run() {
  take_deploy_lock || return 1
  DIJO_TAG="$(live_tag)" || return 1
  export DIJO_TAG
  log dijo-backup "starting with doot:$DIJO_TAG"
  compose run --rm --no-deps -T --pull never backup
}

if run; then
  ping ""
  log dijo-backup "ok"
else
  status=$?
  ping /fail
  log dijo-backup "FAILED (exit $status)"
  exit "$status"
fi
