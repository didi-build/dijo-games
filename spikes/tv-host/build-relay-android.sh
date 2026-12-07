#!/usr/bin/env bash
# Build clasp-relay 4.5.0 (lumencanvas/clasp @ a78a96e, deploy/relay) for Android TV
# and drop it into the APK as jniLibs/<abi>/libclasprelay.so.
#
# Why the .so name: Android only lets an app execute files from its read-only
# nativeLibraryDir (W^X since targetSdk 29). Files named lib*.so under jniLibs/<abi>/
# are extracted there (with extractNativeLibs=true), so the relay "library" is really
# an executable that the app starts with ProcessBuilder.
#
# Two modes:
#   MODE=musl (default)  Fully static Linux binaries (aarch64-unknown-linux-musl,
#                        armv7-unknown-linux-musleabihf), linked by `zig cc` via
#                        cargo-zigbuild (both from PyPI). A static binary does not use
#                        Android's bionic libc at all, so it runs on any Android kernel.
#                        Needs no Android NDK (dl.google.com was blocked in the spike sandbox).
#   MODE=ndk             The "official" Android targets (aarch64-linux-android,
#                        armv7-linux-androideabi) linked with the NDK's clang.
#                        Needs ANDROID_NDK_HOME (NDK r26+), i.e. dl.google.com access.
#                        Written from the NDK docs; NOT run in the spike sandbox.
#
# TLS: the relay pulls in openssl-sys (native-tls via tokio-tungstenite and reqwest).
# It never uses TLS on the LAN, but it must still link. We keep the exact feature set
# proven in spikes 01/02 and add the `openssl` crate's `vendored` feature, which builds
# OpenSSL from source (openssl-src crate) and links it statically. No system libssl needed.
#
# The clasp checkout is never modified: we `git archive` the pinned commit into a
# build dir and edit the copy's Cargo.toml there.
#
# Usage: spikes/tv-host/build-relay-android.sh            (MODE=musl)
#        MODE=ndk ANDROID_NDK_HOME=... spikes/tv-host/build-relay-android.sh
# Env:   CLASP_SRC  local clasp clone (default /home/user/research/clasp; cloned from GitHub if absent)
#        BUILD_DIR  scratch dir (default ~/.cache/dijo-tv-relay)
set -euo pipefail

MODE=${MODE:-musl}
CLASP_SRC=${CLASP_SRC:-/home/user/research/clasp}
CLASP_COMMIT=a78a96e2c96e2b638a41fa5ff6931890157a02df
BUILD_DIR=${BUILD_DIR:-$HOME/.cache/dijo-tv-relay}
REPO_ROOT=$(cd "$(dirname "$0")/../.." && pwd)
JNILIBS="$REPO_ROOT/tvapp/app/src/main/jniLibs"
ANDROID_API=28   # = minSdk of the app

mkdir -p "$BUILD_DIR"
SRC="$BUILD_DIR/clasp-$CLASP_COMMIT"
if [ ! -d "$SRC" ]; then
  if [ ! -d "$CLASP_SRC/.git" ]; then
    CLASP_SRC="$BUILD_DIR/clasp-git"
    [ -d "$CLASP_SRC/.git" ] || git clone --filter=blob:none https://github.com/lumencanvas/clasp.git "$CLASP_SRC"
  fi
  mkdir -p "$SRC"
  git -C "$CLASP_SRC" archive "$CLASP_COMMIT" | tar -x -C "$SRC"
  # Pinned lockfile kept in this repo (tvapp/relay/Cargo.lock), from the proven build.
  cp "$REPO_ROOT/tvapp/relay/Cargo.lock" "$SRC/deploy/relay/Cargo.lock"
  # Static OpenSSL: one extra dependency line in the copy only.
  sed -i 's/^\[dependencies\]$/[dependencies]\nopenssl = { version = "0.10", features = ["vendored"] }/' \
    "$SRC/deploy/relay/Cargo.toml"
fi
cd "$SRC/deploy/relay"
# The workspace's rust-toolchain.toml says "stable" plus wasm; use the default toolchain.
export RUSTUP_TOOLCHAIN=${RUSTUP_TOOLCHAIN:-stable}

case "$MODE" in
  musl)
    # name:rust-target:android-abi
    TARGETS="aarch64-unknown-linux-musl:arm64-v8a armv7-unknown-linux-musleabihf:armeabi-v7a"
    if [ ! -x "$BUILD_DIR/venv/bin/cargo-zigbuild" ]; then
      python3 -m venv "$BUILD_DIR/venv"
      "$BUILD_DIR/venv/bin/pip" install -q ziglang==0.14.1 cargo-zigbuild==0.24.1
    fi
    export PATH="$BUILD_DIR/venv/bin:$PATH"
    BUILD="cargo-zigbuild build"
    ;;
  ndk)
    : "${ANDROID_NDK_HOME:?set ANDROID_NDK_HOME to an NDK r26+ install}"
    TARGETS="aarch64-linux-android:arm64-v8a armv7-linux-androideabi:armeabi-v7a"
    TC="$ANDROID_NDK_HOME/toolchains/llvm/prebuilt/linux-x86_64/bin"
    export CC_aarch64_linux_android="$TC/aarch64-linux-android$ANDROID_API-clang"
    export CARGO_TARGET_AARCH64_LINUX_ANDROID_LINKER="$CC_aarch64_linux_android"
    export CC_armv7_linux_androideabi="$TC/armv7a-linux-androideabi$ANDROID_API-clang"
    export CARGO_TARGET_ARMV7_LINUX_ANDROIDEABI_LINKER="$CC_armv7_linux_androideabi"
    export AR_aarch64_linux_android="$TC/llvm-ar" AR_armv7_linux_androideabi="$TC/llvm-ar"
    export PATH="$TC:$PATH"   # openssl-src's Configure looks for the NDK clang on PATH
    BUILD="cargo build"
    ;;
  *) echo "unknown MODE=$MODE" >&2; exit 2 ;;
esac

for pair in $TARGETS; do
  target=${pair%%:*}; abi=${pair##*:}
  rustup target add "$target" >/dev/null
  # Not --locked: adding openssl's vendored feature adds openssl-src to the lockfile;
  # every other crate stays at the version in tvapp/relay/Cargo.lock.
  $BUILD --release --target "$target"
  out="target/$target/release/clasp-relay"
  mkdir -p "$JNILIBS/$abi"
  cp "$out" "$JNILIBS/$abi/libclasprelay.so"
  file "$JNILIBS/$abi/libclasprelay.so"
  ls -l "$JNILIBS/$abi/libclasprelay.so"
done
