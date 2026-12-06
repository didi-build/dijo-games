# Shared helpers for the VM ops scripts (backup-db.sh, restore-db.sh, prune-images.sh).
# Sourced, not run. Expects DIR (the deploy directory, /opt/dijo on the VM) to be set.
# shellcheck shell=bash

STATE="$DIR/state"
export DIJO_IMAGES="${DIJO_IMAGES:-ghcr.io/didi-build/dijo-games}"

# log <name> <message...>: timestamped line on stderr (journald keeps it under systemd).
log() { local name="$1"; shift; printf '%s %s: %s\n' "$(date -u +%FT%TZ)" "$name" "$*" >&2; }

# Read KEY=value from .env without sourcing it (values are data, not shell).
env_value() { sed -n "s/^$1=//p" "$DIR/.env" | tail -n 1; }

# The live tag (what remote-deploy.sh last health-gated). Ops runs use exactly that image.
live_tag() {
  [[ -r "$STATE/good-tag" ]] || { echo "no $STATE/good-tag: deploy first" >&2; return 1; }
  cat "$STATE/good-tag"
}

# compose <args...>: the production compose files with the ops profile enabled, always
# with this directory as the project directory (so .env and ./ops resolve here).
compose() {
  docker compose --project-directory "$DIR" -f "$DIR/compose.yaml" -f "$DIR/compose.prod.yaml" \
    --profile ops "$@"
}

# take_deploy_lock: the same lock remote-deploy.sh uses, so a backup or restore never
# runs during a deploy (waits up to 15 min for one to finish).
take_deploy_lock() {
  mkdir -p "$STATE"
  exec 9>"$STATE/deploy.lock"
  flock -w 900 9 || { echo "a deploy has held $STATE/deploy.lock for 15 min" >&2; return 1; }
}
