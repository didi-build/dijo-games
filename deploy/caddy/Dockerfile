# Caddy: the only public entry (D11). Bakes in the Caddyfile and our own static
# pages (the /join box and, until T4, a /games/ placeholder). Build context: deploy/.
ARG BASE_REGISTRY=docker.io/library
ARG CADDY_IMAGE=${BASE_REGISTRY}/caddy:2.8.4-alpine

FROM ${CADDY_IMAGE}
COPY Caddyfile /etc/caddy/Caddyfile
COPY caddy/site/ /srv/
COPY --chmod=755 caddy/entrypoint.sh /usr/local/bin/dijo-entrypoint
ENTRYPOINT ["dijo-entrypoint"]
CMD ["caddy", "run", "--config", "/etc/caddy/Caddyfile", "--adapter", "caddyfile"]
