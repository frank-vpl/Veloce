#!/usr/bin/env bash
# ---------------------------------------------------------------------------
# Downloads the pinned Hiddify (x-ray, sing-box) core (unless already
# present, or UPDATE_CORE=1), then the Aether/Psiphon/Tor
# native libraries (scripts/aether.sh, scripts/tor.sh), runs
# the unit tests and builds a debug APK.
# With --native-only it stops after the native libraries.
# ---------------------------------------------------------------------------
set -euo pipefail
cd "$(dirname "$0")"
HIDDIFY_CORE_VERSION="${HIDDIFY_CORE_VERSION:-v6.2.1}"
mkdir -p app/libs
if [[ ! -s app/libs/hiddify-core.aar || "${UPDATE_CORE:-0}" == 1 ]]; then
    tmp="$(mktemp -d)"
    trap 'rm -rf "$tmp"' EXIT
    curl --fail --location --retry 3 --max-time 600 \
        "https://github.com/hiddify/hiddify-core/releases/download/$HIDDIFY_CORE_VERSION/hiddify-lib-android.tar.gz" \
        -o "$tmp/hiddify-lib-android.tar.gz"
    tar xzf "$tmp/hiddify-lib-android.tar.gz" -C app/libs
fi
sha256sum app/libs/hiddify-core.aar
bash scripts/aether.sh
bash scripts/tor.sh
if [[ "${1:-}" == "--native-only" ]]; then exit 0; fi
if [[ -f gradlew ]]; then
    bash gradlew --no-daemon :app:testDebugUnitTest :app:assembleDebug
else
    gradle --no-daemon :app:testDebugUnitTest :app:assembleDebug
fi
echo "APK at $PWD/app/build/outputs/apk/debug/app-debug.apk"
