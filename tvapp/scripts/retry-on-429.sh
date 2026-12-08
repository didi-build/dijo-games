#!/usr/bin/env bash
# Runs a command (a Gradle build) up to 3 times, retrying only when it failed on HTTP 429 (a
# rate-limited download from Maven Central); any other failure fails at once.
#
#   tvapp/scripts/retry-on-429.sh ./gradlew :app:assembleRelease
# RETRY_WAIT (seconds per attempt, default 60) is for tests.
set -uo pipefail
log=$(mktemp)
trap 'rm -f -- "$log"' EXIT
for attempt in 1 2 3; do
  "$@" 2>&1 | tee "$log"
  status=${PIPESTATUS[0]}
  [ "$status" -eq 0 ] && exit 0
  if [ "$attempt" -lt 3 ] && grep -q "status code 429" "$log"; then
    echo "::warning::rate-limited (HTTP 429), retrying in $((attempt * ${RETRY_WAIT:-60})) s (attempt $attempt of 3)"
    sleep $((attempt * ${RETRY_WAIT:-60}))
    continue
  fi
  exit "$status"
done
