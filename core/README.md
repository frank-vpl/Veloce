<div align="center">

# Veloce Core

**The Go core of Veloce — sing-box embedded, profile parsing, routing and delay measurement.**

[![Go](https://img.shields.io/badge/Go-1.26-00add8?style=for-the-badge&logo=go&logoColor=white)](go.mod)
[![sing-box](https://img.shields.io/badge/sing--box-1.14.10-6d5df6?style=for-the-badge)](https://github.com/SagerNet/sing-box)
[![License](https://img.shields.io/badge/License-GPL--3.0-blue?style=for-the-badge)](../LICENSE)

</div>

---

## What it is

Veloce Core is the native engine behind the Veloce Android app. It wraps the
[sing-box](https://github.com/SagerNet/sing-box) `libbox` library and exposes
a narrow JNI boundary to Kotlin through
[gomobile](https://github.com/SagerNet/gomobile). The Android app owns the
`VpnService` and the TUN interface; the core owns everything network-related:
parsing profiles, building the sing-box configuration, DNS, routing and
real-delay measurement.

The core is compiled into `app/libs/veloce.aar` at build time and ships
inside the APK — there is no separate core download at runtime.

## Layout

| Path | Responsibility |
| --- | --- |
| `bridge/` | JNI boundary to Android: start/stop the service, network changes, delay measurement, config schema |
| `internal/feed/` | Profile parsing (share links, subscriptions, native configs), configuration building, DNS and routing policy |

## How it works

```text
Kotlin (VpnService, TUN fd)
        │  JNI (gomobile)
        ▼
bridge.Device ── Establish() / Shield(fd) / Networks()
        │
        ▼
internal/feed ── parse profile → build sing-box config (DNS, route, TUN)
        │
        ▼
sing-box libbox ── outbounds, endpoints, rule sets, TUN stack
```

1. Android establishes the VPN interface and hands the TUN file descriptor
   to the core through `Device.Establish()`.
2. `internal/feed` parses the selected profile — a share link, a
   subscription entry, a WireGuard profile or a native sing-box document —
   into a validated outbound or endpoint.
3. The configuration builder assembles the full sing-box document: TUN
   inbound (`mixed` stack, `strict_route`), DNS servers, routing rules and
   rule sets.
4. `libbox` starts the service with that configuration. Outbound sockets are
   protected from the tunnel through `Device.Shield(fd)`.
5. Network changes are reported from Android so the core can rebind to the
   new default interface without restarting the tunnel.

## DNS and routing

- **Remote DNS** (default `https://1.1.1.1/dns-query`) is resolved through
  the proxy; a bootstrap resolver handles infrastructure names such as the
  proxy server itself.
- **FakeDNS** is enabled by default, so apps receive fake IPs and domain
  routing stays accurate.
- **Iran routing** (optional): `.ir` domains, `geosite-ir` and `geoip-ir`
  rule sets go direct, and Iranian domains are resolved with the local
  system DNS (`direct-dns`) so they receive domestic answers — the same
  approach as Hiddify.
- **Bypass LAN** keeps private addresses outside the tunnel.
- DNS traffic on port 53 is hijacked into the core resolver; sniffing
  identifies protocols and domains for routing.

## Supported protocols

| Category | Supported |
| --- | --- |
| Proxy | VLESS · VMess · Trojan · Shadowsocks · Hysteria · Hysteria2 · TUIC · ShadowTLS · AnyTLS · Snell · SSH · Naive · SOCKS · HTTP · Tailcat |
| Endpoints | WireGuard · Tailscale · OpenConnect · OpenVPN · IKEv2 · SSTP · MASQUE |
| Transports | TCP · WebSocket · HTTPUpgrade · gRPC · QUIC |
| Security | TLS · REALITY · uTLS |

Build tags: `with_gvisor`, `with_quic`, `with_utls`, `with_grpc`,
`with_wireguard`, `with_tailscale`, `with_ikev2`, `with_sstp`, `with_dhcp`.
Naive outbound is opt-in with `WITH_NAIVE=1`.

## Real-delay measurement

`bridge/measure.go` measures actual HTTPS response time through a proxy
outbound — never a bare TCP handshake. No TUN listener, selector or direct
fallback is installed during measurement, so results reflect the real path
an app would take.

## Build

The core is built by the top-level script, which downloads sing-box, runs
the Go tests and binds the AAR:

```bash
export ANDROID_HOME=/path/to/android-sdk
bash ../build.sh --native-only   # core only
bash ../build.sh                 # core + APK
```

Requirements: Go 1.26, Android SDK platform 37, NDK r28c.

## Tests

```bash
go test ./internal/feed
go test -tags "with_gvisor,with_quic,with_utls,with_grpc,with_wireguard,with_tailscale,with_ikev2,with_sstp,with_dhcp,badlinkname,tfogo_checklinkname0" ./bridge
```

## License

GNU General Public License v3.0 — see [../LICENSE](../LICENSE).
