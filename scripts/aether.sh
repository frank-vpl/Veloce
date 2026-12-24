#!/usr/bin/env bash
# ---------------------------------------------------------------------------
# Downloads the pinned Aether core (CluvexStudio/Aether v2.5.0,
# AGPL-3.0) Android binaries, verifies each archive against the
# SHA-256 published with the upstream release, and installs the
# `aether` executable as app/src/main/jniLibs/<abi>/libaether.so plus
# the archive's official psiphon-tunnel-core helper (Psiphon-Labs,
# GPL-3.0, v2.0.44) as libpsiphon.so, which the Aether core drives
# for Psiphon profiles and chains, plus pt/lyrebird as
# liblyrebird.so — Tor pluggable transports (obfs4, WebTunnel,
# Snowflake, meek) registered via ClientTransportPlugin. Legacy
# native-library packaging extracts all at install time. There is no upstream 32-bit x86
# Android binary, so the x86 split ships without Aether/Psiphon and
# the app disables them there.
# ---------------------------------------------------------------------------
set -euo pipefail
cd "$(dirname "$0")/.."
AETHER_VERSION="${AETHER_VERSION:-v2.5.0}"

# abi archive sha256 (from the release's SHA256SUMS.txt / .sha256 files)
assets=(
    "arm64-v8a aether-android-arm64.tar.gz 24e5ada7cab528da4c876c6686c3b67f3500a70e4a146139f18a620800c12c5f"
    "armeabi-v7a aether-android-armv7.tar.gz 15b30531c8357da2181f693cd4d5cc99f17db03b1b8c0f1f3493b41e73ea4581"
    "x86_64 aether-android-x86_64.tar.gz 5e821701ff77fb083f36101e3a7ed8417a38c407e204e5ff4b270c08221652df"
)

missing=0
for entry in "${assets[@]}"; do
    read -r abi _ _ <<<"$entry"
    [[ -s "app/src/main/jniLibs/$abi/libaether.so" ]] || missing=1
    [[ -s "app/src/main/jniLibs/$abi/libpsiphon.so" ]] || missing=1
    [[ -s "app/src/main/jniLibs/$abi/liblyrebird.so" ]] || missing=1
done
if [[ "$missing" == 0 && "${UPDATE_CORE:-0}" != 1 ]]; then
    echo "Aether core $AETHER_VERSION already installed"
    exit 0
fi

tmp="$(mktemp -d)"
trap 'rm -rf "$tmp"' EXIT
for entry in "${assets[@]}"; do
    read -r abi archive digest <<<"$entry"
    if [[ -n "${VELOCE_AETHER_ARCHIVE_DIR:-}" && -f "$VELOCE_AETHER_ARCHIVE_DIR/$archive" ]]; then
        cp "$VELOCE_AETHER_ARCHIVE_DIR/$archive" "$tmp/$archive"
    else
        curl --fail --location --retry 3 --max-time 600 \
            "https://github.com/CluvexStudio/Aether/releases/download/$AETHER_VERSION/$archive" \
            -o "$tmp/$archive"
    fi
    echo "$digest  $tmp/$archive" | sha256sum --check --status || {
        echo "Aether archive checksum mismatch: $archive" >&2
        exit 1
    }
    mkdir -p "app/src/main/jniLibs/$abi"
    tar xOzf "$tmp/$archive" aether >"app/src/main/jniLibs/$abi/libaether.so"
    chmod 755 "app/src/main/jniLibs/$abi/libaether.so"
    tar xOzf "$tmp/$archive" pt/psiphon-tunnel-core >"app/src/main/jniLibs/$abi/libpsiphon.so"
    chmod 755 "app/src/main/jniLibs/$abi/libpsiphon.so"
    tar xOzf "$tmp/$archive" pt/lyrebird >"app/src/main/jniLibs/$abi/liblyrebird.so"
    chmod 755 "app/src/main/jniLibs/$abi/liblyrebird.so"
    echo "Installed libaether.so + libpsiphon.so + liblyrebird.so ($abi) $AETHER_VERSION"
done
