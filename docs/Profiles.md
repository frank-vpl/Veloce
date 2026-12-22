# Profiles and subscriptions

[Back to Veloce](../README.md) · [sing-box outbound reference](https://sing-box.sagernet.org/en/docs/configuration/outbound/) · [Endpoint reference](https://sing-box.sagernet.org/en/docs/configuration/endpoint/)

## Choose an import mode

| Input | Where to enter it | How Veloce treats it |
| --- | --- | --- |
| HTTP or HTTPS subscription | Servers → + → URL | Fetches a list after review. HTTP requires additional consent. A URL may contain a port, path and query. |
| One URI or many lines | Text or File | Parses individual connections. Lines starting with # or // are ignored. |
| Standard or URL-safe Base64 | Text or File | Decodes padded or unpadded data and up to three outer layers. |
| JSON, JSON array, JSON Lines | Text or File | Reads individual servers or recognized containers. |
| sing-box configuration | Text or File | Imports standalone nodes and compatible WireGuard endpoints. Listeners, provider controls and groups are not installed. |
| Native client configuration | Add manually → Config | Keeps tagged outbound chains, supported endpoints, DNS, route rules and inline rule sets subject to Android restrictions. |
| Clash YAML | Text or File | Converts common `proxies` entries. Clash-specific rules and providers remain outside the import. |
| VMess JSON, Xray, SIP008 | Text or File | Converts recognized VMess, vnext, servers and SIP008 entries. |
| Aether profile | Servers → + → Aether, or native Aether JSON via Text/File | A named Cloudflare WARP profile (`type: "aether"`, stable `aether_id`, settings under `aether`) with no server or config file. The bundled Aether core v2.5.0 registers a free identity, scans for a gateway and serves loopback SOCKS5 that sing-box dials. Protocol, scan mode, IP version, MASQUE transport, noize, ECH, fragmentation, manual peer, exit location, NAT64 (Gool), tunnel DNS and keepalive are editable from the pencil on its server row; the form also scans for an endpoint and generates WARP keys. Delay tests always use the URL test. Not available on 32-bit x86. |
| WireGuard .conf | Text, File or QR | Parses `[Interface]`/`[Peer]` (PrivateKey, Address, DNS, MTU, PublicKey, PresharedKey, Endpoint, AllowedIPs, PersistentKeepalive) into a sing-box WireGuard endpoint. The **Import WireGuard .conf** button opens the file picker and names the server after the file. Interface DNS is kept as DNS servers detouring through the endpoint. Shell hooks (PreUp/PostUp) are rejected. |

Limits are 4 MiB per document, 1,500 unique endpoints per source and 3,000 stored entries overall. The importer removes exact duplicates within a source and displays skipped counts. An entirely failed refresh retains the previous list. A partially successful refresh replaces the list with the parsed entries. A selected server that disappears requires a new selection.

## Protocol coverage

| Family | Input and options | Limits |
| --- | --- | --- |
| VLESS, VMess | Share URI, VMess Base64 JSON, Xray, Clash and native JSON. UUID, flow, TLS, Reality, uTLS, WS, gRPC and supported HTTP transports. | Nonstandard VLESS encryption, XHTTP and provider-specific packet options can require a different core. |
| Trojan | URI, Clash, Xray, native JSON, TLS and compatible transports | Server-side options must match. |
| Shadowsocks | SIP002 or legacy Base64 links, SIP008, Clash, Xray and JSON. URI plugin handling for obfs-local and v2ray-plugin. | Clash plugins, ShadowsocksR and arbitrary external executables are excluded. |
| Hysteria and Hysteria 2 | hy, hysteria, hy2, hysteria2, Clash and native JSON | Use native fields for bandwidth, hopping and advanced obfuscation. |
| TUIC and AnyTLS | URI, compatible Clash nodes and native JSON | Require a compatible server and certificate. |
| HTTP, HTTPS, SOCKS4, SOCKS4a, SOCKS5 | Text with explicit proxy port or native JSON. Optional user and password. | A plain HTTP or SOCKS link does not encrypt the transport to the proxy. Use URL mode for a subscription. |
| SSH, Snell and ShadowTLS | Basic URI conversion and native fields | URI SSH expects a pinned host key. ShadowTLS typically needs a detour chain in Config. |
| WireGuard | .conf file/text/QR, WG link, single-peer Clash and native endpoint JSON | Uses a userspace endpoint. Android system interfaces and kernel changes are excluded. |
| Tailscale, OpenConnect, OpenVPN client, IKEv2 client, SSTP client and MASQUE client | Endpoint form or JSON when present in the compiled schema | Availability depends on build tags, platform support, inline credentials and interactive authentication requirements. |
| Selector, URLTest, Direct and Block | Named outbounds inside a reviewed Config | A group is not an individual test target. |
| NaiveProxy, Tor, Bridge, server endpoints and services | Require additional runtimes, privileged features or a server-oriented build | The default build does not provide these runtimes. For an Android environment with the required Cronet toolchain, WITH_NAIVE=1 adds the Naive outbound tag when binding the AAR. |

The manual editor uses the schema from the bundled version. A displayed field does not prove a specific Android system, server or transport combination will work. The core validates field types and references before saving manual entries. The subscription decoder supports common dialects and can omit unrecognized options. Prefer native JSON when precise option preservation matters.

## Manual server

Choose **Server**, select the protocol, enter credentials and expand TLS, transport or multiplex fields as needed. Empty fields defer to the core. Use **Show all optional fields** for dial options. Use JSON for union types, maps, complex lists or a full client document. Switch back to Form to inspect a supported object. Save creates an encrypted manual source that can be edited in Sources.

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
