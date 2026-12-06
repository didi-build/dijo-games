# LOCAL ONLY: stands in for Doot's `su-exec` stage where Alpine's package CDN is
# unreachable. gosu has the same CLI (`gosu user:group cmd...`) and is static.
ARG BASE_REGISTRY=docker.io/library
FROM ${BASE_REGISTRY}/postgres:17-alpine AS gosu
FROM scratch
COPY --from=gosu /usr/local/bin/gosu /sbin/su-exec
