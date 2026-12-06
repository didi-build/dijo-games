# Doot, built from upstream at a pinned commit (D12: wrap, never fork).
#
# The build and run stages below mirror upstream's docker/Dockerfile at
# DOOT_COMMIT step for step; only the source comes from a git fetch instead of
# the build context. When bumping DOOT_COMMIT, diff upstream's docker/Dockerfile
# between the two commits and carry any change over here.
#
# Build args:
#   BASE_REGISTRY  where base images come from (default Docker Hub). Locally:
#                  mirror.gcr.io/library when Docker Hub rate-limits.
#   NODE_IMAGE     full base image; defaults to upstream's digest-pinned node:22-alpine.
#   DOOT_COMMIT    the pinned upstream commit (see docs/build-plan.md).

ARG BASE_REGISTRY=docker.io/library
ARG NODE_IMAGE=${BASE_REGISTRY}/node:22-alpine@sha256:968df39aedcea65eeb078fb336ed7191baf48f972b4479711397108be0966920
ARG DOOT_REPO=https://github.com/virgilvox/doot-games.git
ARG DOOT_COMMIT=120cc83c7f3b915036b4b38210b4c4e2baa7fcd2

# Upstream source at exactly DOOT_COMMIT (fetched by BuildKit, no git in the image).
FROM scratch AS source
ARG DOOT_REPO
ARG DOOT_COMMIT
ADD ${DOOT_REPO}#${DOOT_COMMIT} /

# su-exec for upstream's entrypoint (drops root to the `node` user). Its own stage
# so a machine without Alpine package access can supply the binary another way
# (deploy/local/compose.proxy.yaml overrides this stage).
FROM ${NODE_IMAGE} AS su-exec
RUN apk add --no-cache su-exec

FROM ${NODE_IMAGE} AS build
RUN corepack enable
WORKDIR /app
COPY --from=source /pnpm-workspace.yaml /pnpm-lock.yaml /package.json /tsconfig.base.json ./
COPY --from=source /packages ./packages
COPY --from=source /apps ./apps
RUN pnpm install --frozen-lockfile
RUN pnpm --filter @doot-games/web build
# libSQL's native addon: Nitro bundles the JS wrapper but not the platform binary.
RUN set -eux; \
    NATIVE="$(find /app/node_modules/.pnpm -type d -path '*@libsql+linux-x64-musl*/node_modules/@libsql/linux-x64-musl' | head -1)"; \
    test -n "$NATIVE"; \
    mkdir -p /tmp/libsql-native; \
    cp -a "$NATIVE/." /tmp/libsql-native/

FROM ${NODE_IMAGE} AS run
ARG DOOT_COMMIT
LABEL org.opencontainers.image.source="https://github.com/virgilvox/doot-games" \
      org.opencontainers.image.revision="${DOOT_COMMIT}"
WORKDIR /app
ENV NODE_ENV=production
ENV PORT=3000
ENV HOST=0.0.0.0
# Upstream: `RUN apk add --no-cache su-exec`; same binary, from the stage above.
COPY --from=su-exec /sbin/su-exec /sbin/su-exec
COPY --from=build /app/apps/web/.output ./.output
COPY --from=build /tmp/libsql-native ./.output/server/node_modules/@libsql/linux-x64-musl
COPY --from=source --chmod=755 /docker/entrypoint.sh /entrypoint.sh
EXPOSE 3000
# Liveness only (no DB). Compose repeats this so the stack can gate on it.
HEALTHCHECK --interval=15s --timeout=4s --start-period=40s --retries=3 \
  CMD node -e "fetch('http://127.0.0.1:3000/api/health').then(r=>process.exit(r.ok?0:1)).catch(()=>process.exit(1))"
ENTRYPOINT ["/entrypoint.sh"]
