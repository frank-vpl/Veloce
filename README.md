<div align="center">

[English](README.md) · [فارسی](README.fa.md) · [中文](README.zh.md) · [Русский](README.ru.md)

</div>

<div align="center">

<img src="docs/veloce.svg" width="112" alt="Veloce logo" />

# Veloce

**A fast, modern VPN client for Android, powered by the Hiddify (x-ray, sing-box), Aether (WARP), Psiphon and Tor cores.**

[![Latest release](https://img.shields.io/github/v/release/frank-vpl/Veloce?style=for-the-badge&label=Latest%20release&color=6d5df6)](https://github.com/frank-vpl/Veloce/releases/latest)
[![Downloads](https://img.shields.io/github/downloads/frank-vpl/Veloce/total?style=for-the-badge&label=Downloads&color=00b894)](https://github.com/frank-vpl/Veloce/releases)
[![Android](https://img.shields.io/badge/Android-6.0%2B-3ddc84?style=for-the-badge&logo=android&logoColor=white)](https://github.com/frank-vpl/Veloce/releases/latest)
[![License](https://img.shields.io/badge/License-GPL--3.0-blue?style=for-the-badge)](LICENSE)

[Download](https://github.com/frank-vpl/Veloce/releases/latest) · [Changelog](CHANGELOG.md) · [Documentation](docs/README.md) · [Features](#features) · [Protocols](#protocols) · [Build](#build-from-source) · [Developer](#developer)

</div>

---

## Overview

Veloce is a native Android VPN client built with Kotlin and Jetpack Compose,
with the [Hiddify (x-ray, sing-box) core](https://github.com/hiddify/hiddify-core) v6.2.1
embedded directly in the app, plus the bundled
[Aether core](https://github.com/CluvexStudio/Aether) **v2.5.0** for
Cloudflare WARP profiles, the Psiphon core and the bundled Tor core
**0.4.9.18** for Tor profiles. No separate core installation is
needed — install the APK and connect.

It imports subscriptions and share links, measures real delay through the
proxy, and routes traffic with smart rules, including dedicated routing
regions — Iran, China, Russia, Afghanistan, Indonesia, Turkey, Brazil
and Other, like Hiddify (x-ray, sing-box)
with bundled geoip/geosite rule sets.

## Features

- **Embedded Hiddify (x-ray, sing-box) core v6.2.1 and Aether core v2.5.0** — both cores ship inside the APK as native libraries, downloaded and SHA-256-verified at build time
- **Aether WARP profiles** — Add servers → Aether: connect through Cloudflare WARP with no server or config file; the bundled [Aether core](https://github.com/CluvexStudio/Aether) v2.5.0 (AGPL-3.0) registers a free identity and scans for a gateway (MASQUE / WireGuard / Gool / Gool classic / MASQUE-in-MASQUE), editable any time from the pencil on its server row. Not available on 32-bit x86, which has no upstream Aether binary
- **WireGuard, OpenConnect, OpenVPN, IKEv2, SSTP, MASQUE and Tailscale profiles** — Add servers → VPN: full form (WireGuard keys/addresses/allowed IPs/keepalive; server, flavor/transport, username/password, auth group, identities, pre-shared key, CA/client certificates, OpenVPN TLS key; SSTP host/identity/auth methods/MPPE; custom MASQUE CONNECT-IP with HTTP version, path and tunnel addresses — your own MASQUE server, separate from Aether WARP; Tailscale auth key, control URL, hostname, exit node and route options, with node identity kept on-device) running as endpoints inside the Hiddify (x-ray, sing-box) core on every ABI, editable from the pencil on its server row and deletable from the edit screen with confirmation; `.ovpn` (an `auth-user-pass` profile without saved credentials asks for its username/password at connect time), strongSwan `.sswan`, Apple `.mobileconfig` and AnyConnect XML profile files import from the File/Text tabs
- **Local subscriptions** — named groups with no URL: **Servers → Sources → New subscription → Local** creates one (or **External link** for a subscription URL, opening Add servers preset to the URL type), then add configs into it one by one or as a list (paste, file, QR, manual, Aether, VPN, Psiphon, Tor); every local import asks which local subscription it belongs to; opening **Servers** lands on the selected config's subscription (switch chips any time), and duplicate server names are shown exactly as named, with no numbering added
- ✏️ **Manual add & pencil edit for every protocol** — WireGuard, OpenConnect, OpenVPN, IKEv2, SSTP, MASQUE, Tailscale, AmneziaWG, WARP and Tunnel endpoints and every proxy protocol (SSH, Juicity, Mieru, ShadowQUIC, Sudoku, TrustTunnel, DNSTT, MasterDNS, Soar, GooseRelay, Call, Bond, MASQUE (WARP), legacy WireGuard and Xray) field by field, with Xray transports (XHTTP, XDRIVE, mKCP, raw), FinalMask, RMUX multiplex and VLESS Encryption; every server (VLESS included) editable in place, and deletable from its edit screen with confirmation
- 🌀 **Psiphon & proxy chaining** — free Psiphon alone, or chain any server (VLESS, VMess, Trojan, Shadowsocks, Hysteria2, TUIC, WireGuard, …) or Aether behind/before Psiphon, saved as a Psiphon profile (connecting never asks); exit country picked from a localized select box
- 🌗 **Dark / Light theme** — Settings → Appearance, applied app-wide (also while connected, no disconnect needed) and remembered, with readable accent contrast in both themes
- 🧅 **Tor profiles & chaining** — Add servers → Tor: free Tor alone (bundled Tor 0.4.9.18 binary; not on 32-bit x86), or chained as Tor → server, server → Tor, or Aether (WARP) → Tor, saved as a Tor profile; optional exit country and bridge lines — obfs4, WebTunnel and Snowflake bridges supported via bundled lyrebird. Bridges are optional — if Tor is filtered on your network, the Tor form can fetch bridges automatically (bridge type obfs4/WebTunnel/Snowflake/meek-azure/vanilla plus an IPv6 checkbox, mirroring bridges.torproject.org/options; if BridgeDB asks for a captcha, Veloce does not bypass it and falls back to Tor's public default bridges or asks you to solve it in the browser and paste), or you can get free bridge lines from the Tor Project's Telegram bot [@GetBridgesBot](https://t.me/GetBridgesBot) (or the **Open @GetBridgesBot on Telegram** button in the Tor form) and paste them into the Tor profile
- **VPN / Proxy service mode** — Settings → Service mode: VPN (default, Android VpnService TUN) or Proxy (no TUN; a local SOCKS5/HTTP mixed inbound on your custom port that other apps point at by hand), persisted across restarts
- **Custom routing rules** — Routing → Custom routing rules: your own rules by domain suffix/keyword, IP/CIDR, port or range, Android package name and process name (where supported), each routing to proxy, direct or block, with order (first match wins) and enable/disable, applied before region routing
- **LAN / Wi-Fi sharing** — Routing → LAN sharing: share the proxy with other devices as mixed SOCKS5+HTTP, SOCKS5 only or HTTP only, on a custom port, bound to all interfaces or the LAN address only, with optional username/password authentication, LAN IP display and a QR code for configuring another device; start/stop with the share toggle (sharing runs while connected)
- **One File tab for everything** — WireGuard/AmneziaWG `.conf`, OpenVPN `.ovpn`, `.txt`, `.json`, Clash `.yaml`/`.yml`, Base64, share links, SIP008 and VPN profile files are detected automatically by content. **Clash YAML import**: paste or open a Clash/Clash.Meta config and its `proxies` entries are converted automatically (common proxy types with their TLS/transport options); Clash-specific rules, proxy groups and providers are not imported — use Veloce routing rules and subscriptions for those, and native sing-box JSON when exact option preservation matters
- **Subscriptions & share links** — import profiles from URLs or pasted links
- **Exit location on Home** — while connected, the selected-server card shows the exit flag and city/country, looked up through the tunnel from [ipwho.is](https://ipwho.is) with [freeipapi.com](https://freeipapi.com) as fallback; once found it stays for the whole connection — switching tabs or apps does not look it up again, and it clears when you disconnect or switch server
- **Real-delay testing** — unified delay like Hiddify by default: the request runs twice on the same connection through each server and only the second is reported (Cold mode, URL/TCP/ICMP test types in Settings) (WireGuard, OpenConnect, OpenVPN, IKEv2, SSTP, MASQUE, Tailscale and Tor profiles have no ping/Test in any mode; Psiphon always uses the URL test); a bulk test probes the selected number of servers at once in parallel (Settings → Real Delay → "Servers tested at once", 1–32, default 32; each finished test immediately frees its slot for the next queued server), fast servers are not held back by slow ones, and each result appears as it lands; on Home the connected config's ping is shown under the power button and tapping it re-tests that config
- **Smart routing** — region routing (Iran, China, Russia, Afghanistan,
  Indonesia, Turkey, Brazil, Other) with direct/proxy modes and bundled
  rule sets
- **Per-app proxy** — choose which apps go through the tunnel
- **Modern Material 3 UI** — clean, fast, dark-first design
- **Secure storage** — profiles kept in an encrypted vault
- **Kill switch & auto-connect** options for always-on protection

## Protocols

| Category | Supported |
| --- | --- |
| Proxy | VLESS · VMess · Trojan · Shadowsocks · Hysteria · Hysteria2 · TUIC · ShadowTLS · AnyTLS · Snell · SSH · Naive · SOCKS · HTTP · Juicity · Mieru · ShadowQUIC · Sudoku · TrustTunnel · DNSTT · MasterDNS · Soar · GooseRelay · Call · Bond · MASQUE (WARP) · WireGuard (legacy) · Xray |
| VPN endpoints | WireGuard · Tailscale · OpenConnect · OpenVPN · IKEv2 · SSTP · MASQUE · AmneziaWG · WARP · Tunnel |
| Psiphon | Psiphon (free, exit-country select, proxy chaining) |
| Tor | Tor (free, bundled Tor Core 0.4.9.18, exit-country select, bridges, proxy chaining) |
| Transports | TCP · WebSocket · HTTPUpgrade · gRPC (custom path) · QUIC · Xray transports: XHTTP · XDRIVE · mKCP · raw · FinalMask · RMUX multiplex · Shadowsocks obfs plugin |
| Security | TLS · REALITY · uTLS fingerprinting |

## Download

Get the latest signed APK from
[GitHub Releases](https://github.com/frank-vpl/Veloce/releases/latest).
Requires Android 6.0 (API 23) or newer.

## Build from source

Requirements: JDK 17, Android SDK platform 37.

```bash
export ANDROID_HOME=/path/to/android-sdk
bash build.sh
```

This downloads the pinned Hiddify (x-ray, sing-box) core library into
`app/libs/hiddify-core.aar` and the pinned Aether core binaries into
`app/src/main/jniLibs/<abi>/libaether.so` (SHA-256-verified, arm64-v8a /
armeabi-v7a / x86_64), runs the Kotlin tests, and assembles the APK.

CI builds, tests, signs and publishes releases through GitHub Actions —
see `.github/workflows/android.yml`.

## Tech stack

| Layer | Technology |
| --- | --- |
| UI | Kotlin · Jetpack Compose · Material 3 |
| Cores | Hiddify (x-ray, sing-box) Core v6.2.1 (proxy, incl. Xray transports) · Aether Core v2.5.0 (Cloudflare WARP) · Psiphon Core v2.0.44 · Tor Core v0.4.9.18 |
| Networking | OkHttp · coroutines |
| Build | Gradle · GitHub Actions |

## Developer

**Hossein Pira** — Telegram [@h3dev](https://t.me/h3dev) · GitHub [@frank-vpl](https://github.com/frank-vpl) · h3dev.pira@gmail.com

## License

Veloce is free software licensed under the
[GNU General Public License v3.0](LICENSE). The tunneling engine is [Hiddify (x-ray, sing-box) core](https://github.com/hiddify/hiddify-core); every third-party component and its license text is listed in [licenses/README.md](licenses/README.md).


## Changelog

See [CHANGELOG.md](CHANGELOG.md) for what changed in every version.
