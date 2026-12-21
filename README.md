<div align="center">

[![English](https://img.shields.io/badge/Language-English-6d5df6?style=for-the-badge)](README.md)
[![فارسی](https://img.shields.io/badge/زبان-فارسی-00b894?style=for-the-badge)](README.fa.md)

</div>

<div align="center">

<img src="docs/veloce.svg" width="112" alt="Veloce logo" />

# Veloce

**A fast, modern VPN client for Android, powered by sing-box.**

[![Latest release](https://img.shields.io/github/v/release/frank-vpl/Veloce?style=for-the-badge&label=Latest%20release&color=6d5df6)](https://github.com/frank-vpl/Veloce/releases/latest)
[![Downloads](https://img.shields.io/github/downloads/frank-vpl/Veloce/total?style=for-the-badge&label=Downloads&color=00b894)](https://github.com/frank-vpl/Veloce/releases)
[![Android](https://img.shields.io/badge/Android-6.0%2B-3ddc84?style=for-the-badge&logo=android&logoColor=white)](https://github.com/frank-vpl/Veloce/releases/latest)
[![License](https://img.shields.io/badge/License-GPL--3.0-blue?style=for-the-badge)](LICENSE)

[Download](https://github.com/frank-vpl/Veloce/releases/latest) · [Changelog](CHANGELOG.md) · [Features](#features) · [Protocols](#protocols) · [Build](#build-from-source) · [Developer](#developer)

</div>

---

## Overview

Veloce is a native Android VPN client built with Kotlin and Jetpack Compose,
with the [sing-box](https://github.com/SagerNet/sing-box) core embedded
directly in the app. No separate core download, no external dependencies —
install the APK and connect.

It imports subscriptions and share links, measures real delay through the
proxy, and routes traffic with smart rules, including dedicated Iran routing
with bundled geoip/geosite rule sets.

## Features

- **Embedded sing-box core** — the full core ships inside the APK as a native library
- **Subscriptions & share links** — import profiles from URLs or pasted links
- **Real-delay testing** — measures actual HTTPS response time through each server
- **Smart routing** — Iran direct/proxy modes with bundled rule sets
- **Per-app proxy** — choose which apps go through the tunnel
- **Modern Material 3 UI** — clean, fast, dark-first design
- **Secure storage** — profiles kept in an encrypted vault
- **Kill switch & auto-connect** options for always-on protection

## Protocols

| Category | Supported |
| --- | --- |
| Proxy | VLESS · VMess · Trojan · Shadowsocks · Hysteria · Hysteria2 · TUIC · ShadowTLS · AnyTLS · Snell · SSH · Naive · SOCKS · HTTP |
| VPN endpoints | WireGuard · Tailscale · OpenConnect · OpenVPN · IKEv2 · SSTP · MASQUE |
| Transports | TCP · WebSocket · HTTPUpgrade · gRPC · QUIC |
| Security | TLS · REALITY · uTLS fingerprinting |

## Download

Get the latest signed APK from
[GitHub Releases](https://github.com/frank-vpl/Veloce/releases/latest).
Requires Android 6.0 (API 23) or newer.

## Build from source

Requirements: JDK 17, Go 1.26, Android SDK platform 37, NDK r28c.

```bash
export ANDROID_HOME=/path/to/android-sdk
bash build.sh
```

This downloads the sing-box core, builds it with gomobile into
`app/libs/veloce.aar`, runs the Go and Kotlin tests, and assembles the APK.

CI builds, tests, signs and publishes releases through GitHub Actions —
see `.github/workflows/android.yml`.

## Tech stack

| Layer | Technology |
| --- | --- |
| UI | Kotlin · Jetpack Compose · Material 3 |
| Core | Go · sing-box (libbox) · gomobile |
| Networking | OkHttp · coroutines |
| Build | Gradle · GitHub Actions |

## Developer

**Hossein Pira** — Telegram [@h3dev](https://t.me/h3dev) · GitHub [@frank-vpl](https://github.com/frank-vpl) · h3dev.pira@gmail.com

## License

Veloce is free software licensed under the
[GNU General Public License v3.0](LICENSE).


## Changelog

See [CHANGELOG.md](CHANGELOG.md) for what changed in every version.
