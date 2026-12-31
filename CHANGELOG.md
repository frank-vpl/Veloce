<div align="center">

# Changelog

**Every Veloce release and what changed in it.**

[![Latest release](https://img.shields.io/github/v/release/frank-vpl/Veloce?style=for-the-badge&label=Latest&color=6d5df6)](https://github.com/frank-vpl/Veloce/releases/latest)
[![Downloads](https://img.shields.io/github/downloads/frank-vpl/Veloce/total?style=for-the-badge&label=Downloads&color=00b894)](https://github.com/frank-vpl/Veloce/releases)

</div>

All notable changes to Veloce are documented here, newest first.
Versions follow [Semantic Versioning](https://semver.org).

---

## [1.0.77] - 2026-12-31

### Changed
- **Reject QUIC is off by default** (Settings → Tunnel); turn it
  on only if QUIC causes trouble on your network.
- **"Update all"**: the refresh-all button label is shorter in
  every language so it no longer truncates.

## [1.0.76] - 2026-12-31

### Fixed
- **Copy** copies the plain subscription URL instead of a
  `veloce://import` private link.
- **Support / Website / Subscriptions** buttons only appear
  when the provider actually sends a usable link.

## [1.0.75] - 2026-12-31

### Fixed
- **Source card actions are reachable on every screen size**:
  Refresh and Delete were tiny icon buttons in an overflowing row
  and Delete could be pushed off the card on narrow phones
  (invisible for HTTPS subscriptions). Actions now sit in their
  own row as labeled buttons (Edit / Copy / Refresh / Delete),
  each at least 52dp tall with an equal share of the card width,
  so they stay visible and comfortable on phones and tablets.
  Reorder arrows and the Support / Website / Subscriptions
  buttons also get 48dp touch targets.

## [1.0.74] - 2026-12-31

### Fixed
- **Subscription card buttons** (Support / Website /
  Subscriptions) are smaller and stay on one line side by side.
- **No stray dot** at the end of the subscription volume bar.

### Added
- **Smart DNS in Add manually**: create a `dns://` profile by
  hand (server, transport, port, path), like Veloce Desktop.
- **Reorder groups**: up/down arrows on each Sources card move
  the group; the order is saved and also orders the filter chips.

## [1.0.73] - 2026-12-31

### Added
- **Smart DNS (`dns://`) profiles** from Veloce Desktop: `dns://`
  entries in subscriptions, pasted text and files (https/h3/tls/
  quic/tcp/udp, authenticated DoH paths kept private) connect
  DNS-only — traffic goes direct, resolution uses the chosen
  resolver, and known public resolvers are blocked on 443/853.
- **Reject QUIC setting** (Settings → Tunnel, on by default as
  before): reject web QUIC (UDP/443) in VPN mode so HTTP/3 falls
  back to TCP; turn it off to let QUIC through the tunnel.
- **Long-press the Quick Settings tile** to open Veloce.
- **Subscription account info** like Hiddify: when the provider
  sends `subscription-userinfo` / `profile-title` / `support-url`
  / `profile-web-page-url` headers (or body comments), the
  Sources card shows used/total volume with a progress bar, days
  left, and Support / Website / Subscriptions buttons.

## [1.0.72] - 2026-12-29

### Fixed
- **Session traffic totals no longer count local core hops**:
  Home Received/Sent came from Android's per-UID counters, which
  include the 127.0.0.1 hop between sing-box and child cores
  (Psiphon, Aether, Tor). Downloaded data was therefore counted
  again as Sent when the child core handed it to sing-box, and
  uploaded data again as Received, so a Psiphon session could show
  hundreds of MB "sent" with no real upload. The loopback
  interface delta is now subtracted from the UID delta, leaving
  the traffic that actually left and entered the device for any
  number of local hops; direct profiles are unchanged, and the
  totals never run backwards.

## [1.0.71] - 2026-12-29

### Added
- **Compact 1×1 home-screen widget**: a second Veloce widget
  with only the power button and no status or server text. It
  follows the same connect/disconnect rule as the existing
  widget and Quick Settings tile, including opening Veloce when
  a permission, credential or warning screen has to come first.

## [1.0.70] - 2026-12-28

### Fixed
- **Edit form keeps the config's own name**: opening the pencil
  edit of an Aether profile that lives in a subscription or local
  group filled the Name field with the subscription/group name
  instead of the config's saved name, so saving renamed the
  config. Every edit form (Aether, Psiphon, Tor, VPN and the
  manual form for all protocols/endpoints and imported configs)
  now starts from the config's own name; the id, selection and
  subscription assignment are preserved, and a local
  subscription keeps its own name when one of its configs is
  edited.

## [1.0.69] - 2026-12-28

### Fixed
- **Quick Settings tile colour follows the connection**: the tile
  now observes the live session while the panel is open and a
  disconnect is published the moment it is tapped, so the tile
  turns inactive (grey) right away instead of staying painted
  active (white) until the panel was reopened. Connecting paints
  it active the same way.
- **Home-screen widget loads**: the widget layout used a `Space`
  spacer, which RemoteViews cannot inflate in the launcher, so
  the picker preview and the placed widget both showed
  "Couldn't add widget". The layout now uses only
  RemoteViews-supported views, and the power icon turns dark on
  the mint circle while connected.
- **Home ping survives theme and language changes**: changing
  the theme, accent colour or language while connected wiped the
  measured ping and left Home on "Testing…" until the ping was
  tapped by hand. Only changing the delay test itself (URL,
  warm/cold, timeout, test type) clears the pings now, and then
  the connected config is measured again by itself.
- **Paste configuration box shrinks back**: the multiline paste
  field follows its content, growing as lines are pasted and
  shrinking back to one line when the text is deleted, instead
  of staying four lines tall while empty.

## [1.0.68] - 2026-12-28

### Added
- **Quick Settings tile and home-screen widget**: both show the
  connection state and the selected server, and a tap connects or
  disconnects that config without opening the app — the same rule
  as the Home power button. When a screen has to come first (no
  config selected, OpenVPN credentials to enter, a plain-link
  warning, or the one-time VPN permission) the tap opens Veloce
  instead, so no prompt or warning is skipped. Add the tile from
  the Quick Settings edit screen and the widget from the
  home-screen widget picker; both follow the app language and
  update on every connect/disconnect.

### Fixed
- **App selection takes less room**: the clipboard Export/Import
  card is compact (smaller padding, icon, text and buttons, with
  the full button labels visible), the app search field is
  shorter and the app rows are denser, so the app list gets
  noticeably more of the screen.
- **Selected config background in the light theme**: the selected
  server row (and the selected bottom-navigation tab and checked
  app rows) now uses an opaque soft accent gradient instead of a
  translucent wash. The see-through fill let the row's own shadow
  and the page glow show through its middle, which looked like
  glass; the selected state is now a clean, solid tint in both
  themes.

## [1.0.67] - 2026-12-28

### Added
- **Per-app proxy Export/Import from clipboard** (issue #4): the
  App selection screen copies the current mode and selected apps to
  the clipboard and restores them from it, for backups and moving
  the list between phones. The format matches v2rayNG and the other
  V2Ray clients (bypass flag line, then one package per line), so
  lists move between clients in both directions; import also accepts
  a plain package list, comma/semicolon separators and a JSON array,
  and drops duplicates and non-package text. Import replaces the
  on-screen selection and applies on Save.

### Changed
- **Refreshed UI across the app**: accent glows behind every screen,
  gradient cards with soft shadows, a floating bottom navigation
  with a gradient selected tab, screen titles with an accent bar,
  section labels with a gradient dot, a status pill and traffic
  cards on Home, card-style server and app rows with a clearer
  selected state, pill ping/test buttons, and smoother screen
  transitions. Dark and light themes, all seven languages and RTL
  layouts keep their contrast and alignment.
- **READMEs rewritten** in all four languages (English, Persian,
  Chinese, Russian) with an official structure: badges, highlights,
  grouped features, a per-architecture download table and getting
  started steps and a screenshot gallery (Home in dark/light themes
  and accent colours, Servers, Routing and the GPS Spoofing guide).
  Persian README numbers stay in English digits.

## [1.0.66] - 2026-12-27

### Fixed
- Subscription links carrying a `#` fragment import again: providers
  append labels such as `.../sub.txt#(Provider.t.me)` (or a bare
  trailing `#`), and the fragment — client-side only, never sent to
  the server — is now stripped instead of rejecting the whole link.
  The stored subscription URL is the clean link without the fragment,
  matching Desktop.
- OpenVPN .ovpn import now reads the legacy `ncp-ciphers` list
  (Windscribe and other providers) as `data_ciphers`, matching
  Desktop; large `reneg-sec` values already imported on Android.

## [1.0.65] - 2026-12-27

### Added
- Optional foreground Android location permission and a one-shot GPS guide
  check using Google fused location or a framework provider. Includes all
  seven UI languages and a shortcut to app permissions.

### Fixed
- Settings / GPS guide flicker during mock-provider retries: one periodic
  service refresh, stable status height and setup controls, and a persistent
  failure warning until a source recovers. Traffic counters update only the
  screens that display them.
- Google mock fixes confirm their submitted coordinates, retry failed
  operations with elapsed-time backoff, and complete pending cleanup before
  a new mock session.

## [1.0.64] - 2026-12-27

### Fixed
- **GPS Spoofing location stability:** synchronize both the exposed Android
  framework fused provider and the Google Play Services Fused Location
  Provider (global mock mode) with the VPN exit. Keep healthy mock providers
  installed when a single source fails, refresh about twice per second, and
  serialize Google mock enable/fix/disable callbacks. The guide reports
  synchronization, errors and pending restoration instead of prematurely
  claiming Active. Devices without Google Play Services retain Android
  framework support.

## [1.0.63] - 2026-12-27

### Added
- **GPS Spoofing** in Settings (off by default): Android framework mock
  GPS and network locations follow the approximate VPN exit coordinates
  when explicitly enabled. Includes a full-screen, seven-language
  manufacturer-aware setup guide, automatic permission/active-status checks,
  and restoration on disable or disconnect. Mock locations remain detectable;
  see [GPS Spoofing](docs/GPS-Spoofing.md).

## [1.0.62] - 2026-12-27

### Fixed
- **Tor/Psiphon chaining completed**: the Tor form now lists
  **Psiphon after Tor**, **Tor after Psiphon** and **Aether
  after Tor** explicitly (beside Tor after Aether), and the
  Psiphon form lists **Tor after Psiphon** and **Psiphon after
  Tor** (beside both Aether directions). Before, those
  combinations hid inside the server directions. Both directions
  really run: Psiphon first is the Psiphon child process's
  loopback SOCKS5 (Tor/server detours through it), Psiphon as
  the exit is the core's Psiphon outbound detouring through
  Tor/server, and Aether after Tor dials `--upstream` through
  Tor.
- **Chained partners are no longer hidden**: every partner
  picker (manual/v2ray, VPN endpoint, Aether, Psiphon and Tor
  forms) now lists Psiphon, Tor and Aether profiles even when
  they carry their own saved chain — e.g. a Psiphon profile set
  to Psiphon-after-server now appears in the Tor form and in a
  v2ray/Aether config's Chain picker. In the new chain such a
  partner runs alone as the single other hop (labelled "runs
  alone in this chain" in the picker); its saved chain is
  neither followed nor overwritten, and chains stay exactly
  two hops. Alone remains the default and chains saved by
  1.0.61 keep working unchanged.

---

## [1.0.61] - 2026-12-27

### Added
- **Universal two-hop chaining**: every config can now carry one
  optional second hop, chosen in its own add/edit form with
  **Alone as the default** — manual protocols and endpoints, the
  VPN endpoint form and the Aether form get a Chain select box
  (Alone / this config after the other / this config before the
  other) with a partner picker over every other saved config that
  runs alone (all protocols and endpoints plus Aether, Psiphon
  and Tor profiles). Psiphon/Tor partner pickers also accept the
  other special profiles where the wiring supports it. Aether as
  the exit after a server/Tor dials through the first hop with
  the Aether core's `--upstream`; Aether↔Aether and WireGuard /
  classic-Gool Aether exits are refused in the form with the
  reason, and an imported `detour` is never silently overwritten.
  Chained configs delay-test individually through both hops
  (Tor chains have no delay test, like Tor profiles); bulk
  testing is unchanged. Details and limits:
  [docs/Chaining.md](docs/Chaining.md).

### Fixed
- **Routing reset/update**: the core settings now always carry
  the route-rule list, even when empty, so deleting every rule or
  resetting routing really clears the old rules from the running
  core (an absent key kept them live). Routing/Settings autosave
  queues behind an in-flight save instead of dropping the edit,
  flushes when leaving the screen, and Reset saves the default
  explicitly right away. A routing change while connected still
  reconnects by itself.

---

## [1.0.60] - 2026-12-27

### Fixed
- **Connection hardening for Xiaomi/MIUI/HyperOS and other devices**:
  the foreground service now promotes itself before reading encrypted
  profiles, native startup/teardown and background delay-test cores
  share one ownership lock, reconnects keep the service alive, delayed
  callbacks from a cancelled attempt can no longer stop a fresh
  connection, and ON is only published once the local proxy and (in
  VPN mode) the Android TUN are ready. The network monitor follows
  physical (non-VPN) networks only, IPv4-only TUNs no longer get a
  fallback IPv6 default route, and a missing allow-listed package can
  no longer turn an only-selected-apps policy into all apps.
- **Lighter Home and startup**: the halo animation no longer
  recomposes the screen every frame (geometry, paths and brush are
  reused), background warm-up is skipped on low-RAM / under-4-GiB
  devices and with more than 200 nodes, core RPC clients are reused,
  and the debug Go GC/efence startup properties are gone. The default
  MTU for new profiles is now 1500; saved MTUs are unchanged.

### Added
- **Connection logs**: double-tap or long-press the Home logo/name to
  view the native core log stream (at most 400 messages in RAM,
  nothing copied or shared automatically), with level filtering,
  Clear and Copy. The log level setting now really drives collection;
  Off disables it.
- **Manual form**: common ordered ALPN presets plus custom ALPN,
  transport headers as editable key/value rows (string or
  array-valued headers preserved), and an explicit `allowInsecure`
  toggle (off by default) for TLS verification.

### Changed
- DNS labels now match what the Hiddify (x-ray, sing-box) core
  actually does: FakeDNS applies in real VPN mode only, Direct DNS
  makes the chosen resolver the direct resolver (server hostnames and
  direct routes), and the old "Disable DNS cache" switch is labeled
  **Shared DNS cache**, which is what `independent-dns-cache` means.
  Details and limits: [docs/Android-Connection-Hardening.md](docs/Android-Connection-Hardening.md).

---

## [1.0.59] - 2026-12-26

### Fixed
- **AmneziaWG `.conf` files import as AmneziaWG**: a WireGuard
  `.conf` carrying AmneziaWG keys (Jc/Jmin/Jmax, S1-S4, H1-H4 as
  values or ranges, I1-I5, HeaderProtectionKey in base64 or hex,
  ContentPaddingAddition, the 3.0 timers and the 3.1
  RandomTrailers/DisableCookies switches, in `[Interface]` or the
  3.x `[Device]` section) now becomes an `awg` endpoint with every
  obfuscation value kept, instead of silently dropping them and
  importing as plain WireGuard. Plain WireGuard files are
  unchanged. The same parser serves File, Text and QR import, and
  a `# Name = ...` comment names the server when the file has no
  name. A PersistentKeepalive range uses its lower bound.

### Changed
- Settings → Core versions: the Aether Core subtitle now says
  **Embedded VPN core · Cloudflare WARP** in all six languages.

---

## [1.0.58] - 2026-12-25

### Added
- **"Servers tested at once" is back as a select box**
  (Settings → Real Delay, 1–32, default 32), like the
  timeout and language select boxes. The selected number
  limits how many bulk delay tests run at once —
  disconnected source-routed URL probes, connected Warm
  native tests, and TCP/ICMP bulk tests — and each
  finished test immediately frees its slot for the next
  queued server, so slow servers still do not hold back
  fast ones and results still appear as they land.
  Manual single tests and the Home ping stay immediate.

---

## [1.0.57] - 2026-12-25

### Added
- **Home ping**: when the connected config has a delay test,
  its ping is measured once after connecting and shown under
  the power button on Home instead of the "Tap to disconnect"
  text; tapping it re-tests that config. Profiles with no
  delay test (WireGuard, OpenConnect, OpenVPN, IKEv2, SSTP,
  MASQUE, Tailscale, AmneziaWG, WARP, Tunnel and Tor) keep
  the "Tap to disconnect" text and are never tested.

---

## [1.0.56] - 2026-12-25

### Fixed
- **Bulk Real Delay, properly parallel**:
  - Prestart the disconnected delay-test core with the asynchronous Hiddify Start RPC and reuse it across tests of the same group.
  - Run independent, source-routed URL probes in a bounded 32-worker pool and deliver each completed result immediately, rather than retrying failures with the shared selector one by one.
  - Verify native source-to-outbound route mappings before reporting a local result; keep the per-tag native priority path as the Warm-mode compatibility fallback.
  - Enforce a whole-probe timeout, close active probe sockets on Stop, and discard results from cancelled/older UI runs.
  - Add a standalone JVM regression check and device-test checklist; an Android build/device test is still required.

---

## [1.0.55] - 2026-12-25

### Fixed
- **Bulk Real Delay starts at once (pre-release)**: the
  test core for the group on screen now starts ahead of
  the tap, when Servers opens, and stays warm between
  bulk tests of the same group, so tapping Real Delay
  fires every config's test at a core that is already
  running instead of cold-starting one and waiting
  seconds for the first result. It stops itself after
  three idle minutes, and connecting or switching group
  replaces it. Published as a pre-release for on-device
  testing; 1.0.54 stays the latest release.

---

## [1.0.54] - 2026-12-25

### Fixed
- **Bulk Real Delay starts at once, only the group on
  screen**: tapping Real Delay no longer waits seconds
  before the first test — the test core holds only the
  subscription/group being viewed, every config's test
  is fired in parallel without waiting for the previous
  ask or its answer, and each result is shown the moment
  it lands. The buggy 1.0.53 release was deleted.

---

## [1.0.53] - 2026-12-25

### Changed
- **Bulk Real Delay starts every server without waiting**:
  each config's test is fired one after another and the
  next starts at once, never waiting for an answer; every
  result is shown the moment it lands, so slow servers at
  the top of the list no longer hold back the fast ones
  behind them. The 1.0.51/1.0.52 group-request attempts
  were reverted before this release.
- **"Servers tested at once" setting removed** from
  Settings → Real Delay: there is no concurrency number
  to choose any more. TCP/ICMP bulk tests also start
  every probe at once.

---

## [1.0.50] - 2026-12-25

### Fixed
- **Bulk delay tests really run several at once**: each
  server is now asked for on the core's per-tag priority
  path, which runs at once beside the core's own
  monitoring cycle. The previous tags-list request queued
  behind that startup cycle (which tests every outbound),
  so with "Servers tested at once" at 5 the results still
  trickled in one by one. The sliding window is unchanged:
  five in flight, the moment one finishes the next starts.
- **No sequential tail**: servers the core tested and
  failed are reported failed at once instead of being
  re-probed one by one afterwards. URL-only kinds (DNSTT,
  Bond, Xray, ...) join the same window.
- **Manual ping during a bulk test is immediate**: tapping
  one server while the list is testing asks the running
  core for that server at once, beside the bulk window,
  instead of waiting for the whole list.

---

## [1.0.49] - 2026-12-25

### Changed
- **"Timeout per request" is a select box** (2-30
  seconds), like "Servers tested at once" and Language:
  no numeric field that can stick or fail to parse
  Persian digits.

---

## [1.0.48] - 2026-12-25

### Fixed
- **"Servers tested at once" is a select box** (1-10)
  instead of a numeric field: typing could leave the value
  stuck at 1 — clearing the field coerced 0 to 1 and
  Persian digits do not parse as a number — so bulk tests
  kept running one by one whatever was typed.
- **Sliding window on one core stream**: the bulk Warm URL
  test now keeps the chosen number of servers in flight on
  a single core UrlTest stream, asking for the next server
  the moment one finishes (result, error or deadline),
  instead of separate per-server requests that could queue
  behind each other in the core.

---

## [1.0.47] - 2026-12-25

### Changed
- **Bulk delay tests use a sliding window**: with "Servers
  tested at once" at 5, five servers are measured at the
  same time and the moment one finishes the next starts
  immediately — no waiting for a whole batch of five, and
  every result shows as soon as it lands. Manual single
  tests already start and report immediately.

---

## [1.0.46] - 2026-12-25

### Removed
- **Ping on Home**: the connected config is no longer
  measured automatically after connecting and Home shows no
  ping button; "Tap to disconnect" is back under the power
  button for every profile. Delay tests in the server list
  are unchanged.

---

## [1.0.45] - 2026-12-25

### Fixed
- **Bulk delay tests really run several servers at once**:
  1.0.44 still tested one by one on device. Its parallel
  workers were extra selector groups with their own mixed
  ports, but the Hiddify core builder discards extra selector
  groups and inbounds from the input config, so every worker
  was dropped and the test fell back to sequential. A bulk
  Warm URL test now asks the core itself (UrlTest, the
  mechanism Hiddify uses) in batches of "Servers tested at
  once" (1-10, default 5), connected and disconnected, with
  the same unified warm number; the settings now enable the
  core monitoring/unified-delay block that UrlTest needs.
  A server the core gives no result for falls back to the
  app-layer probe instead of failing. Single-server, Cold,
  chain, Aether/Psiphon/VPN and url-only profile tests keep
  the app probe; TCP/ICMP keep the same parallel count.

### Changed
- **Home ping button replaces "Tap to disconnect"**: while
  the connected config's ping button is shown under the
  power button, the "Tap to disconnect" text is gone;
  profiles with no delay test keep that text, and the power
  button still disconnects.
- **Language is a select box** in Settings: one closed row
  with the current language, opening the full list, instead
  of one row per language.

---

## [1.0.44] - 2026-12-25

### Added
- **Ping on Home after connecting**: when the connected config
  has a delay test, Home now measures it once right after the
  connection comes up and shows the result under "Tap to
  disconnect"; tapping the ping re-tests that same config.
  Endpoint and Tor profiles, which have no delay test, show
  nothing there, exactly as in the server list.

### Changed
- **Delay tests run several servers at once** instead of one
  by one: Settings → Real Delay → "Servers tested at once"
  takes 1-10 and defaults to 5. The URL test gives each
  parallel worker its own selector group and mixed port on
  the disconnected test core (a worker the core does not keep
  is dropped, falling back to fewer workers rather than
  failing nodes); TCP and ICMP tests use the same count.
  The live tunnel config carries the same extra workers, so
  bulk tests while connected run in parallel too without
  disturbing the connected server, which is restored after.
  Aether/Psiphon probe profiles still run one at a time
  because each starts its own child core.

---

## [1.0.43] - 2026-12-25

### Fixed
- **Real Delay now matches Hiddify's number**: the URL test used
  to send one cold GET through the local proxy and read the
  whole body, so it counted DNS inside the tunnel, the connect
  to the proxy server, the TLS/REALITY/WebSocket handshake, the
  connect to the test target and the full download — a server
  Hiddify showed at ~120 ms read ~600 ms here. The test is now
  the unified delay Hiddify uses: a HEAD request opens the
  connection, the same HEAD runs again on that same connection
  and only the second request is reported (either failing fails
  the test), for the mixed proxy and for Aether/Psiphon SOCKS5
  alike, over HTTP and HTTPS test URLs. Warm is the default
  now, including for settings saved before this release; Cold
  (one request including the connect) stays selectable in
  Settings → Real Delay, and the endpoint/Tor no-ping rules and
  the WireGuard retry are unchanged.

---

## [1.0.42] - 2026-12-24

### Changed
- **Duplicate server names are no longer numbered**: a config now
  shows its own name only, so duplicates display the identical
  name (for example two `Super Tunnel 1` rows) with no `§` marker
  and no `(2)` suffix. The core's trailing `§ N` marker is
  stripped on import, refresh, load and merge, and the `(N)`
  numbering 1.0.41 added to stored names is removed when the base
  name is present in the same source — a genuinely unique config
  legitimately named `Name (2)` keeps its name. Ids, the selection
  and the subscription assignment do not change, so no re-import
  is needed.

---

## [1.0.41] - 2026-12-24

### Fixed
- **Duplicate server names no longer show the core's `§` marker**:
  the Hiddify (x-ray, sing-box) core uniquifies duplicate tags as
  `Name § 2`, and that marker was shown verbatim in the server
  list. Duplicate names are now numbered `Name`, `Name (2)`,
  `Name (3)`, … on import and refresh, and names already stored
  with `§` are converted when they load — ids, the selection and
  the subscription assignment do not change, so no re-import is
  needed.
- **Servers opens on the selected config's subscription**: the
  server list now starts filtered to the subscription (or local /
  manual group) that holds the currently selected config instead
  of All; with no selection it still opens on All, and the chips
  can be switched freely after opening.

---

## [1.0.40] - 2026-12-24

### Changed
- **Core naming**: the embedded core is now named
  **Hiddify (x-ray, sing-box)** everywhere it is named — the About
  core list in the app, the READMEs, the docs, the licenses page
  and the repository description — instead of the previous
  sing-box-first naming. Aether (WARP) naming is unchanged.

### Fixed
- **Startup freeze on mid-range phones (e.g. Redmi Note 10)**:
  cold start no longer waits for the native
  Hiddify (x-ray, sing-box) core setup — the interface appears
  as soon as the profiles are read and the core warms up in the
  background a couple of seconds later (connecting, importing
  or delay-testing sooner still sets the core up on demand).
  The Vazirmatn and flag fonts are parsed once and cached
  instead of being re-parsed from assets on every
  recomposition, only the chosen language's string table is
  built (on a background thread) instead of all six on the
  main thread, and the update check and expired-subscription
  refresh are deferred until after the first frames.

---

## [1.0.39] - 2026-12-24

### Added
- **Every Hiddify-core protocol in manual add & pencil edit**:
  the Server list now also offers SSH, Juicity, Mieru,
  ShadowQUIC, Sudoku, TrustTunnel, DNSTT, MasterDNS, Soar,
  GooseRelay, Call, Bond, MASQUE (WARP), legacy WireGuard and
  Xray, and the Endpoint list adds AmneziaWG, WARP (wg/awg/
  masque/auto modes, MASQUE device and WARP Scanner) and
  Tunnel client — all field by field, validated by the
  sing-box (Hiddify) core before saving, and imported configs
  of these types edit in place without losing fields.
- **Xray transports in the manual form**: XHTTP (host, path,
  mode, headers, padding/session options, xmux and the
  separate download leg), XDRIVE, mKCP and raw join WS, HTTP,
  HTTPUpgrade, gRPC (custom-path `service_name`) and QUIC;
  plus FinalMask masks on the dial fields, RMUX multiplex,
  the Shadowsocks `obfs-local` plugin fields and VLESS
  Encryption. An imported XHTTP config now shows and edits
  its transport instead of hiding it.
- AmneziaWG, WARP and Tunnel profiles have no ping/Test, like
  the other endpoint protocols and Tor; DNSTT, MasterDNS,
  Soar, GooseRelay, Call, Bond, MASQUE (WARP) and Xray always
  use the real URL delay test, since they have no fixed
  server to ping.

---

## [1.0.38] - 2026-12-24

### Fixed
- **Subscription links that returned no servers on Android
  now import**: some providers decide what to return from
  the `User-Agent` header, and Android was sending
  `Veloce/<version> (sing-box)`. Those providers answered
  with an empty server list, so the import failed even
  though the same link worked in Veloce Desktop. Android
  now sends the same `Veloce/<version>` header as Desktop.

---

## [1.0.37] - 2026-12-24

### Fixed
- **Exit country no longer reloads when you move around the
  app**: the exit flag and city/country on the Home card were
  kept in the Home screen itself, so switching tabs, opening
  the server list or leaving Veloce and coming back threw the
  result away, flashed the globe and looked it up again. The
  lookup now runs once per connection from the tunnel service
  (first try 2 seconds after connecting, up to 5 tries through
  the tunnel, ipwho.is and freeipapi.com racing as before) and
  the result lives in the session state, so once received it
  stays until you disconnect or switch server/profile/chain/
  mode, which reconnects and looks up the new exit. A result
  that arrives after a disconnect or server switch is dropped
  instead of showing the previous exit.

---

## [1.0.36] - 2026-12-24

### Fixed
- **Tor bridge buttons no longer clip their text**: the
  **Fetch bridges automatically** and
  **Open bridges.torproject.org/options** buttons in the Tor
  profile form were side by side with a fixed height, so their
  wrapped labels were cut off. They are now stacked full-width
  with automatic height and centered text.

### Added
- **Open @GetBridgesBot on Telegram** button in the Tor profile
  form, next to the bridge fetch controls, opening the Tor
  Project's Telegram bot for free bridge lines. The new string
  is translated in all 6 in-app languages.

---

## [1.0.35] - 2026-12-24

### Added
- **Automatic Tor bridge fetch** in the Tor profile form,
  mirroring [bridges.torproject.org/options](https://bridges.torproject.org/options):
  pick a bridge type (obfs4, WebTunnel, Snowflake, meek-azure or
  vanilla), tick **IPv6 bridges only** if you need IPv6 bridges,
  and fetch — the lines are added to the bridges field for review
  before saving, and manual paste keeps working untouched.
  obfs4/WebTunnel/vanilla come from the options result for the
  chosen type and IPv6 choice; Snowflake and meek-azure are Tor's
  public built-in bridges (IPv6 does not apply to them). The
  fetch asks bridges.torproject.org directly, not through Tor,
  like opening its options page. **Captcha, honestly:** BridgeDB
  sometimes answers the options request with a captcha instead
  of bridge lines, and Veloce does not solve or bypass it — it
  then falls back to Tor's public default bridges (the
  no-captcha list Tor Browser's Connection Assist uses) and
  says so in the form, or, when that has nothing for the
  request, tells you to open the options page in your browser,
  solve the captcha there, and paste the lines (an **Open
  bridges.torproject.org/options** button sits next to Fetch).
  New strings are translated in all 6 in-app languages, and the
  stale bridge-help translation (claiming the transport program
  was not bundled) is fixed in all of them.

---

## [1.0.34] - 2026-12-24

### Fixed
- **Tor manual Exit Country works** (e.g. Germany): the profile
  already sent `ExitNodes {DE}` with `StrictNodes 1`, but Tor
  needs its GeoIP country databases to know which relays are in
  which country, and Veloce never bundled or pointed Tor at
  them — so a chosen exit country matched no relay and Tor
  could not build a circuit, while Automatic (no country
  restriction) worked. The Guardian Project tor-android AAR's
  `geoip`/`geoip6` databases now ship in the app assets
  (`scripts/tor.sh`, same pinned AAR and SHA-256), are copied to
  the app's private `filesDir/tor/` at start, and every tor
  outbound — Tor profiles in all chain modes and imported tor
  outbounds, in validation and at real start — gets
  `GeoIPFile`/`GeoIPv6File` in its torrc, like Veloce Desktop.
  CI now caches and verifies the GeoIP assets in every APK, and
  `build.sh` installs the Tor binary and databases too.

---

## [1.0.33] - 2026-12-24

### Fixed
- **Exit flag in VPN mode** (it only ever showed in Proxy mode,
  Tor included): the sing-box (Hiddify) core closes its local
  mixed port while the TUN is up unless `local-proxy-in-vpn` is
  set — with the VPN on it assumes every app already goes
  through the tunnel. Veloce itself sits outside its own VPN, so
  the Home exit-location lookup to 127.0.0.1:12334 was refused
  in VPN mode and only the globe icon showed, however long Tor
  had been connected and however well the same sites opened in
  the browser. The core settings now keep the loopback mixed
  port open in VPN mode (LAN access stays off), which also
  unbreaks the connected delay test and the LAN-sharing
  forwarder in VPN mode. Same schedule as before: first try
  2 seconds after connecting, five tries in total, globe only
  if every try fails.
- **Faster exit lookup**: ipwho.is and freeipapi.com now race in
  parallel with a 10-second cap each and the first answer wins,
  instead of one hung provider eating 15 seconds and the
  fallback another 15. freeipapi is asked at its redirect
  target directly, saving a round trip over Tor.

---

## [1.0.32] - 2026-12-24

### Fixed
- **Exit flag over Tor**: the Home card exit-location lookup
  (ipwho.is first, freeipapi.com fallback on every attempt) now
  waits out a slow Tor bootstrap instead of giving up before Tor
  is ready. First try is still 2 seconds after connecting, then
  spaced retries 5/10/15/20 seconds apart (5 tries in total),
  through the mixed inbound as an HTTP proxy with 15-second
  timeouts and a user agent, instead of SOCKS with 8-second
  timeouts and no user agent — so the flag and city/country show
  over Tor instead of only the globe icon (the globe still shows
  if every try fails). A result that lands after disconnecting or
  switching server is discarded.

### Removed
- Delay testing for Tor is gone entirely, in every delay mode
  (URL, TCP and ICMP) and every Tor chain mode: Tor rows no
  longer offer a Test button and Test all skips them, like
  WireGuard, OpenConnect, OpenVPN, IKEv2, SSTP, MASQUE and
  Tailscale.

### Changed
- README (English, Persian, Chinese, Russian) and docs now
  mention the Tor core alongside sing-box (Hiddify), Aether
  (WARP) and Psiphon, and that free Tor bridge lines are
  available (optional) from the Tor Project's Telegram bot
  [@GetBridgesBot](https://t.me/GetBridgesBot).

---

## [1.0.31] - 2026-12-24

### Fixed
- **Tor profiles failed to start** ("Could not start"): the bundled
  sing-box (Hiddify) core's embedded Tor is not linked (built
  without CGO), so its tor outbound tried to exec a `tor` program
  Android does not have. Veloce now bundles the official Tor
  0.4.9.18 binary (Guardian Project tor-android) and points the
  outbound at it, with a private per-profile data directory.
  Tor is unavailable on 32-bit x86 (no upstream build), like
  Aether/Psiphon. About now lists Tor Core 0.4.9.18.
- **obfs4, WebTunnel and Snowflake bridges work**: the bundled
  lyrebird pluggable-transport program is registered with Tor
  automatically, so pasted bridge lines of those types connect.
- **Custom routing rules could stop configs starting**: the rule
  sent to the core now uses exactly its route-rule fields (network
  as an enum string, single ports in port_range, no plural
  aliases), and pasted domains like `https://*.example.com/x` are
  cleaned to bare suffixes — block-domain rules included.

---

## [1.0.30] - 2026-12-24

### Added
- **SSTP, MASQUE and Tailscale in the VPN form**: Add servers → VPN
  now offers seven endpoint protocols. SSTP (host header, EAP
  identity, auth methods, MPPE, TLS), custom sing-box MASQUE
  CONNECT-IP (HTTP/3/2/1.1, path, tunnel addresses, advertised
  routes — your own MASQUE server, separate from Aether WARP) and
  Tailscale (auth key, control URL, hostname, exit node, accept/
  advertise routes, ephemeral; node identity kept per profile on
  the device) run as endpoints inside the bundled sing-box
  (Hiddify) core 6.2.1, with pencil edit and delete-with-confirmation
  like the other VPN profiles. Like WireGuard/OpenConnect/OpenVPN/
  IKEv2 they have no ping/Test in any delay mode.
- **Tor profiles**: Add servers → Tor. Tor runs embedded in the
  sing-box (Hiddify) core on every ABI (no extra binary): Tor alone,
  Tor → server, server → Tor, or Aether (WARP) → Tor, with optional
  exit country and bridge lines. Aether-after-Tor is not offered;
  pluggable transports such as obfs4 are not bundled.
- **VPN / Proxy service mode**: Settings → Service mode. Proxy mode
  runs no Android VpnService TUN; instead a local SOCKS5/HTTP mixed
  inbound listens on your custom port for apps you point at it.
  The choice and port persist; VPN stays the default.
- **Custom routing rules**: Routing → Custom routing rules.
  Domain suffix/keyword, IP/CIDR, port/range, Android package and
  process-name conditions routing to proxy, direct or block, in
  your order (first match wins), each enable/disable-able, applied
  before region routing in both VPN and Proxy modes.
- **LAN / Wi-Fi sharing customization**: mixed SOCKS5+HTTP, SOCKS5
  only or HTTP only; custom port; bind all interfaces or the LAN
  address only; optional username/password authentication (SOCKS5
  and HTTP); LAN IP display, tap-to-copy link and a QR code.
  Sharing is served by the app in front of the core's mixed inbound
  while connected.
- **Exit location on Home**: while connected, the selected-server
  card shows the exit flag (bundled flags font) and city/country,
  looked up through the tunnel from ipwho.is with freeipapi.com as
  fallback.

### Changed
- README (English/Persian/Chinese/Russian), docs, licenses and the
  in-app About now cover all of the above, including full Clash
  YAML import documentation. All new interface strings are
  translated in Persian, Arabic, Chinese, Russian, German and
  Turkish (RTL for Persian/Arabic).

## [1.0.29] - 2026-12-23

### Changed
- **New subscription on the Sources page**: the button is now simply
  "New subscription" (translated in all six interface languages).
  Tapping it offers two choices: **Local**, which opens the existing
  local-subscription creation flow, and **External link**, which opens
  the Add servers modal with the URL type already selected. The empty
  state offers the same single button and choice.

### Added
- **WireGuard in the VPN form**: Add servers → VPN now offers
  WireGuard alongside OpenConnect, OpenVPN and IKEv2 — server, port
  (default 51820), private key, interface addresses, peer public
  key, optional pre-shared key, allowed IPs, MTU and persistent
  keepalive, validated before saving and translated in all six
  interface languages. The pencil on a single-peer WireGuard row
  reopens the same form (multi-peer endpoints keep the full manual
  form, and WireGuard DNS dependencies survive an edit).

### Removed
- **No ping/Test for WireGuard, OpenConnect, OpenVPN and IKEv2**:
  they are persistent sing-box endpoints with no urltest support,
  and their ports answer neither TCP nor ICMP probes reliably, so
  the delay test was broken in every mode. Their rows no longer show
  a Test button or a ping result, and bulk Real Delay skips them in
  URL, TCP and ICMP modes alike. Connecting, editing and deleting
  these profiles are unchanged.

## [1.0.28] - 2026-12-23

### Fixed
- **OpenVPN `.ovpn` import with `auth-user-pass`**: provider profiles
  with a legacy `cipher` line (for example `cipher AES-256-CBC`) and
  the negotiated list in `setenv opt data-ciphers …` failed with
  "Import failed", because the converter passed the cipher to the
  core as a TLS-mode `cipher`, which only static-key mode accepts.
  The list now becomes `data_ciphers` and the cipher line its
  `data_ciphers_fallback`, for both UDP and TCP profiles. A profile
  without saved credentials imports as-is; connecting asks for the
  username and password first, saves them in the encrypted profile
  storage, and they stay editable from the pencil on the server row
  (which also keeps the imported data ciphers, fallback,
  `explicit-exit-notify` and `remote-cert-tls` instead of dropping
  them). The connect prompt and the new data-cipher fields are
  translated in all six interface languages.

### Added
- **Delete a config from its edit dialog**: every pencil edit screen
  (manual, OpenVPN/OpenConnect/IKEv2, Aether and Psiphon profiles)
  now has a "Delete this config" button with a confirmation dialog.
  Deleting the config the tunnel is running stops the tunnel first;
  a subscription config may come back on the next refresh, which the
  confirmation says. Translated in all six interface languages.

### Removed
- **No Psiphon chain question on connect**: connecting a server or
  Aether profile no longer opens the chain picker, and the "Ask
  Psiphon chain on connect" settings toggle is gone. The chain
  direction is chosen only in the saved Psiphon profile (Add servers
  → Psiphon, pencil to edit); every other profile connects directly
  as saved. A chain choice remembered by an older version is ignored.

## [1.0.27] - 2026-12-23

### Changed
- **Psiphon exit country is a select box**: the Psiphon profile form
  (add and pencil edit) and the connect-time chain picker now offer
  Automatic plus the Psiphon egress countries with localized names in
  all six interface languages, instead of typing a two-letter code.
  The stored value stays the ISO country code, and a previously saved
  code outside the list is kept as an option.
- **Add servers starts with no type chosen**: Add servers (and Add
  manually) show only a type select box and Close until you pick a
  type — URL, Text, File, Aether, VPN or Psiphon (Server, Endpoint or
  Config when adding manually, then its protocol) — instead of
  pre-selected tabs. Every existing add flow works as before once a
  type is chosen; editing a profile still opens on its own type.
- **Settings order**: only the app version and update controls are at
  the top now; About developer sits near the end, immediately before
  the core versions (sing-box (Hiddify), Aether, Psiphon and CPU
  architecture), which are the last card.
- **Settings never require disconnecting**: theme, language, accent
  and other appearance or non-tunnel settings apply live while
  connected; a tunnel-affecting change (DNS, routing, per-app mode,
  transport, LAN sharing, …) reconnects seamlessly by itself instead
  of asking you to disconnect first.
- **Light theme contrast**: the pastel accent (mint, glacier, rose)
  is unreadable as text on white, so the light theme uses deep
  variants of the same hues for accent text, icons, tabs, selects,
  buttons and dialogs, with white text on filled accent surfaces;
  violet, coral and muted text are deepened too. The dark theme is
  unchanged.

## [1.0.26] - 2026-12-23

### Added
- **About lists every bundled core with its version**: sing-box (Hiddify) Core 6.2.1, Aether Core 2.5.0 and Psiphon Core 2.0.44.
- **OpenConnect, OpenVPN and IKEv2 profiles**: Add servers → VPN has a
  full form per protocol — server and port, OpenConnect flavor
  (AnyConnect / GlobalProtect / Fortinet / F5 / Pulse / Network
  Connect) and auth group, OpenVPN transport, cipher, auth digest and
  tls-auth/tls-crypt key, IKEv2 server/client identity and pre-shared
  key, username/password and CA/client certificates everywhere —
  translated in all six interface languages and editable any time from
  the pencil on its server row. All three run as endpoints inside the
  bundled sing-box (Hiddify) core on every ABI (arm64-v8a,
  armeabi-v7a, x86_64 and x86); no extra binary is bundled. Only the
  selected VPN endpoint is included in the tunnel config, so
  connecting never authenticates to every saved VPN at once, and the
  app's own traffic stays outside the VPN so the endpoint cannot loop
  into its own tunnel. Credentials live only in the encrypted profile
  storage. Delay tests for these profiles always use the URL test,
  one profile at a time.
- **Manual add and pencil edit for every protocol**: Add manually
  creates WireGuard, OpenConnect, OpenVPN and IKEv2 field by field
  (addresses and allowed IPs as comma lists, certificates as PEM
  lines), and every server row — VLESS included, from any
  subscription — has a pencil that opens its full form and saves in
  place, preserving its id, the current selection and its
  subscription assignment.
- **Psiphon profiles and proxy chaining**: Add servers → Psiphon
  creates a free Psiphon profile — Psiphon alone, your chosen server
  (any sing-box protocol: VLESS, VMess, Trojan, Shadowsocks,
  Hysteria2, TUIC, WireGuard, OpenConnect/OpenVPN/IKEv2 endpoints, …)
  after Psiphon, Psiphon after that server, Aether after Psiphon, or
  Psiphon after Aether — with exit-country and transport choices,
  pencil edit and URL delay tests. Connecting any server or Aether
  profile also asks the chain direction at connect time (none,
  behind or before Psiphon, or Psiphon alone) and remembers the last
  choice (Settings → Appearance can turn the every-connect
  question off and reuse the last choice). Psiphon is the official psiphon-tunnel-core v2.0.44
  (Psiphon-Labs, GPL-3.0), shipped as `libpsiphon.so` from the same
  pinned, SHA-256-verified archives as the Aether core and driven
  through its local SOCKS5 port with sing-box detours
  (arm64-v8a, armeabi-v7a, x86_64; no 32-bit x86 binary, so Psiphon
  child-process modes are disabled there). Psiphon-after-server uses
  the sing-box (Hiddify) core's own Psiphon outbound detouring
  through the chosen server, validated against the core at save time.
- **Dark / Light theme**: Settings → Appearance picks the app theme,
  applied app-wide and persisted; dark stays the default.
- **Local subscriptions**: named groups with no URL. Create one under
  Servers → Sources (or name a new one while importing), then add
  configs into it one by one or as a whole list from its tab — paste,
  file, QR, manual form, Aether, VPN and Psiphon profiles all ask which local
  subscription a new local config belongs to. Re-importing a config
  that is already in the group updates it instead of duplicating it,
  local subscriptions rename and delete like other sources, and every
  config keeps its pencil edit. Existing profiles keep working
  exactly as before.

### Changed
- **One File tab for every format**: the separate **Import WireGuard
  .conf** button is gone. The File (and Text) import now detects by
  content — WireGuard `.conf`, OpenVPN `.ovpn` (inline certificates,
  tls-crypt/tls-auth, multi-remote), strongSwan `.sswan` and Apple
  `.mobileconfig` IKEv2 profiles, AnyConnect XML profiles, `.txt`,
  `.json`, Clash `.yaml`/`.yml`, Base64, share links and SIP008 —
  whatever the file extension says, with the picked file still shown
  by name with a check mark and toast.
- The core is now named **sing-box (Hiddify) Core** in the READMEs and the About section.
- The bundled sing-box (Hiddify) core is updated from v6.1.1 to
  v6.2.1 (the v6.1.1 Android archive is no longer published
  upstream); the OpenConnect/OpenVPN/IKEv2 endpoints and the
  Psiphon outbound ship in this core on every ABI.

---

## [1.0.25] - 2026-12-22

### Fixed
- **Servers without a ping** now keep their clean name and show a short
  "No ping" state instead of the raw connection error filling the card.
- **Importing a file** now also shows a toast over the Add servers
  dialog confirming the selected file by name.

---

## [1.0.24] - 2026-12-22

### Fixed
- **Selected file is shown by name** in Add servers: after picking a
  WireGuard `.conf` (or any import file) a check mark and the exact
  file name appear under the picker, so it is clear which file was
  chosen before importing.
- **WireGuard URL delay test**: the first request through a WireGuard
  endpoint only triggers the handshake, and a v4-only (or v6-only)
  tunnel cannot reach the probe host when DNS answers with the other
  family, so the test always failed. It now retries once against an
  IP literal of the tunnel's own family on the warmed-up handshake.

---

## [1.0.23] - 2026-12-22

### Added
- **Connecting animation on the home power button**, like the desktop
  app: while connecting (or disconnecting) the power icon is replaced
  by a rotating spinner with a pulsing centre, so it is clear the
  tunnel is still connecting. The button stays tappable to cancel;
  with Motion off the spinner is drawn statically.

---

## [1.0.22] - 2026-12-22

### Added
- **Aether core support**: Add servers → Aether creates a named
  Cloudflare WARP profile with no server, link or config file — the
  bundled Aether core (CluvexStudio/Aether v2.5.0, AGPL-3.0,
  SHA-256-verified at build time) registers a free identity, scans for
  a gateway and serves loopback SOCKS5 that sing-box dials. The form
  covers protocol (MASQUE / WireGuard / Gool / Gool classic /
  MASQUE-in-MASQUE), scan mode, IP version, MASQUE HTTP/3 or HTTP/2,
  noize obfuscation, ECH, ClientHello fragmentation, manual peer, exit
  location, NAT64 (Gool), tunnel DNS and WireGuard keepalive,
  translated in all six interface languages. A pencil button on the
  Aether server row reopens the form with every setting prefilled,
  preserving the profile id and selection. Aether runs as a child
  process from the app's native libraries; the app's own UID is
  excluded from the VPN so its gateway traffic goes direct and cannot
  loop into its own tunnel, and it is killed on disconnect and server
  switch. Identity state lives in the app's private files. Delay
  tests for Aether always use the URL test. Aether ships for
  arm64-v8a, armeabi-v7a and x86_64; on 32-bit x86, which has no
  upstream Aether binary, it is disabled with an explanatory message
  and other servers keep working.
- **Aether editor tools, like PattNG**: a Scan endpoint button runs
  the core with the form's settings and fills the manual peer with the
  gateway it finds, and Generate WARP keys registers fresh
  WireGuard/MASQUE identities (per protocol or all) — existing keys
  stay in place until the new ones are ready. Both are cancellable,
  and neither runs while an Aether session is connected.
- **Cancellable connecting**: while a connection is in flight (for
  example during Aether's gateway scan, which the home screen now
  shows as scanning) the power button stays clickable and tapping it
  again stops the attempt without an error message.
- The Aether core is now mentioned alongside the Hiddify core
  everywhere the project presents its cores: README (all languages),
  docs, licenses and the Settings About card, which shows only each
  core's name, version and status (Hiddify Core 6.1.1, Aether Core
  2.5.0).

---

## [1.0.21] - 2026-12-22

### Added
- **WireGuard .conf import**: Add servers now parses wg-quick
  `.conf` files natively (`[Interface]`/`[Peer]`: PrivateKey,
  Address, DNS, MTU, PublicKey, PresharedKey, Endpoint, AllowedIPs,
  PersistentKeepalive) and converts them to a sing-box WireGuard
  endpoint. Import works from the file picker (new **Import
  WireGuard .conf** button, server named after the file), pasted
  text, clipboard and QR content, with labels and messages in all
  six languages. Interface DNS is kept as DNS servers detouring
  through the endpoint; shell hooks (PreUp/PostUp) are rejected.

### Fixed
- **Servers screen spacing**: removed the empty gap left above the
  source filter chips after the server search field was removed.

---

## [1.0.20] - 2026-12-22

### Added
- **QR code scanning**: Add servers can now scan a QR code with the
  camera or read one from an image file; the decoded link or
  configuration fills the import form for review before importing.

### Removed
- **Server search and favorites**: the search field, star icons and
  favorites filter are gone from the Servers screen, along with the
  stored favorites list.

---

## [1.0.19] - 2026-12-22

### Fixed
- **Manual add form restored**: the form schema came from the old
  own core and was lost with it, leaving only raw JSON. A complete
  built-in sing-box schema now drives the form for every outbound
  (VLESS, VMess, Trojan, Shadowsocks, Hysteria2, Hysteria, TUIC,
  AnyTLS, ShadowTLS, SOCKS, HTTP, SSH, Snell, Naive, Tailcat) and
  endpoint (WireGuard, Tailscale, OpenConnect, OpenVPN, IKEv2,
  SSTP, MASQUE), with TLS/uTLS/REALITY, transports (WS, HTTP,
  HTTPUpgrade, gRPC, QUIC), multiplex and dial fields. Raw JSON tab
  stays.
- **RTL label spacing**: protocol dropdown label and value no
  longer stick together in Persian/Arabic.

---

## [1.0.18] - 2026-12-22

### Fixed
- **Exit IP stayed Iranian whichever server was selected**: since
  1.0.16 the tunnel config holds every node (so delay tests work
  while connected), and the Hiddify core discards our selector and
  builds its own "select" group defaulting to the "lowest" balancer
  - the fastest node, which from Iran is an Iran-exit node. The core
  is now told `default-proxy: first` (the chosen node is first in
  the config) and the chosen server is explicitly selected after
  the tunnel starts, so traffic exits through your server. Region
  bypass still applies only to the region's own domains/IPs.

---

## [1.0.17] - 2026-12-22

### Added
- **Three delay test types, selectable in Settings** (default: URL
  test): **URL test** measures a real request through each server,
  taken by the app itself over the core's local mixed proxy — no
  gRPC UrlTest stream involved; **TCP** connects directly to the
  server host:port; **ICMP** pings the server. Single and
  all-server tests respect the chosen type, results appear one by
  one, and connecting still cancels a running test immediately.
  While connected, URL test switches the selector per server and
  restores your server afterwards.
- **About developer** section in Settings: Hossein Pira, Telegram
  @h3dev, email and the GitHub project page, all tappable.

---

## [1.0.16] - 2026-12-22

### Fixed
- **Real Delay stream was being killed by our own timeout**: core
  updates are sparse — seconds apart for slow nodes (measured against
  the Hiddify core: updates at 1.2 s, 4.1 s, 5.6 s, result at 6.2 s
  for a 6 s-handshake node) — and the app put a 500 ms timeout on
  Wire's gRPC `receive()`. Cancelling that receive cancels the whole
  stream, so the first gap killed it and the test sat in "Testing..."
  until the deadline with no result. hiddify-app simply listens to
  the stream; the app now collects it into its own channel and times
  out on that instead. Results also appear one by one as they land,
  like Hiddify's proxies page, instead of all at the end.

- **Real Delay while connected** now tests each requested server
  individually: the tunnel config holds every profile node like
  hiddify-app's profile, instead of copying the active server's delay
  to all of them. Stale results from earlier cycles are ignored
  (only fresh `url_test_time` counts), UrlTest reply codes are
  checked, and the gRPC client no longer times out streaming reads.
- **Chained profiles keep their dependencies**: detour/domain-resolver
  outbounds, endpoints and DNS servers referenced by a node are
  preserved and included in rebuilt configs.

- **Custom region routing works**: GeoSite and GeoIP toggles are now
  sent to the core through its RouteRule API (the builtin
  bypassRegion rule, like hiddify-app), independently; before, Custom
  behaved exactly like Automatic. Rule-sets download remotely through
  the selector with a 5-day update interval and do not block startup
  (verified against the core); the delay-test core gets no route
  rules so downloads cannot slow a test. Region routing remains off
  by default.

### Changed
- **IPv6 is on by default** (prefer IPv6). Existing saved settings
  keep their old value until Reset to default.

## [1.0.14] - 2026-12-22

### Fixed
- **Real Delay results were read from the wrong stream**: the app read
  `MainOutboundsInfo`, which carries only each group's selected proxy
  (select → lowest → a single node), so every other tested server never
  reported a delay and read Failed. Proven against the Hiddify core
  itself with a VLESS-WS-TLS profile: the main list showed 1 of 3
  tested nodes, the full `OutboundsInfo` list — the one Hiddify's own
  proxies page reads — showed all of them with their real delays and
  errors. The app now reads the full list, for both the disconnected
  test core and the connected ping.

## [1.0.13] - 2026-12-22

### Fixed
- **Real Delay, again — with evidence**: reproduced on the Hiddify core
  itself. The core first runs its own monitoring cycle over every node
  (10 workers, up to ~10 s each), so with many servers UrlTest still hit
  "service not ready" after the fixed wait; the app now retries UrlTest
  until the core accepts it. Monitoring also reports an interim 65535
  ("unavailable for now", no error) at 4 s — recording that as final made
  slow VLESS nodes read Failed before their real result landed; only a
  real delay, or 65535 with an actual error, counts as final now. The
  wait scales with the server count, and a failed test now shows the
  core's real error message instead of a silent "Failed".

## [1.0.12] - 2026-12-22

### Fixed
- **Real Delay works**: the test core starts asynchronously and UrlTest
  was sent before it was ready ("service not ready"), so every server
  reported Failed. The app now waits for the core's WAITING/STARTED
  state like Hiddify, sends the tested tags in UrlTestRequest, sends the
  settings to the front core too, and uses `udp://` direct DNS.
- **Parallel single tests**: tapping Test on another server while one is
  testing now queues that test instead of being blocked.
- **Connecting cancels a running test immediately**: the delay test held
  the same lock as tunnel start, so connecting waited for the test. Tests
  now use their own lock and connecting stops the test core at once.
- **LAN sharing address**: enabling Share proxy on LAN now shows the
  phone's Wi-Fi IP and port (HTTP/SOCKS5) to use on other devices,
  tap to copy, refreshed when the network changes.

## [1.0.11] - 2026-12-22

### Fixed
- **RTL texts are right-aligned everywhere**: paragraph direction now
  follows the app language, so Persian/Arabic helper texts in Add server
  and Add manually stay right-aligned even when they start with a Latin
  word. Technical fields (subscription URL, JSON) stay left-to-right.
- **Real Delay fixed**: the tunnel config now has Hiddify's `select`
  selector group and the disconnected test core runs with the platform
  interface (local DNS), like hiddify-app's background core; servers no
  longer all report -1. Default test URL is Hiddify's.
- **Screenshots allowed everywhere**: the secure-window flag was removed
  from the whole app, including Add server and Add manually.

## [1.0.10] - 2026-12-22

### Fixed
- **Connect never waits for Real Delay**: tapping connect stops any running
  delay test automatically and connects immediately.
- **Routing regions like Hiddify**: Iran, China, Russia, Afghanistan,
  Indonesia, Turkey, Brazil and Other, with flags in the Routing page.
- **Complete translations**: every UI string, helper text and toast in
  all 6 languages (339 strings each).
- **Real Delay is real, like Hiddify**: the Hiddify core itself URL-tests
  every server through its proxy (background core, TUN off when
  disconnected) instead of a plain TCP connect.

## [1.0.9] - 2026-12-22

### Fixed
- **Tunnel brought in line with hiddify-app**: the core is set up exactly
  as Hiddify sets it up (fixAndroidStack, device memory limit, same
  base/working/temp directories), the default network is tracked with
  the best-matching network callback, and the front core no longer
  replaces the tunnel platform interface. Defaults now match Hiddify:
  IPv4-only, FakeDNS off, sing15 TUN stack, automatic DNS domain
  strategy, mixed port and NTP on.
- **Smaller APKs**: native libraries are stored compressed like
  Hiddify (legacy packaging) and release builds are minified.
- **Ping like Hiddify**: while connected, delay is measured by the
  core URL test through the tunnel.

## [1.0.8] - 2026-12-22

### Changed
- **Hiddify core**: Veloce now embeds the Hiddify core library
  (hiddify-core v6.1.1, GPL-3.0) instead of building its own sing-box
  core. Profile parsing, DNS, routing and the tunnel run on the same
  engine as Hiddify; the app UI, languages, settings and per-app proxy
  stay as they were. Iran routing uses the core's region rules.

## [1.0.7] - 2026-12-22

### Fixed
- **Remote DNS over TCP** (tcp://8.8.8.8) like Hiddify. UDP DNS cannot pass
  through VLESS WebSocket servers, which left sites stuck connecting.
- **Bug report template** expanded and linked to the docs folder; modern
  security policy page.

## [1.0.6] — 2026-12-22

### Fixed
- **Server domain resolution**: the server hostname now resolves through
  the phone's local DNS like Hiddify, instead of a direct foreign
  resolver that is filtered in Iran — this was breaking connections.
- **No DoH**: remote DNS is plain UDP (8.8.8.8) through the tunnel with
  FakeDNS on and MTU 9000, the Hiddify-style combination.

## [1.0.5] — 2026-12-22

### Fixed
- **Persian and Arabic titles** no longer break apart; letter spacing is
  disabled for right-to-left languages.
- **IPv6 preferred** by default, so IPv6 servers show their IPv6 address.

### Added
- **CPU architecture** shown in Settings; the update button downloads
  the APK built for your phone's architecture directly.

## [1.0.4] — 2026-12-22

### Fixed
- **Chrome and some apps not loading** on VLESS WebSocket configs while
  YouTube and Instagram worked: QUIC is now rejected so browsers fall
  back to TCP, sniffing overrides the destination, and the default IP
  strategy is IPv4 only — the same combination Hiddify uses.
- **Full translation** — titles, toggles, inputs and labels now go
  through translation everywhere, so no English remains in the UI.

### Added
- **IPv6 toggle** in DNS settings, beside the exact IP strategy picker.
- **Edit subscription** — change a subscription's name and URL from the
  servers page, even while connected.
- **Auto-save** — settings and routing save themselves; the Save button
  became **Reset to default** with a confirmation dialog.
- **Documentation** — complete `docs/` set linked from every README,
  Chinese and Russian READMEs, issue forms, PR template, security policy.

## [1.0.3] — 2026-12-22

### Added
- **Six languages** — Persian, Arabic, Chinese, Russian, German and
  Turkish with full UI translation, RTL layout and the Vazirmatn font
  loaded from assets like CCloud-Android so every Android version
  renders it.
- **App icons** in the per-app Exclude/Only selection list.
- **Split APKs** — universal plus per-ABI signed builds with checksums.
- **CI core cache** — the native core rebuilds only when it changes.
- **Third-party licenses** and this changelog.

## [1.0.2] — 2026-12-21

### Fixed
- **Partial connectivity** — some sites and apps did not load while other
  clients worked. Defaults are now the proven sing-box combination:
  `mixed` TUN stack, FakeDNS on, MTU 9000 and `strict_route`.
- **Iran routing DNS** — Iranian domains were routed direct but resolved
  through the proxy, so they received foreign CDN answers. `.ir` domains
  and the `geosite-ir` list now resolve with the local system DNS, the
  same approach as Hiddify.

### Added
- **Switch server while connected** — picking another server reconnects
  automatically; no more "disconnect first".
- **Import and edit while connected** — add subscriptions, import links,
  create or edit servers and refresh feeds without disconnecting.
- **Split APKs** — releases now ship the universal APK plus per-ABI
  builds (`arm64-v8a`, `armeabi-v7a`, `x86_64`, `x86`), each signed with
  its own SHA-256 checksum.
- **App icons** in the per-app selection list for Exclude and Only modes.
- **Six languages** — Persian, Arabic, Chinese, Russian, German and
  Turkish beside English, with full UI translation (280 strings),
  right-to-left layout for Persian and Arabic, and the Vazirmatn font
  (SIL OFL 1.1, license included).
- **Documentation** — modern README, Persian README (`README.fa.md`),
  Veloce Core README, privacy policy and contributing guide.
- **Third-party licenses** collected in `licenses/`.
- **CI core cache** — the native sing-box core is cached in GitHub
  Actions and only rebuilt when `core/` or `build.sh` changes.

### Changed
- Clean code pass: gofmt for Go, ktfmt for Kotlin, English header
  comments on every source file.
- Repository description refreshed.

## [1.0.1] — 2026-12-21

### Added
- **Modern signed release pipeline** — GitHub Actions builds the Go core,
  runs Go and Kotlin tests, signs the APK (v1+v2+v3, 16 KB page aligned)
  and publishes a GitHub release on demand.
- **Keystore generator workflow** — create a signing keystore from a form
  (alias, company, name, city, country, validity) and download JKS,
  PKCS12 and base64 outputs.
- **GPL-3.0 license** and a modern README with badges, feature list and
  protocol table.

### Fixed
- CI Android SDK setup: platform 37 package name, NDK path resolution.

## [1.0.0] — 2026-12-21

### Added
- **First public release.** Native Android VPN client built with Kotlin
  and Jetpack Compose, with the sing-box core embedded in the APK.
- Protocols: VLESS, VMess, Trojan, Shadowsocks, Hysteria, Hysteria2,
  TUIC, ShadowTLS, AnyTLS, Snell, SSH, Naive, SOCKS, HTTP; endpoints:
  WireGuard, Tailscale, OpenConnect, OpenVPN, IKEv2, SSTP, MASQUE.
- Subscriptions and share-link import, real-delay measurement through
  the proxy, Iran routing with built-in geoip/geosite rule sets,
  per-app proxy selection, encrypted profile vault.
