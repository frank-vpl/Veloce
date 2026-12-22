# Getting Started

[Documentation](README.md) · [Back to Veloce](../README.md)

## Install

1. Download the latest signed APK from
   [GitHub Releases](https://github.com/frank-vpl/Veloce/releases/latest).
   The **universal** build works on every device; the split builds
   (`arm64-v8a`, `armeabi-v7a`, `x86_64`, `x86`) are smaller if you know
   your architecture.
2. Open the APK and allow installation from your browser or file manager
   when Android asks.
3. Veloce requires **Android 6.0 (API 23)** or newer. The Hiddify and
   Aether cores are embedded in the APK — there is nothing else to
   download.

## Add your first server

Veloce does not provide servers; bring your own from a provider you trust.

- **Subscription** — open **Servers → + → URL**, paste the subscription
  link from your provider, review it and import. HTTPS is recommended;
  plain HTTP needs an extra confirmation because it exposes your token.
- **Share link** — copy a `vless://`, `vmess://`, `trojan://`, `ss://` or
  similar link, then use **Servers → + → Text** and paste it. You can also
  import from a file, scan a QR code with the camera or from an
  image, or tap a `veloce://import` deep link.
- **Manual server** — **Servers → + → Add manually** opens a form for any
  supported protocol, or a JSON editor for full sing-box documents.
- **Aether (Cloudflare WARP)** — **Servers → + → Aether** creates a named
  WARP profile with no server or config file: the bundled Aether core
  registers a free identity and scans for a gateway (MASQUE / WireGuard /
  Gool / Gool classic / MASQUE-in-MASQUE). The first connection can take
  a while; tap the power button again to cancel. Edit it any time from
  the pencil on its server row. Not available on 32-bit x86.

Importing works **even while connected** — you never have to disconnect
to add, edit or refresh servers. See
[Profiles and subscriptions](Profiles.md) for every supported format.

## First connection

1. Pick a server in the list. Tap **Real Delay** to measure the actual
   HTTPS response time through each server and sort by the fastest.
2. Tap the power button on the home screen.
3. Android asks for VPN permission the first time — accept it. One VPN
   interface and one ongoing notification are created.
4. The home screen shows the connection state and session traffic.

## Switching servers

While connected, simply tap another server. Veloce reconnects
automatically with the new server — no need to disconnect first.

## Next steps

- [Region Routing](Iran-Routing.md) — keep your region's sites direct (Iran, China, Russia, Afghanistan, Indonesia, Turkey, Brazil, Other)
- [Per-App Proxy](Per-App-Proxy.md) — choose which apps use the tunnel
- [DNS](DNS.md) — resolver and FakeDNS options
- [FAQ](FAQ.md) — if something does not load
