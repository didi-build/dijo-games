# Caddy: the only public entry (D11). Bakes in the Caddyfile, our public /join box,
# and the launcher (D15) with its catalog.json, built here from this repo.
# Build context: the repo root (see compose.yaml and /.dockerignore).
#
# Build args:
#   BASE_REGISTRY  where base images come from (default Docker Hub). Locally:
#                  mirror.gcr.io/library when Docker Hub rate-limits.
#   NODE_IMAGE     full Node base image; same digest-pinned node:22-alpine as Doot's build.
#   CADDY_IMAGE    full Caddy base image.
ARG BASE_REGISTRY=docker.io/library
ARG NODE_IMAGE=${BASE_REGISTRY}/node:22-alpine@sha256:968df39aedcea65eeb078fb336ed7191baf48f972b4479711397108be0966920
ARG CADDY_IMAGE=${BASE_REGISTRY}/caddy:2.8.4-alpine

# Launcher + catalog: the catalog is checked against the committed Doot snapshot
# (no Doot clone needed), built, and copied next to the launcher's index.html, where
# the launcher fetches it (/games/catalog.json).
FROM ${NODE_IMAGE} AS launcher
RUN corepack enable
WORKDIR /repo
# Manifests first, so the dependency layer is cached until the lockfile changes.
COPY package.json pnpm-lock.yaml pnpm-workspace.yaml ./
COPY catalog/package.json catalog/
COPY launcher/package.json launcher/
RUN pnpm install --frozen-lockfile
COPY catalog/ catalog/
COPY launcher/ launcher/
RUN pnpm catalog:check \
 && pnpm catalog:build \
 && pnpm launcher:build \
 && cp catalog/dist/catalog.json launcher/dist/catalog.json \
 && test -f launcher/dist/index.html \
 && grep -q 'src="/games/assets/' launcher/dist/index.html

FROM ${CADDY_IMAGE}
COPY deploy/Caddyfile /etc/caddy/Caddyfile
COPY deploy/caddy/site/ /srv/
COPY --from=launcher /repo/launcher/dist/ /srv/games/
COPY --chmod=755 deploy/caddy/entrypoint.sh /usr/local/bin/dijo-entrypoint
ENTRYPOINT ["dijo-entrypoint"]
CMD ["caddy", "run", "--config", "/etc/caddy/Caddyfile", "--adapter", "caddyfile"]
