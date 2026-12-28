<div align="center">

[English](README.md) · [فارسی](README.fa.md) · [中文](README.zh.md) · [Русский](README.ru.md)

<img src="docs/veloce.svg" width="120" alt="Veloce logo" />

# Veloce

**A fast, modern VPN client for Android, powered by the Hiddify (x-ray, sing-box), Aether (WARP), Psiphon and Tor cores.**

[![Latest release](https://img.shields.io/github/v/release/frank-vpl/Veloce?style=for-the-badge&label=Latest%20release&color=6d5df6)](https://github.com/frank-vpl/Veloce/releases/latest)
[![Downloads](https://img.shields.io/github/downloads/frank-vpl/Veloce/total?style=for-the-badge&label=Downloads&color=00b894)](https://github.com/frank-vpl/Veloce/releases)
[![Android](https://img.shields.io/badge/Android-6.0%2B-3ddc84?style=for-the-badge&logo=android&logoColor=white)](https://github.com/frank-vpl/Veloce/releases/latest)
[![License](https://img.shields.io/badge/License-GPL--3.0-blue?style=for-the-badge)](LICENSE)

[![Stars](https://img.shields.io/github/stars/frank-vpl/Veloce?style=flat-square)](https://github.com/frank-vpl/Veloce/stargazers)
[![Forks](https://img.shields.io/github/forks/frank-vpl/Veloce?style=flat-square)](https://github.com/frank-vpl/Veloce/forks)
[![Issues](https://img.shields.io/github/issues/frank-vpl/Veloce?style=flat-square)](https://github.com/frank-vpl/Veloce/issues)
[![Last commit](https://img.shields.io/github/last-commit/frank-vpl/Veloce?style=flat-square)](https://github.com/frank-vpl/Veloce/commits)

[Download](https://github.com/frank-vpl/Veloce/releases/latest) · [Getting started](docs/Getting-Started.md) · [Documentation](docs/README.md) · [Changelog](CHANGELOG.md) · [Discussions](https://github.com/frank-vpl/Veloce/discussions) · [Veloce Desktop](https://github.com/frank-vpl/Veloce-Desktop)

</div>

---

## Highlights

- **4 embedded cores** — Hiddify (x-ray, sing-box), Aether (WARP),
  Psiphon and Tor, with no separate core installation
- **Universal chaining** — any config can run after or before any
  other saved config, including Aether, Psiphon and Tor profiles
- **Real-delay testing** — true delay measured through the proxy,
  up to 32 servers tested at once in parallel
- **Smart routing** — region routing with bundled geoip/geosite
  rule sets, custom rules and per-app proxy
- **7 languages** — full interface localization, including
  right-to-left support for Persian and Arabic

## Screenshots

<div align="center">

<img src="docs/screenshots/home-dark.jpg" width="24%" alt="Veloce Home, dark theme" />
<img src="docs/screenshots/servers.jpg" width="24%" alt="Veloce Servers" />
<img src="docs/screenshots/routing.jpg" width="24%" alt="Veloce Routing" />
<img src="docs/screenshots/gps-spoofing.jpg" width="24%" alt="Veloce GPS Spoofing guide" />

<img src="docs/screenshots/home-light-teal.jpg" width="24%" alt="Veloce Home, light theme, teal accent" />
<img src="docs/screenshots/home-light-blue.jpg" width="24%" alt="Veloce Home, light theme, blue accent" />
<img src="docs/screenshots/home-light-pink.jpg" width="24%" alt="Veloce Home, light theme, pink accent" />
<img src="docs/screenshots/home-dark-pink.jpg" width="24%" alt="Veloce Home, dark theme, pink accent" />

</div>

## Overview

Veloce is a native Android VPN client built with Kotlin and Jetpack Compose.
The [Hiddify (x-ray, sing-box) core](https://github.com/hiddify/hiddify-core)
v6.2.1 is embedded directly in the app, together with the bundled
[Aether core](https://github.com/CluvexStudio/Aether) v2.5.0 for Cloudflare
WARP profiles, the Psiphon core v2.0.44 and the bundled Tor core 0.4.9.18
for Tor profiles. No separate core installation is needed — install the APK
and connect.

It imports subscriptions and share links, measures real delay through the
proxy, and routes traffic with smart rules, including dedicated routing
regions — Iran, China, Russia, Afghanistan, Indonesia, Turkey, Brazil and
Other, like Hiddify (x-ray, sing-box) — with bundled geoip/geosite rule sets.

Looking for the desktop version? See
[Veloce Desktop](https://github.com/frank-vpl/Veloce-Desktop) for Windows,
Linux and macOS.

## Features

### Connection and cores

- **Embedded Hiddify (x-ray, sing-box) core v6.2.1 and Aether core v2.5.0** — both cores ship inside the APK as native libraries, downloaded and SHA-256-verified at build time
- **Aether WARP profiles** — Add servers → Aether: connect through Cloudflare WARP with no server or config file; the bundled [Aether core](https://github.com/CluvexStudio/Aether) v2.5.0 (AGPL-3.0) registers a free identity and scans for a gateway (MASQUE / WireGuard / Gool / Gool classic / MASQUE-in-MASQUE), editable any time from the pencil on its server row. Not available on 32-bit x86, which has no upstream Aether binary
- **WireGuard, OpenConnect, OpenVPN, IKEv2, SSTP, MASQUE and Tailscale profiles** — Add servers → VPN: full form (WireGuard keys/addresses/allowed IPs/keepalive; server, flavor/transport, username/password, auth group, identities, pre-shared key, CA/client certificates, OpenVPN TLS key; SSTP host/identity/auth methods/MPPE; custom MASQUE CONNECT-IP with HTTP version, path and tunnel addresses — your own MASQUE server, separate from Aether WARP; Tailscale auth key, control URL, hostname, exit node and route options, with node identity kept on-device) running as endpoints inside the Hiddify (x-ray, sing-box) core on every ABI, editable from the pencil on its server row and deletable from the edit screen with confirmation; `.ovpn` (an `auth-user-pass` profile without saved credentials asks for its username/password at connect time), strongSwan `.sswan`, Apple `.mobileconfig` and AnyConnect XML profile files import from the File/Text tabs
- 🌀 **Psiphon & proxy chaining** — free Psiphon alone, or chain any server (VLESS, VMess, Trojan, Shadowsocks, Hysteria2, TUIC, WireGuard, …), Tor or Aether behind/before Psiphon (explicit **Tor after Psiphon** / **Psiphon after Tor** directions), saved as a Psiphon profile (connecting never asks); exit country picked from a localized select box
- 🧅 **Tor profiles & chaining** — Add servers → Tor: free Tor alone (bundled Tor 0.4.9.18 binary; not on 32-bit x86), or chained as Tor → server, server → Tor, Psiphon after Tor, Tor after Psiphon, Aether after Tor, or Tor after Aether (WARP), saved as a Tor profile; optional exit country and bridge lines — obfs4, WebTunnel and Snowflake bridges supported via bundled lyrebird. Bridges are optional — if Tor is filtered on your network, the Tor form can fetch bridges automatically (bridge type obfs4/WebTunnel/Snowflake/meek-azure/vanilla plus an IPv6 checkbox, mirroring bridges.torproject.org/options; if BridgeDB asks for a captcha, Veloce does not bypass it and falls back to Tor's public default bridges or asks you to solve it in the browser and paste), or you can get free bridge lines from the Tor Project's Telegram bot [@GetBridgesBot](https://t.me/GetBridgesBot) (or the **Open @GetBridgesBot on Telegram** button in the Tor form) and paste them into the Tor profile
- 🔗 **Universal chaining (1.0.61, completed in 1.0.62)** — every config can carry one optional second hop from its own add/edit form, **Alone by default**: this config after/before any other saved config (all protocols and endpoints plus Aether, Psiphon and Tor profiles — a partner that carries its own chain is listed too and runs alone as one hop in this chain, its saved chain unchanged), including Aether as the exit after a server/Tor via `--upstream` and explicit **Psiphon after Tor** / **Tor after Psiphon** / **Aether after Tor** directions in the Tor and Psiphon forms; blocked combinations are explained in the form ([docs/Chaining.md](docs/Chaining.md))
- **VPN / Proxy service mode** — Settings → Service mode: VPN (default, Android VpnService TUN) or Proxy (no TUN; a local SOCKS5/HTTP mixed inbound on your custom port that other apps point at by hand), persisted across restarts
- **Switch server without disconnecting** — change the server while connected and Veloce reconnects automatically; new servers can also be imported from any screen while connected

### Servers and import

- **Subscriptions & share links** — import profiles from URLs or pasted links
- **Local subscriptions** — named groups with no URL: **Servers → Sources → New subscription → Local** creates one (or **External link** for a subscription URL, opening Add servers preset to the URL type), then add configs into it one by one or as a list (paste, file, QR, manual, Aether, VPN, Psiphon, Tor); every local import asks which local subscription it belongs to; opening **Servers** lands on the selected config's subscription (switch chips any time), and duplicate server names are shown exactly as named, with no numbering added
- **One File tab for everything** — WireGuard/AmneziaWG `.conf`, OpenVPN `.ovpn`, `.txt`, `.json`, Clash `.yaml`/`.yml`, Base64, share links, SIP008 and VPN profile files are detected automatically by content. **Clash YAML import**: paste or open a Clash/Clash.Meta config and its `proxies` entries are converted automatically (common proxy types with their TLS/transport options); Clash-specific rules, proxy groups and providers are not imported — use Veloce routing rules and subscriptions for those, and native sing-box JSON when exact option preservation matters
- ✏️ **Manual add & pencil edit for every protocol** — WireGuard, OpenConnect, OpenVPN, IKEv2, SSTP, MASQUE, Tailscale, AmneziaWG, WARP and Tunnel endpoints and every proxy protocol (SSH, Juicity, Mieru, ShadowQUIC, Sudoku, TrustTunnel, DNSTT, MasterDNS, Soar, GooseRelay, Call, Bond, MASQUE (WARP), legacy WireGuard and Xray) field by field, with Xray transports (XHTTP, XDRIVE, mKCP, raw), FinalMask, RMUX multiplex and VLESS Encryption; every server (VLESS included) editable in place, and deletable from its edit screen with confirmation
- **Real-delay testing** — unified delay like Hiddify by default: the request runs twice on the same connection through each server and only the second is reported (Cold mode, URL/TCP/ICMP test types in Settings) (WireGuard, OpenConnect, OpenVPN, IKEv2, SSTP, MASQUE, Tailscale and Tor profiles have no ping/Test in any mode; Psiphon always uses the URL test); a bulk test probes the selected number of servers at once in parallel (Settings → Real Delay → "Servers tested at once", 1–32, default 32; each finished test immediately frees its slot for the next queued server), fast servers are not held back by slow ones, and each result appears as it lands; on Home the connected config's ping is shown under the power button and tapping it re-tests that config

### Routing and privacy

- **Smart routing** — region routing (Iran, China, Russia, Afghanistan, Indonesia, Turkey, Brazil, Other) with direct/proxy modes and bundled rule sets
- **Custom routing rules** — Routing → Custom routing rules: your own rules by domain suffix/keyword, IP/CIDR, port or range, Android package name and process name (where supported), each routing to proxy, direct or block, with order (first match wins) and enable/disable, applied before region routing
- **Per-app proxy** — choose which apps go through the tunnel (Routing → App selection: all apps, exclude selected apps, or only selected apps)
- **Per-app proxy Export/Import from clipboard** — Routing → App selection: **Export to clipboard** copies the current mode and app selection, and **Import from clipboard** restores them, for a backup or to move the same list to another phone. The format is v2rayNG-compatible, so a list copied in v2rayNG (or another V2Ray client) imports into Veloce and the other way round. See [docs/Per-App-Proxy.md](docs/Per-App-Proxy.md)
- **Quick Settings tile & home-screen widgets** — connect or disconnect the selected server with one tap, without opening the app; choose the detailed widget with live state and selected server, or the compact 1×1 widget with only the power button. They open Veloce instead when a permission, credential or warning screen has to come first
- **LAN / Wi-Fi sharing** — Routing → LAN sharing: share the proxy with other devices as mixed SOCKS5+HTTP, SOCKS5 only or HTTP only, on a custom port, bound to all interfaces or the LAN address only, with optional username/password authentication, LAN IP display and a QR code for configuring another device; start/stop with the share toggle (sharing runs while connected)
- **GPS Spoofing (Android)** — Settings → GPS Spoofing, off by default. A seven-language setup guide checks Android mock-location selection and uses approximate VPN exit coordinates for GPS/network and supported Android/Google fused providers while connected; restores on disable/disconnect. Mock locations are detectable and not hardware GPS spoofing. [Setup and limitations](docs/GPS-Spoofing.md)
- **Secure storage** — profiles kept in an encrypted vault

### Experience

- **Exit location on Home** — while connected, the selected-server card shows the exit flag and city/country, looked up through the tunnel from [ipwho.is](https://ipwho.is) with [freeipapi.com](https://freeipapi.com) as fallback; once found it stays for the whole connection — switching tabs or apps does not look it up again, and it clears when you disconnect or switch server
- 🌗 **Dark / Light theme** — Settings → Appearance, applied app-wide (also while connected, no disconnect needed) and remembered, with readable accent contrast in both themes
- **7 languages** — fully localized interface, including right-to-left layout for Persian and Arabic
- **Modern Material 3 UI** — clean, fast, dark-first design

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
Veloce requires Android 6.0 (API 23) or newer. Pick the build for your
device:

| Build | Who it is for |
| --- | --- |
| **arm64-v8a** | Most phones — start here |
| **armeabi-v7a** | Older 32-bit ARM devices |
| **x86_64** | Emulators and Chromebooks |
| **x86** | Legacy 32-bit x86 devices (no Aether, Psiphon or Tor) |
| **universal** | All architectures in one APK |

> Verify your download against the SHA-256 checksums published with each
> release before installing.

## Getting started

1. **Download and install** the APK for your device from the
   [latest release](https://github.com/frank-vpl/Veloce/releases/latest)
   (arm64-v8a for most phones).
2. **Add a server** — import a subscription URL, share link, file or QR
   code, add a config manually, or create a free Aether (WARP), Psiphon or
   Tor profile that needs no server of your own.
3. **Select and connect** — run a real-delay test to find the fastest
   server, select it, and tap the power button. The exit flag and
   city/country appear on Home once connected.

See the full [Getting started guide](docs/Getting-Started.md) and the
[documentation](docs/README.md) for details.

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

- **UI** — Kotlin · Jetpack Compose · Material 3
- **Cores** — Hiddify (x-ray, sing-box) · Aether (WARP) · Psiphon · Tor
- **Networking** — OkHttp · coroutines
- **Build** — Gradle · GitHub Actions

## Developer

**Hossein Pira** — Telegram [@h3dev](https://t.me/h3dev) · GitHub [@frank-vpl](https://github.com/frank-vpl) · h3dev.pira@gmail.com

Questions and ideas are welcome in
[Discussions](https://github.com/frank-vpl/Veloce/discussions); bugs can be
reported as [issues](https://github.com/frank-vpl/Veloce/issues).

## License

Veloce is free software licensed under the
[GNU General Public License v3.0](LICENSE). The tunneling engine is
[Hiddify (x-ray, sing-box) core](https://github.com/hiddify/hiddify-core);
every third-party component and its license text is listed in
[licenses/README.md](licenses/README.md). See [CHANGELOG.md](CHANGELOG.md)
for what changed in every version.
