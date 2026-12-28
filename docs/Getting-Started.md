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
3. Veloce requires **Android 6.0 (API 23)** or newer. The Hiddify (x-ray, sing-box) and
   Aether cores are embedded in the APK — there is nothing else to
   download. On cold start the interface appears first and the
   cores warm up in the background, so mid-range phones do not
   freeze on the loading screen.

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
  supported protocol — including SSH, Juicity, Mieru, ShadowQUIC, Sudoku,
  TrustTunnel, the DNSTT/MasterDNS/Soar DNS tunnels, GooseRelay, Call,
  Bond, MASQUE (WARP), legacy WireGuard and Xray, with the Xray transports
  XHTTP, XDRIVE, mKCP and raw, FinalMask, RMUX multiplex and VLESS
  Encryption — or a JSON editor for full sing-box documents. AmneziaWG,
  WARP and Tunnel endpoints are in the same form under **Endpoint**.
- **WireGuard / OpenConnect / OpenVPN / IKEv2 / SSTP / MASQUE / Tailscale** — **Servers → + → VPN** opens a form
  for each protocol (server, username/password, certificates and more),
  running inside the Hiddify (x-ray, sing-box) core. An `.ovpn` file, a
  strongSwan `.sswan` profile, an Apple `.mobileconfig` or an AnyConnect
  XML profile imports directly from the **File** tab — formats are
  detected by content, so the same tab also takes WireGuard/AmneziaWG
  `.conf` (an AmneziaWG file keeps its Jc/S1/H1/I1 and 3.1 obfuscation
  values and imports as AmneziaWG; a plain file stays WireGuard),
  `.txt`, `.json`, Clash YAML, Base64 and share links.
- **Local subscription** — a named group with no URL. Create one under
  **Servers → Sources → New subscription → Local** (or pick
  **External link** there for a subscription URL), then add configs
  into it one by one or as a list; every local import asks which
  local subscription it belongs to.
- **Aether (Cloudflare WARP)** — **Servers → + → Aether** creates a named
  WARP profile with no server or config file: the bundled Aether core
  registers a free identity and scans for a gateway (MASQUE / WireGuard /
  Gool / Gool classic / MASQUE-in-MASQUE). The first connection can take
  a while; tap the power button again to cancel. Edit it any time from
  the pencil on its server row. Not available on 32-bit x86.
- **Psiphon & chaining** — **Servers → + → Psiphon** creates a free
  Psiphon profile, alone or chained with any server protocol, a Tor
  profile or an Aether profile in either direction (server/Tor/Aether
  after Psiphon, or Psiphon after server/Tor/Aether), with an exit country picked from a select box (Automatic by default).
  The chain direction is chosen only in this saved Psiphon profile —
  connecting a server or Aether profile never asks and connects
  directly. Chain Psiphon in front when your server is filtered, or
  behind it when Psiphon is.
- **Tor & chaining** — **Servers → + → Tor** creates a free Tor
  profile (bundled Tor binary; not on 32-bit x86), alone or chained
  Tor → server, server → Tor, Psiphon after Tor, Tor after Psiphon,
  Aether after Tor, or Tor after Aether (WARP), with an
  optional exit country and bridge lines (bridges are optional;
  the form can fetch them automatically by bridge type
  obfs4/WebTunnel/Snowflake/meek-azure/vanilla with an IPv6
  checkbox, like bridges.torproject.org/options — if BridgeDB
  asks for a captcha, Veloce does not bypass it and falls back
  to Tor's public default bridges or asks you to solve it in the
  browser and paste; free bridge lines are also available from
  the Tor Project's Telegram bot
  [@GetBridgesBot](https://t.me/GetBridgesBot)). The first Tor
  connection can take a while. Tor has no delay test.
- **Service mode** — **Settings → Service mode** chooses VPN
  (default; Android VPN tunnel for eligible apps) or Proxy (no
  tunnel; a local SOCKS5/HTTP proxy on your custom port that other
  apps point at by hand). The choice and port are remembered.
- **Custom routing rules** — **Routing → Custom routing rules**
  adds your own domain/IP/port/package/process rules routing to
  proxy, direct or block, in order, before region routing.
- **LAN / Wi-Fi sharing** — **Routing → LAN sharing** shares the
  proxy with other devices on your network (mixed SOCKS5+HTTP,
  SOCKS5 only or HTTP only; custom port; bind address; optional
  username/password; QR code). Sharing runs while connected.
- **Clash YAML** — paste or open a Clash/Clash.Meta config in the
  **Text** or **File** tab and its `proxies` are converted
  automatically; Clash rules/groups/providers are not imported
  (see [Profiles](Profiles.md)).
- **Theme** — **Settings → Appearance** switches the whole app
  between Dark (default) and Light; the choice is remembered.
  Settings never require disconnecting: appearance and language apply
  live while connected, and tunnel-affecting changes reconnect
  seamlessly by themselves.

Importing works **even while connected** — you never have to disconnect
to add, edit or refresh servers. See
[Profiles and subscriptions](Profiles.md) for every supported format.

## First connection

1. Pick a server in the list. Tap **Real Delay** to measure each
   server and sort by the fastest. By default this is the unified
   (Warm) delay like Hiddify: the test request runs twice on the
   same connection and only the second one is reported, so the
   number is one round trip through the server, not the whole
   cold connect. Settings → Real Delay can switch to Cold, or to
   TCP/ICMP tests. A bulk test runs the selected number of
   servers at once (Settings → Real Delay → "Servers tested
   at once", 1–32, default 32): each finished test
   immediately frees its slot for the next queued server,
   slow servers do not hold back fast ones, and each result
   appears as it lands. On Home, a connected config with a
   delay test shows its ping under the power button and
   tapping it re-tests that config.
   WireGuard, OpenConnect, OpenVPN, IKEv2, SSTP, MASQUE,
   Tailscale, AmneziaWG, WARP, Tunnel and Tor profiles have no ping/Test and are skipped.
2. Tap the power button on the home screen.
3. Android asks for VPN permission the first time — accept it. One VPN
   interface and one ongoing notification are created. (In Proxy
   service mode no VPN permission is asked and no tunnel is created;
   point your apps at the local SOCKS5/HTTP port instead.)
4. The home screen shows the connection state and session traffic.
   While connected, the selected-server card also shows the exit
   flag and city/country, looked up through the tunnel from
   ipwho.is with freeipapi.com as fallback. Once found it stays
   for the whole connection: switching tabs, opening the server
   list or leaving Veloce and coming back does not look it up
   again. It clears when you disconnect or switch server.

## Switching servers

While connected, simply tap another server. Veloce reconnects
automatically with the new server — no need to disconnect first.

## Next steps

- [Region Routing](Region-Routing.md) — keep your region's sites direct (Iran, China, Russia, Afghanistan, Indonesia, Turkey, Brazil, Other)
- [Per-App Proxy](Per-App-Proxy.md) — choose which apps use the tunnel
- Quick Settings tile & home-screen widgets — add the Veloce tile from the Quick Settings edit screen or either widget from the home-screen picker; the detailed widget shows status and the selected server, while the compact 1×1 widget has only the power button. A tap connects/disconnects the selected server, and opens the app instead when a permission, credential or warning screen has to come first
- [DNS](DNS.md) — resolver and FakeDNS options
- [FAQ](FAQ.md) — if something does not load
