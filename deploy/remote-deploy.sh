#!/usr/bin/env bash
# Deploy one image tag on the VM, health-gate it, and roll back if it is unhealthy.
# Runs ON the VM, from its directory (default /opt/dijo; see docs/ops.md):
#
#   ./remote-deploy.sh <tag>          # tag = full git SHA pushed by CI (or "main")
#
# Steps: log in to GHCR (read-only token from .env) -> pull -> up -d --wait ->
# health gate (every service healthy + /api/health through Caddy). On success the
# tag and the compose files are recorded as the last good deploy (state/). On
# failure the last good tag is brought back with its own compose files, and the
# script exits non-zero either way. Safe to re-run with the same tag.
#
# Optional env (defaults are production's):
#   DIJO_IMAGES         image prefix          ghcr.io/didi-build/dijo-games
#   DIJO_HEALTH_URL     checked via loopback  https://dijo.didi.build/api/health
#   DIJO_WAIT_TIMEOUT   seconds for --wait    300
#   DIJO_PULL_POLICY    compose pull policy   always
#   DIJO_COMPOSE_EXTRA  one extra compose file (local testing only)
#   DIJO_SKIP_LOGIN=1   skip docker login     (local testing only)
set -euo pipefail

TAG="${1:?usage: remote-deploy.sh <tag>}"
DIR="$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)"
STATE="$DIR/state"
GOOD_TAG_FILE="$STATE/good-tag"       # last tag that passed the health gate
GOOD_FILES="$STATE/good"              # compose files of that deploy
HEALTH_URL="${DIJO_HEALTH_URL:-https://dijo.didi.build/api/health}"
WAIT_TIMEOUT="${DIJO_WAIT_TIMEOUT:-300}"
SERVICES=(doot relay caddy)

# The script owns these two: they win over anything left in .env.
export DIJO_IMAGES="${DIJO_IMAGES:-ghcr.io/didi-build/dijo-games}"
export DIJO_TAG

log() { printf '%s dijo-deploy: %s\n' "$(date -u +%FT%TZ)" "$*" >&2; }

[[ "$TAG" =~ ^[A-Za-z0-9_.-]{1,128}$ ]] || { log "invalid tag: $TAG"; exit 2; }
[[ -r "$DIR/.env" ]] || { log "missing $DIR/.env (see docs/ops.md)"; exit 2; }
mkdir -p "$STATE"

# One deploy at a time, even if CI and a human start one together.
exec 9>"$STATE/deploy.lock"
flock -n 9 || { log "another deploy is running"; exit 3; }

# Read KEY=value from .env without sourcing it (values are data, not shell).
env_value() { sed -n "s/^$1=//p" "$DIR/.env" | tail -n 1; }

# compose <files-dir> <args...>: compose with the files in <files-dir>, always with
# this directory as the project directory (so .env and relative paths resolve here).
compose() {
  local files="$1"; shift
  local args=(--project-directory "$DIR" -f "$files/compose.yaml" -f "$files/compose.prod.yaml")
  [[ -n "${DIJO_COMPOSE_EXTRA:-}" ]] && args+=(-f "$DIJO_COMPOSE_EXTRA")
  docker compose "${args[@]}" "$@"
}

ghcr_login() {
  if [[ "${DIJO_SKIP_LOGIN:-0}" == 1 ]]; then
    log "skipping GHCR login (DIJO_SKIP_LOGIN=1)"
    return
  fi
  local user token
  user="$(env_value GHCR_USER)"
  token="$(env_value GHCR_TOKEN)"
  [[ -n "$user" && -n "$token" ]] || { log "GHCR_USER / GHCR_TOKEN missing in .env"; return 1; }
  printf '%s' "$token" | docker login ghcr.io -u "$user" --password-stdin >/dev/null
  log "logged in to ghcr.io as $user"
}

# healthy <files-dir>: every service has a running, healthy container, and Caddy
# serves /api/health. The curl goes to this machine (--connect-to) and skips cert
# verification: it checks routing, not the certificate (an origin certificate is not
# publicly trusted). CI checks the public URL with full TLS afterwards.
healthy() {
  local files="$1" svc state ok=0
  for svc in "${SERVICES[@]}"; do
    state="$(compose "$files" ps --format '{{.State}}/{{.Health}}' "$svc" 2>/dev/null || true)"
    if [[ "$state" == "running/healthy" ]]; then
      log "  $svc: healthy"
    else
      log "  $svc: ${state:-no container}"
      ok=1
    fi
  done
  if curl -fsS --insecure --max-time 10 --retry 5 --retry-delay 3 --retry-all-errors \
      --connect-to ::127.0.0.1: -o /dev/null "$HEALTH_URL"; then
    log "  $HEALTH_URL (via loopback): ok"
  else
    log "  $HEALTH_URL (via loopback): FAILED"
    ok=1
  fi
  return "$ok"
}

# start <files-dir> <tag>: pull and (re)start the stack on <tag>, then health-gate it.
start() {
  local files="$1"
  DIJO_TAG="$2"
  log "pulling ${SERVICES[*]} from $DIJO_IMAGES at tag $DIJO_TAG"
  compose "$files" pull --quiet --policy "${DIJO_PULL_POLICY:-always}" || return 1
  log "starting (waiting up to ${WAIT_TIMEOUT}s for health)"
  compose "$files" up -d --no-build --remove-orphans --wait --wait-timeout "$WAIT_TIMEOUT" || {
    healthy "$files" || true   # log which service is unhealthy
    return 1
  }
  log "health gate"
  healthy "$files"
}

previous=""
[[ -r "$GOOD_TAG_FILE" ]] && previous="$(cat "$GOOD_TAG_FILE")"
log "deploying $TAG (last good: ${previous:-none})"

ghcr_login

if start "$DIR" "$TAG"; then
  mkdir -p "$GOOD_FILES"
  cp "$DIR/compose.yaml" "$DIR/compose.prod.yaml" "$GOOD_FILES/"
  printf '%s\n' "$TAG" >"$GOOD_TAG_FILE.tmp" && mv "$GOOD_TAG_FILE.tmp" "$GOOD_TAG_FILE"
  printf '%s ok %s\n' "$(date -u +%FT%TZ)" "$TAG" >>"$STATE/history.log"
  log "deployed $TAG"
  exit 0
fi

printf '%s failed %s\n' "$(date -u +%FT%TZ)" "$TAG" >>"$STATE/history.log"
log "deploy of $TAG FAILED"
compose "$DIR" logs --no-color --tail 40 >&2 || true

if [[ -z "$previous" || ! -d "$GOOD_FILES" ]]; then
  log "no previous good deploy to roll back to; stack left as is"
  exit 1
fi

log "rolling back to $previous"
if start "$GOOD_FILES" "$previous"; then
  printf '%s rollback %s\n' "$(date -u +%FT%TZ)" "$previous" >>"$STATE/history.log"
  log "rolled back to $previous; deploy of $TAG failed"
else
  log "ROLLBACK to $previous ALSO FAILED: the site may be down"
fi
exit 1
