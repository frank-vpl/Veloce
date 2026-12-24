# Region Routing

[Documentation](README.md) · [Back to Veloce](../README.md)

Region routing keeps your region's websites and services on your direct
connection while everything else goes through the tunnel. Domestic sites
load faster, banking and government services that block foreign IPs keep
working, and your server bandwidth is saved for traffic that needs it.

Like Hiddify, Veloce supports these routing regions, picked in
**Routing → Region** with their flags:

| Region | Direct traffic |
| --- | --- |
| 🇮🇷 Iran | `.ir` domains, GeoSite-IR and GeoIP-IR lists |
| 🇨🇳 China | Chinese domains and IP ranges |
| 🇷🇺 Russia | Russian domains and IP ranges |
| 🇦🇫 Afghanistan | Afghan domains and IP ranges |
| 🇮🇩 Indonesia | Indonesian domains and IP ranges |
| 🇹🇷 Turkey | Turkish domains and IP ranges |
| 🇧🇷 Brazil | Brazilian domains and IP ranges |
| 🌍 Other | No region lists; everything follows the default route |

The region is sent to the Hiddify (x-ray, sing-box) core, which applies the matching
GeoSite/GeoIP rule sets. Iran is described in detail below; the other
regions work the same way with their own lists.

## Region routing

Open **Routing → Region routing** and pick a mode:

| Mode | Behavior |
| --- | --- |
| **Off** | Everything goes through the tunnel. |
| **Automatic** | `.ir` domains, the GeoSite list and the GeoIP list all connect directly. |
| **Custom** | You choose which lists go direct: GeoSite, GeoIP, or both. |

## The lists

- **GeoSite (`geosite-ir`)** — regional domain names. Matching domains
  connect directly.
- **GeoIP (`geoip-ir`)** — regional IPv4 and IPv6 ranges. Matching
  addresses connect directly, even when the domain is not regional.

Both rule sets are bundled in the APK, so routing works offline and from
the first connection.

## Local DNS for regional domains

Regional domains are resolved with your **local system DNS**
(`direct-dns`), not through the tunnel. This matters: if a regional site
is resolved through a foreign resolver, it may answer with a foreign CDN
address that then fails or loads slowly on the direct route. Local DNS
returns domestic answers, so the direct connection reaches the right
server — the same approach Hiddify uses.

All other domains keep using the resolver from [DNS settings](DNS.md)
through the tunnel, with FakeDNS keeping domain routing accurate.

## Bypass LAN

**Bypass local networks** keeps private addresses (your router, printer,
NAS and other devices on `192.168.x.x`, `10.x.x.x`, …) outside the
tunnel, so local services stay reachable while connected.

## Privacy note

Direct connections expose your real network address to those regional
sites — that is the point of the feature, but keep it in mind. If you
want everything hidden, set region routing to **Off**.
