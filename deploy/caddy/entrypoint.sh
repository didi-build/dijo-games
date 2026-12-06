#!/bin/sh
# Refuse to start with weak or missing gate secrets. An empty device key would
# make a bare /enter/ hand out the gate cookie, and an empty token would accept
# an empty cookie. Values are matched literally, so keep them to [A-Za-z0-9_-].
set -eu

fail=0
for name in DIJO_KEY_TV DIJO_KEY_ADMIN DIJO_GATE_TOKEN; do
	eval "value=\${$name:-}"
	if ! printf '%s' "$value" | grep -Eq '^[A-Za-z0-9_-]{16,}$'; then
		echo "dijo: $name must be at least 16 characters of [A-Za-z0-9_-]" >&2
		fail=1
	fi
done
if [ "${DIJO_KEY_TV:-}" = "${DIJO_KEY_ADMIN:-}" ]; then
	echo "dijo: DIJO_KEY_TV and DIJO_KEY_ADMIN must differ (so each can be revoked)" >&2
	fail=1
fi
case "${DIJO_TLS:-none}" in
	none | acme | origin) ;;
	*) echo "dijo: DIJO_TLS must be none, acme or origin" >&2; fail=1 ;;
esac
[ "$fail" -eq 0 ] || exit 1

exec "$@"
