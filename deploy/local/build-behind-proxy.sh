#!/usr/bin/env bash
# LOCAL ONLY: build the stack's images behind a TLS-intercepting HTTPS proxy.
#
# Wraps the Node (Doot, launcher) and Rust base images with the proxy's CA bundle, then runs
# `docker compose build` with deploy/local/compose.proxy.yaml layered on top.
# The production Dockerfiles stay untouched; CI just runs `docker compose build`.
#
#   HTTPS_PROXY=http://127.0.0.1:3128 DIJO_PROXY_CA=/path/ca.crt \
#     deploy/local/build-behind-proxy.sh [service...]
#
# BASE_REGISTRY defaults to mirror.gcr.io/library here (Docker Hub rate limits).
set -euo pipefail

local_dir="$(cd "$(dirname "$0")" && pwd)"
deploy_dir="$(dirname "$local_dir")"
ca="${DIJO_PROXY_CA:-/root/.ccr/ca-bundle.crt}"
export BASE_REGISTRY="${BASE_REGISTRY:-mirror.gcr.io/library}"
: "${HTTPS_PROXY:?HTTPS_PROXY must point at the proxy}"
[[ -r "$ca" ]] || { echo "CA bundle not readable: $ca (set DIJO_PROXY_CA)" >&2; exit 1; }

# The base image each production Dockerfile defaults to, with BASE_REGISTRY applied.
default_image() { # <dockerfile> <ARG name>
  sed -n "s/^ARG $2=\${BASE_REGISTRY}\///p" "$1" | sed "s|^|$BASE_REGISTRY/|"
}

ctx="$(mktemp -d)"
trap 'rm -rf "$ctx"' EXIT
cp "$ca" "$ctx/ca-bundle.crt"

build_ca_base() { # <tag> <base image>
  echo "==> $1 (from $2)"
  docker build --quiet --network host -f "$local_dir/ca-base.Dockerfile" \
    --build-arg BASE="$2" -t "$1" "$ctx" >/dev/null
}
build_ca_base dijo-local/node-ca "$(default_image "$deploy_dir/doot/Dockerfile" NODE_IMAGE)"
build_ca_base dijo-local/rust-ca "$(default_image "$deploy_dir/relay/Dockerfile" RUST_IMAGE)"
echo "==> dijo-local/su-exec"
docker build --quiet --build-arg BASE_REGISTRY="$BASE_REGISTRY" \
  -f "$local_dir/su-exec.Dockerfile" -t dijo-local/su-exec "$ctx" >/dev/null

docker compose -f "$deploy_dir/compose.yaml" -f "$local_dir/compose.proxy.yaml" build "$@"
