#!/usr/bin/env bash
# ---------------------------------------------------------------------------
# Downloads the pinned Tor binary (Guardian Project tor-android
# 0.4.9.18.1, Tor 0.4.9.18, BSD-3-Clause) from Maven Central,
# verifies the AAR against its pinned SHA-256, and installs
# jni/<abi>/libtor.so into app/src/main/jniLibs/<abi>/ — the
# sing-box tor outbound execs it via executable_path (the bundled
# core's embedded Tor is not linked; see Tor.kt) — plus the AAR's
# res/raw/geoip and geoip6 country databases into
# app/src/main/assets/tor/. Tor needs that GeoIP data to resolve
# ExitNodes {CC} exit-country selection; without GeoIPFile a
# manual exit country can never match a relay (automatic worked).
# The AAR's Java service is not used. No 32-bit x86 build exists,
# so the x86 split ships without Tor and the app disables it there.
# ---------------------------------------------------------------------------
set -euo pipefail
cd "$(dirname "$0")/.."
TOR_VERSION="${TOR_VERSION:-0.4.9.18.1}"
TOR_SHA256="85083f2e4dcffdda46849b10cda81cbfaf7e484fb0fad3c23b91ee5f7c9ab061"
abis=(arm64-v8a armeabi-v7a x86_64)
missing=0
for abi in "${abis[@]}"; do
    [[ -s "app/src/main/jniLibs/$abi/libtor.so" ]] || missing=1
done
[[ -s "app/src/main/assets/tor/geoip" ]] || missing=1
[[ -s "app/src/main/assets/tor/geoip6" ]] || missing=1
if [[ "$missing" == 0 && "${UPDATE_CORE:-0}" != 1 ]]; then
    echo "Tor $TOR_VERSION already installed"
    exit 0
fi
tmp="$(mktemp -d)"
trap 'rm -rf "$tmp"' EXIT
curl --fail --location --retry 3 --max-time 600 \
    "https://repo1.maven.org/maven2/info/guardianproject/tor-android/$TOR_VERSION/tor-android-$TOR_VERSION.aar" \
    -o "$tmp/tor-android.aar"
echo "$TOR_SHA256  $tmp/tor-android.aar" | sha256sum --check --status || {
    echo "Tor AAR checksum mismatch" >&2
    exit 1
}
for abi in "${abis[@]}"; do
    mkdir -p "app/src/main/jniLibs/$abi"
    python3 -c "
import sys, zipfile
z = zipfile.ZipFile(sys.argv[1])
open(sys.argv[3], 'wb').write(z.read('jni/' + sys.argv[2] + '/libtor.so'))
" "$tmp/tor-android.aar" "$abi" "app/src/main/jniLibs/$abi/libtor.so"
    chmod 755 "app/src/main/jniLibs/$abi/libtor.so"
    echo "Installed libtor.so ($abi) Tor $TOR_VERSION"
done
mkdir -p "app/src/main/assets/tor"
for name in geoip geoip6; do
    python3 -c "
import sys, zipfile
z = zipfile.ZipFile(sys.argv[1])
open(sys.argv[3], 'wb').write(z.read('res/raw/' + sys.argv[2]))
" "$tmp/tor-android.aar" "$name" "app/src/main/assets/tor/$name"
    echo "Installed assets/tor/$name Tor $TOR_VERSION"
done
