# CLASP relay (`clasp-relay` 4.5.0), built from source at a pinned commit (D2).
#
# Unlike upstream's deploy/relay/Dockerfile, this keeps the crate's
# [patch.crates-io] section and builds inside the monorepo, so the relay links
# the workspace crates at CLASP_COMMIT. That is the exact build proven in
# spikes 01 and 02 (`cargo build --release` in deploy/relay, default features).
#
# Upstream git-ignores deploy/relay/Cargo.lock, so the lockfile resolved by that
# proven build is kept next to this Dockerfile and used with --locked.
#
# Build args:
#   BASE_REGISTRY  where base images come from (default Docker Hub).
#   RUST_IMAGE / RUNTIME_IMAGE / BUSYBOX_IMAGE  full base images, if needed.
#   CLASP_COMMIT   the pinned upstream commit (see docs/build-plan.md).

ARG BASE_REGISTRY=docker.io/library
ARG RUST_IMAGE=${BASE_REGISTRY}/rust:1.99-bookworm
ARG RUNTIME_IMAGE=${BASE_REGISTRY}/debian:bookworm-slim
ARG BUSYBOX_IMAGE=${BASE_REGISTRY}/busybox:1.37.0-musl
ARG CLASP_REPO=https://github.com/lumencanvas/clasp.git
ARG CLASP_COMMIT=a78a96e2c96e2b638a41fa5ff6931890157a02df

FROM scratch AS source
ARG CLASP_REPO
ARG CLASP_COMMIT
ADD ${CLASP_REPO}#${CLASP_COMMIT} /

# Static busybox, only for the container healthcheck (`wget`).
FROM ${BUSYBOX_IMAGE} AS busybox

FROM ${RUST_IMAGE} AS build
WORKDIR /src
COPY --from=source / ./
COPY Cargo.lock deploy/relay/Cargo.lock
WORKDIR /src/deploy/relay
# The repo's rust-toolchain.toml asks for "stable" (whatever is newest); pin the
# build to the image's own toolchain instead.
RUN RUSTUP_TOOLCHAIN="$RUST_VERSION" cargo build --release --locked
# Collect the binary plus the OpenSSL libraries it links (the slim runtime has none).
RUN set -eux; \
    mkdir -p /out/lib; \
    cp target/release/clasp-relay /out/; \
    for lib in $(ldd target/release/clasp-relay | awk '/libssl|libcrypto/ {print $3}'); do cp -L "$lib" /out/lib/; done

FROM ${RUNTIME_IMAGE} AS run
ARG CLASP_COMMIT
LABEL org.opencontainers.image.source="https://github.com/lumencanvas/clasp" \
      org.opencontainers.image.revision="${CLASP_COMMIT}"
COPY --from=build /out/lib/ /usr/local/lib/
COPY --from=build /out/clasp-relay /usr/local/bin/clasp-relay
COPY --from=busybox /bin/busybox /usr/local/bin/busybox
RUN ldconfig && useradd --system --no-create-home --shell /usr/sbin/nologin clasp \
    && mkdir -p /data && chown clasp:clasp /data
WORKDIR /data
USER clasp
# 7330: WebSocket (behind Caddy at /relay). 7360: health (internal only).
EXPOSE 7330 7360
HEALTHCHECK --interval=15s --timeout=3s --start-period=5s --retries=3 \
  CMD ["busybox", "wget", "-q", "-O", "/dev/null", "http://127.0.0.1:7360/healthz"]
ENTRYPOINT ["clasp-relay"]
# D2: Doot publishes with an 8 h TTL, so the relay keeps params/signals 8 h. No auth.
CMD ["--ws-port", "7330", "--health-port", "7360", "--param-ttl", "28800", "--signal-ttl", "28800"]
