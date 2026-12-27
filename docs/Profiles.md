# Profiles and subscriptions

[Back to Veloce](../README.md) · [sing-box outbound reference](https://sing-box.sagernet.org/en/docs/configuration/outbound/) · [Endpoint reference](https://sing-box.sagernet.org/en/docs/configuration/endpoint/)

## Choose an import mode

| Input | Where to enter it | How Veloce treats it |
| --- | --- | --- |
| HTTP or HTTPS subscription | Servers → + → URL | Fetches a list after review. HTTP requires additional consent. A URL may contain a port, path and query; a trailing `#label` fragment (as many providers append, e.g. `.../sub.txt#(Provider.t.me)`, or a bare `#`) is accepted and ignored — the fragment is never sent to the server and the stored URL is kept without it. |
| One URI or many lines | Text or File | Parses individual connections. Lines starting with # or // are ignored. |
| Standard or URL-safe Base64 | Text or File | Decodes padded or unpadded data and up to three outer layers. |
| JSON, JSON array, JSON Lines | Text or File | Reads individual servers or recognized containers. |
| sing-box configuration | Text or File | Imports standalone nodes and compatible WireGuard endpoints. Listeners, provider controls and groups are not installed. |
| Native client configuration | Add manually → Config | Keeps tagged outbound chains, supported endpoints, DNS, route rules and inline rule sets subject to Android restrictions. |
| Clash YAML | Text or File | Paste or open a Clash/Clash.Meta `.yaml`/`.yml` config (detected by content, no separate button): its `proxies` entries are converted automatically, including common proxy types (VLESS, VMess, Trojan, Shadowsocks, Hysteria/Hysteria2, TUIC, WireGuard single-peer, HTTP/SOCKS, …) with their TLS and transport options where the Hiddify (x-ray, sing-box) core has an equivalent. Clash-specific `rules`, `proxy-groups`, `proxy-providers`/`rule-providers` and Clash-only plugin options remain outside the import — recreate routing with Veloce's custom routing rules and region routing, and prefer native sing-box JSON when exact option preservation matters. |
| VMess JSON, Xray, SIP008 | Text or File | Converts recognized VMess, vnext, servers and SIP008 entries. |
| Aether profile | Servers → + → Aether, or native Aether JSON via Text/File | A named Cloudflare WARP profile (`type: "aether"`, stable `aether_id`, settings under `aether`) with no server or config file. The bundled Aether core v2.5.0 registers a free identity, scans for a gateway and serves loopback SOCKS5 that the Hiddify (x-ray, sing-box) core dials. Protocol, scan mode, IP version, MASQUE transport, noize, ECH, fragmentation, manual peer, exit location, NAT64 (Gool), tunnel DNS and keepalive are editable from the pencil on its server row; the form also scans for an endpoint and generates WARP keys. Delay tests always use the URL test. Not available on 32-bit x86. |
| Psiphon profile / chain | Servers → + → Psiphon | Free Psiphon (official psiphon-tunnel-core v2.0.44, Psiphon-Labs, GPL-3.0) alone, or chained with any Hiddify (x-ray, sing-box) server protocol (VLESS, VMess, Trojan, Shadowsocks, Hysteria2, TUIC, WireGuard/OpenConnect/OpenVPN/IKEv2/SSTP/MASQUE/Tailscale endpoints, …), a Tor profile or an Aether profile, in either direction: server/Tor/Aether after Psiphon, or Psiphon after server/Tor/Aether (explicit Tor directions since 1.0.62; a partner carrying its own chain runs alone as one hop here). Exit country (Automatic or a Psiphon egress country, picked from a localized select box) and Psiphon transport (automatic / CDN fronting / direct) are selectable; the pencil edits a saved profile; the chain direction lives only in that profile, and connecting any other server/Aether profile never asks and connects directly. Psiphon runs as a child process serving loopback SOCKS5 that the Hiddify (x-ray, sing-box) core detours through (server-after-Psiphon) or that Aether dials through (Aether-after-Psiphon / Psiphon-after-Aether); Psiphon-after-server/Tor uses the Hiddify (x-ray, sing-box) core's Psiphon outbound with the chosen server/Tor as detour, validated at save time; Tor-after-Psiphon detours the Tor outbound through the Psiphon child's SOCKS5. Delay tests always use the URL test. Child-process modes need arm64-v8a, armeabi-v7a or x86_64; there is no 32-bit x86 Psiphon binary. Psiphon carries TCP; UDP may not pass through it. |
| WireGuard/AmneziaWG .conf | Text, File or QR | Detected by content in the File tab (no separate button); the server is named after the file (or a `# Name = ...` comment). Parses `[Interface]`/`[Device]`/`[Peer]` (PrivateKey, Address, DNS, MTU, PublicKey, PresharedKey, Endpoint, AllowedIPs, PersistentKeepalive) into a Hiddify (x-ray, sing-box) WireGuard endpoint. A file carrying any AmneziaWG key — Jc/Jmin/Jmax, S1-S4, H1-H4 (single values or ranges), I1-I5, HeaderProtectionKey (base64 or hex), ContentPaddingAddition, the 3.0 timers, RandomTrailers/DisableCookies (3.1) — imports as an AmneziaWG (`awg`) endpoint with every value kept; a plain file stays WireGuard. A PersistentKeepalive range (`25-35`) uses its lower bound, the core interval being fixed. Interface DNS is kept as DNS servers detouring through the endpoint. Shell hooks (PreUp/PostUp) are rejected. |
| OpenVPN .ovpn | Text or File | Detected by content and converted to a Hiddify (x-ray, sing-box) `openvpn-client` endpoint: `remote` (several become a servers list), `proto`, inline `<ca>`/`<cert>`/`<key>`/`<tls-auth>`/`<tls-crypt>`/`<tls-crypt-v2>`/`<auth-user-pass>` blocks, `data-ciphers` (including `setenv opt data-ciphers …`, with the legacy `cipher` line as the fallback), `auth`, compression and timers. An `auth-user-pass` profile without saved credentials imports as-is; connecting asks for the username and password first and saves them, and the pencil on its server row edits them later. Profiles referencing external certificate files and script hooks (up/down/plugin) are rejected with an explanation. |
| OpenConnect / IKEv2 profile files | Text or File | AnyConnect XML profiles (HostName/HostAddress/UserGroup) become `openconnect` endpoints; strongSwan `.sswan` JSON and Apple `.mobileconfig` IKEv2 payloads become `ikev2-client` endpoints. Missing credentials can be filled in afterwards from the pencil on the server row. |
| WireGuard, OpenConnect, OpenVPN, IKEv2, SSTP, MASQUE, Tailscale form | Servers → + → VPN | A full form per protocol (WireGuard private/peer keys, interface addresses, allowed IPs, MTU, keepalive; server, port, flavor/transport, username/password, auth group, server/client identity, pre-shared key, CA and client certificates, OpenVPN cipher/auth/TLS key; SSTP host header, EAP identity, auth methods, MPPE and TLS; custom MASQUE CONNECT-IP HTTP version, path, tunnel addresses and advertised routes; Tailscale auth key, control URL, hostname, exit node and accept/advertise route options) stored as a Hiddify (x-ray, sing-box) endpoint and validated by the core before saving. The pencil on the server row reopens it prefilled (multi-peer WireGuard keeps the full manual form), and the edit screen deletes the profile after confirmation. The MASQUE form is a custom CONNECT-IP client for your own MASQUE server, separate from Aether WARP. Tailscale needs an auth key from the Tailscale admin console for the first login (the core's interactive login URL is not shown in the app); the node identity is kept per profile on the device, so the key is only needed once. |
| Tor profile / chain | Servers → + → Tor | Free Tor alone, or chained Tor → server (any Hiddify (x-ray, sing-box) protocol), server → Tor, Psiphon after Tor, Tor after Psiphon, Aether after Tor, or Tor after Aether (WARP), saved as a Tor profile with pencil edit and delete-with-confirmation. Tor runs from the bundled Tor 0.4.9.18 binary (Guardian Project tor-android) that the Hiddify (x-ray, sing-box) tor outbound starts; arm64-v8a, armeabi-v7a and x86_64 only — Tor is unavailable on 32-bit x86. Optional exit country and bridge lines; obfs4, WebTunnel, Snowflake and meek bridges work via the bundled lyrebird pluggable-transport program, registered automatically. Since 1.0.62 the Tor form names the Psiphon/Aether directions explicitly (Psiphon after Tor via the core Psiphon outbound detouring through Tor; Tor after Psiphon via the Psiphon child's SOCKS5; Aether after Tor via its `--upstream` dial through a loopback chain inbound), and a partner carrying its own chain is listed and runs alone as one hop; see [Chaining](Chaining.md). Tor has no delay test in any mode or chain (no Test button; Test all skips it). Bridges are optional. The form can fetch them automatically, mirroring bridges.torproject.org/options: choose a bridge type (obfs4, WebTunnel, Snowflake, meek-azure or vanilla), tick IPv6 bridges only for IPv6 bridges, and fetch; lines are added to the bridges field for review and manual paste is never overwritten. obfs4/WebTunnel/vanilla come from the options result, Snowflake/meek-azure are Tor's public built-in bridges (IPv6 does not apply), and the fetch goes directly to bridges.torproject.org, not through Tor. If BridgeDB answers with a captcha, Veloce does not bypass it: it falls back to Tor's public default bridges and says so, or asks you to open the options page in a browser, solve the captcha there, and paste the lines. Free bridge lines are also available from the Tor Project's Telegram bot [@GetBridgesBot](https://t.me/GetBridgesBot) (or the **Open @GetBridgesBot on Telegram** button in the Tor form). |

Limits are 4 MiB per document, 1,500 unique endpoints per source and 3,000 stored entries overall. The importer removes exact duplicates within a source and displays skipped counts. An entirely failed refresh retains the previous list. A partially successful refresh replaces the list with the parsed entries. A selected server that disappears requires a new selection.

Duplicate names inside one source are shown exactly as named, with no numbering added — two configs with the same name display the identical name. The Hiddify (x-ray, sing-box) core uniquifies duplicate tags as `Name § 2`; Veloce strips that marker on import and refresh and when loading names stored by older versions (including the `(N)` numbering 1.0.41 added, when the base name is present in the same source; a genuinely unique config named `Name (2)` keeps its name), without changing any id, the selection or the subscription assignment. Opening a config's pencil edit always starts the Name field from
that config's own saved name — never the subscription or local-group
name — and saving preserves its id, the selection and its
subscription assignment (a local subscription keeps its own name).
Opening **Servers** starts filtered to the subscription (or local/manual group) that holds the currently selected config — All when nothing is selected — and the chips can be switched freely afterwards.

## Local subscriptions

A **local subscription** is a named group with no URL that you fill by
hand. Create one from **Servers → Sources → New subscription →
Local** (the same button's **External link** choice opens Add servers
preset to the URL type for a subscription link), or name a new one
while importing. Every local import — pasted text,
a file, a QR code, the manual form, an Aether, Psiphon or Tor profile or a VPN
profile — asks which local subscription the config goes into; remote
URL subscriptions are their own source and never ask. Inside a local
subscription's tab (its chip in the server list, or **Add configs** on
its Sources card) you can add configs one by one or as a whole list;
re-importing a config that is already there updates it instead of
duplicating it. Local subscriptions can be renamed and deleted like
other sources, and each config keeps its pencil edit. Profiles saved
before local subscriptions existed keep working exactly as they were.

## Protocol coverage

| Family | Input and options | Limits |
| --- | --- | --- |
| VLESS, VMess | Share URI, VMess Base64 JSON, Xray, Clash and native JSON. UUID, flow, VLESS Encryption (`encryption`), TLS, Reality, uTLS and the WS, HTTP, HTTPUpgrade, gRPC (custom-path `service_name`), QUIC, XHTTP, raw, mKCP and XDRIVE transports, plus FinalMask masks and RMUX multiplex. | XHTTP `extra`/`xmux` and provider-specific packet options are edited field by field in the manual form or as JSON. |
| Trojan | URI, Clash, Xray, native JSON, TLS and compatible transports | Server-side options must match. |
| Shadowsocks | SIP002 or legacy Base64 links, SIP008, Clash, Xray and JSON. URI plugin handling for obfs-local and v2ray-plugin. | Clash plugins, ShadowsocksR and arbitrary external executables are excluded. |
| Hysteria and Hysteria 2 | hy, hysteria, hy2, hysteria2, Clash and native JSON | Use native fields for bandwidth, hopping and advanced obfuscation. |
| TUIC and AnyTLS | URI, compatible Clash nodes and native JSON | Require a compatible server and certificate. |
| HTTP, HTTPS, SOCKS4, SOCKS4a, SOCKS5 | Text with explicit proxy port or native JSON. Optional user and password. | A plain HTTP or SOCKS link does not encrypt the transport to the proxy. Use URL mode for a subscription. |
| SSH, Snell and ShadowTLS | Basic URI conversion and native fields | URI SSH expects a pinned host key. ShadowTLS typically needs a detour chain in Config. |
| Juicity, Mieru, ShadowQUIC, Sudoku, TrustTunnel | Native JSON and the manual form, field by field (Mieru `portBindings`, Sudoku key/table/HTTP mask, ShadowQUIC JLS user, TrustTunnel QUIC/TLS) | Server-side options must match the server exactly. |
| DNSTT, MasterDNS, Soar | Native JSON and the manual form (tunnel domain(s), resolvers, key/pubkey, smart-pool resolver pool) | DNS tunnels carry TCP; they always use the URL delay test (no fixed server to ping). |
| GooseRelay, Call, Bond | Native JSON and the manual form (script keys/tunnel key, call platform + join link + cookies, Bond nested outbounds as JSON) | Bond and Tunnel nested outbounds are edited as JSON objects. Always URL delay test. |
| MASQUE (WARP) outbound, WARP endpoint, AmneziaWG endpoint, Tunnel client endpoint, legacy WireGuard outbound, Xray outbound | Native JSON and the manual form (WARP mode wg/awg/masque/auto with profile, MASQUE device and WARP Scanner block; AmneziaWG `awg` obfuscation block; Xray `xconfig` as a JSON object) | WARP/AmneziaWG/Tunnel are persistent endpoints with no ping/Test, like WireGuard. The Tunnel server side and other server inbounds are not client profiles and are not offered. Aether (WARP) profiles remain the no-config free WARP route. |
| WireGuard | .conf file/text/QR, WG link, single-peer Clash and native endpoint JSON | Uses a userspace endpoint. Android system interfaces and kernel changes are excluded. |
| OpenConnect, OpenVPN client, IKEv2 client, SSTP client, MASQUE client, Tailscale | Add servers → VPN form, .ovpn/.sswan/.mobileconfig/AnyConnect profile files, or endpoint JSON | Run as endpoints inside the bundled Hiddify (x-ray, sing-box) core on every ABI (arm64-v8a, armeabi-v7a, x86_64, x86); no extra binary. Only the selected VPN endpoint is included in the tunnel config, so connecting never authenticates to every saved VPN at once. WireGuard, OpenConnect, OpenVPN, IKEv2, SSTP, MASQUE, Tailscale and Tor have no ping/Test in any delay mode (URL, TCP or ICMP), so their rows show no Test button and bulk Real Delay skips them. Interactive/SSO authentication that needs a browser is not driven by the form — use a cookie/token endpoint JSON via Add manually where the core supports it. |
| Selector, URLTest, Direct and Block | Named outbounds inside a reviewed Config | A group is not an individual test target. |
| Tor | Servers → + → Tor profile, or a raw Hiddify (x-ray, sing-box) `tor` outbound in JSON | Bundled Tor 0.4.9.18 binary (not on 32-bit x86); obfs4/WebTunnel/Snowflake bridges via bundled lyrebird. Explicit Psiphon-after-Tor / Tor-after-Psiphon / Aether-after-Tor directions since 1.0.62 (Aether via its `--upstream` dial; see Chaining). |
| NaiveProxy, Bridge, server endpoints and services | Require additional runtimes, privileged features or a server-oriented build | The default build does not provide these runtimes. For an Android environment with the required Cronet toolchain, WITH_NAIVE=1 adds the Naive outbound tag when binding the AAR. |

The manual editor uses the schema from the bundled version. A displayed field does not prove a specific Android system, server or transport combination will work. The core validates field types and references before saving manual entries. The subscription decoder supports common dialects and can omit unrecognized options. Prefer native JSON when precise option preservation matters.

## Manual server

Choose **Server**, select the protocol, enter credentials and expand TLS, transport or multiplex fields as needed. Choose **Endpoint** to create WireGuard, OpenConnect, OpenVPN, IKEv2, SSTP, MASQUE, Tailscale, AmneziaWG, WARP or Tunnel manually, field by field (WireGuard/AmneziaWG addresses and allowed IPs are comma-separated lists; certificates are PEM lines). The **Server** list also offers SSH, Juicity, Mieru, ShadowQUIC, Sudoku, TrustTunnel, DNSTT, MasterDNS, Soar, GooseRelay, Call, Bond, MASQUE (WARP), legacy WireGuard and Xray (`xray` with its `xconfig` JSON), and every transport the core supports — WS, HTTP, HTTPUpgrade, gRPC with a custom-path `service_name`, QUIC and the Xray transports XHTTP (host/path/mode/headers, padding and session options, `xmux`, separate download leg), raw, mKCP and XDRIVE — plus FinalMask masks on the dial fields, RMUX multiplex, the Shadowsocks `obfs-local` plugin fields and VLESS Encryption. Imported configs of these types open in the same form with their transport fields intact. Every server row, whatever its protocol — VLESS included — and whichever subscription it came from, has a pencil button that opens its full form and saves in place, preserving its id, the current selection and its subscription assignment; editing a subscription server warns that the next refresh may overwrite the change. Empty fields defer to the core. Use **Show all optional fields** for dial options. Use JSON for union types, maps, complex lists or a full client document. Switch back to Form to inspect a supported object. Save asks which local subscription the profile belongs to (or creates a new named one) and stores it encrypted there; the pencil on its server row edits it in place, and every edit screen can delete that config after a confirmation (deleting the running config stops the tunnel first).

The following documentation addresses and sample credentials do not connect to a real provider.

~~~json
{
  "type": "vless",
  "server": "vpn.example",
  "server_port": 443,
  "uuid": "11111111-2222-4333-8444-555555555555",
  "tls": {
    "enabled": true,
    "server_name": "vpn.example"
  },
  "transport": {
    "type": "ws",
    "path": "/connect",
    "headers": {"Host": "vpn.example"}
  }
}
~~~

## Native client configuration

Use **Config** when the original document uses tags or detours between servers. Supply a tagged default outbound and a matching route. Include an explicit DNS policy if a chain has special bootstrap requirements.

~~~json
{
  "outbounds": [
    {
      "type": "selector",
      "tag": "primary",
      "outbounds": ["edge"],
      "default": "edge"
    },
    {
      "type": "trojan",
      "tag": "edge",
      "server": "192.0.2.10",
      "server_port": 443,
      "password": "replace-this-demo",
      "tls": {"enabled": true, "server_name": "gateway.example"}
    }
  ],
  "route": {"final": "primary"}
}
~~~

Veloce creates a TUN named `vpn-in` and keeps control of the VPN addresses, MTU, stack, per-app policy, optional LAN listener and log level. It intercepts port 53 for the local VPN. Review all user-provided routing, including direct routes, before accepting the warning. Managed region routing, Mux, Fragment and FakeDNS overrides apply to standalone entries. They do not rewrite a full native document. If DNS is omitted, Veloce supplies a resolver using the default outbound.

A native file cannot start additional listeners, experimental management APIs, system tunnels, command hooks or local services. Arbitrary file references, insecure TLS settings and external rule sets are rejected. Inline client fields can be used where supported. Credentials are sensitive even when embedded in JSON.

## Deep link generator

Use the copy-link icon under Sources for an existing subscription. For a provider integration, use an encoded query parameter.

~~~python
from urllib.parse import urlencode, quote

provider = "https://provider.example/sub?account=demo&mode=full"
query = urlencode({"url": provider, "name": "Example"}, quote_via=quote)
print("veloce://import?" + query)
~~~

The hosts `import`, `add`, `sub` and `subscribe` are accepted. Prefer the canonical import format. The app also accepts a provider URL directly after the scheme. Use the Android package for an explicit intent when you control the calling app. Never store real tokens in test fixtures, screenshots, issue reports or public links.
