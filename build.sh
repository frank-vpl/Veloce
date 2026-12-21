#!/usr/bin/env bash
set -euo pipefail
cd "$(dirname "$0")"
ROOT="$PWD"
: "${ANDROID_HOME:?Set ANDROID_HOME to the Android SDK}"
export ANDROID_SDK_ROOT="$ANDROID_HOME"
export ANDROID_NDK_HOME="${ANDROID_NDK_HOME:-$ANDROID_HOME/ndk/28.2.13676358}"
export ANDROID_NDK_ROOT="$ANDROID_NDK_HOME"
export PATH="$(go env GOPATH)/bin:$PATH"
test -f "$ANDROID_HOME/platforms/android-37/android.jar" || { echo "Install Android SDK platform 37"; exit 1; }
test -f "$ANDROID_NDK_HOME/source.properties" || { echo "Install Android NDK r28c"; exit 1; }
mkdir -p app/libs app/src/main/assets
assets="$ROOT/app/src/main/assets"
reference="${IR_RULE_REV:-rule-set}"
for key in geoip-ir geosite-ir; do
    file="$assets/$key.srs"
    if [[ ! -s "$file" || "${UPDATE_RULES:-0}" == 1 ]]; then
        url="https://raw.githubusercontent.com/Chocolate4U/Iran-sing-box-rules/$reference/$key.srs"
        curl --fail --location --proto '=https' --proto-redir '=https' --retry 3 --max-time 120 "$url" -o "$file.part"
        [[ "$(head -c 3 "$file.part")" == "SRS" ]] || { echo "Invalid $key rule set"; exit 1; }
        mv "$file.part" "$file"
    fi
    sha256sum "$file"
done
(
    cd core
    export GOBIN="$ROOT/core/.bin"
    export PATH="$GOBIN:$PATH"
    mkdir -p "$GOBIN"
    mobile=github.com/sagernet/gomobile
    version=v0.1.12
    go install "$mobile/cmd/gomobile@$version"
    go install "$mobile/cmd/gobind@$version"
    gofmt -w bridge/*.go internal/feed/*.go
    go mod tidy
    go get "$mobile/bind@$version"
    go mod verify
    go test ./internal/feed
    tags="with_gvisor,with_quic,with_utls,with_grpc,with_wireguard,with_tailscale,with_ikev2,with_sstp,with_dhcp,badlinkname,tfogo_checklinkname0"
    flags="-s -w -checklinkname=0 -X github.com/sagernet/sing-box/constant.Version=1.14.10"
    go test -tags "$tags" -ldflags "$flags" ./bridge
    if [[ "${WITH_NAIVE:-0}" == 1 ]]; then tags="$tags,with_naive_outbound"; fi
    gomobile bind -target "${TARGET:-android}" -androidapi 23 \
        -javapkg=com.pira.veloce -libname=veloce -tags "$tags" -ldflags "$flags" \
        -o "$ROOT/app/libs/veloce.aar" ./bridge
)
if [[ "${1:-}" == "--native-only" ]]; then exit 0; fi
if [[ -f gradlew ]]; then
    bash gradlew --no-daemon :app:testDebugUnitTest :app:assembleDebug
else
    gradle --no-daemon :app:testDebugUnitTest :app:assembleDebug
fi
echo "APK at $ROOT/app/build/outputs/apk/debug/app-debug.apk"
