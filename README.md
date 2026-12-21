<div align="center">

<img src="docs/veloce.svg" width="82" height="82" alt="Veloce" />

# Veloce

**Choose a route. Measure it. Connect.**

An English Android VPN client built with Kotlin, Jetpack Compose and a Go binding to sing-box.

**Android 6–17**  ·  **API 23–37**  ·  **sing-box 1.14.10**  ·  **com.pira.veloce**

[Releases](https://github.com/frank-vpl/veloce/releases) · [Build](#build) · [Profiles](docs/Profiles.md) · [Real Delay](#real-delay) · [Signing](#signing) · [Tests](docs/Testing.md)

</div>

---

> [!IMPORTANT]
> This is a source distribution. The Android build, native tests and device compatibility have not been verified in the authoring environment. The project includes build automation and test cases. Bring your own provider or server. There are no bundled credentials.

## First connection

1. Open **Servers → Add subscription**. Paste an HTTPS URL, import a file, or tap **Add manually**. HTTP providers require explicit acceptance of the cleartext warning.
2. Select a server. Tap **Test** on one entry or **Real Delay** for all servers in the current filter. Sort to see responsive profiles first.
3. Review **Routing**. Leave Iran routing, LAN bypass and LAN sharing off unless you want them.
4. Return to **Home** and press the power button. Accept the Android VPN prompt. The system notification includes a disconnect action.
5. Test a known destination. **Tunnel active** means the local VPN interface started. A reachable server and working DNS are still necessary.

Disconnect before editing active profiles or network settings. Press **Save changes** after edits. A changed node or a disappeared server may require a new selection.

## Inside the app

| Screen | Use it for |
| --- | --- |
| **Home** | Animated connection control, elapsed time, session byte totals, server picker and Iran route summary |
| **Servers** | Search, favorite, filter by source, measure delay, sort by response time and select a server |
| **Sources** | Refresh one or all subscriptions, copy private import links, edit manual entries and remove sources |
| **Routing** | Include or exclude apps, select Iran lists, bypass local IPs and share a password-protected proxy |
| **Settings** | Read the linked core version, check releases, customize DNS, VPN stack, MTU, transport, delay, colors and motion |

## Build

Use Linux with JDK 17, Go 1.26.x, Gradle 9.4.1, Git, curl, coreutils and Android SDK command-line tools. The Android Gradle plugin is 9.2.0 with built-in Kotlin. Set `ANDROID_HOME` and put `sdkmanager`, `java`, `go` and `gradle` on PATH. Accept the SDK licenses on the build machine.

~~~bash
sdkmanager "platforms;android-37" "build-tools;36.0.0" "ndk;28.2.13676358"
bash build.sh
~~~

The script fetches Iran rule sets, installs the pinned SagerNet mobile tools in a local directory, resolves and verifies Go modules, runs Go tests, builds `app/libs/veloce.aar`, runs Kotlin unit tests and assembles the debug APK.

| Task | Command or location |
| --- | --- |
| Default Android build | `bash build.sh` |
| Single ARM64 build | `TARGET=android/arm64 bash build.sh` |
| Native dependency only | `bash build.sh --native-only` |
| Debug APK | `app/build/outputs/apk/debug/app-debug.apk` |
| Install locally | `adb install -r app/build/outputs/apk/debug/app-debug.apk` |
| Refresh list assets | `UPDATE_RULES=1 bash build.sh` |
| Pin a reviewed list commit | `IR_RULE_REV=<commit> UPDATE_RULES=1 bash build.sh` |

Open the project root in Android Studio after building the native dependency. The first build needs internet access and several gigabytes of free space. Retain the generated Go checksums and verify the rule assets before distributing builds.

### GitHub Actions

Keep the hidden `.github` directory. The **Build Veloce** workflow runs on a push to main or master and by manual dispatch. Download **Veloce-debug** from the workflow run after the tests and build pass. It has read-only repository permissions and does not publish releases or use a production key. A temporary debug certificate can change between runners.

## Signing

Use the original release key for an existing installation. A new key changes the identity Android uses for updates.

For a **new distribution**, create the key on a trusted local machine. The password prompt does not echo your input. Use a unique password stored in a password manager.

~~~bash
python3 tools/release.py --create --key-only
python3 tools/release.py
~~~

| Property | Value |
| --- | --- |
| Developer | Hossein Pira |
| Locality | New York |
| State and country | New York, US |
| Alias | `veloce` |
| Default path | `~/.veloce/signing/veloce-release.p12` |
| Format | PKCS12, RSA 3072, SHA256withRSA |
| Release APK | `app/build/outputs/apk/release/app-release.apk` |

The script uses the JDK keytool, checks the certificate, builds the native library and invokes Gradle signing. Android apksigner verifies the APK and prints its certificate fingerprint. Securely back up the key and password separately. The key stays outside the checkout. The build accepts `VELOCE_KEYSTORE` and `VELOCE_STORE_PASSWORD` from a private environment. Never commit the key, an encoded copy of it, or a password.

## Releases and update checks

**Settings → Check updates** requests the latest public stable release from [frank-vpl/veloce](https://github.com/frank-vpl/veloce). Automatic checks on cold start are opt-in. The client sends no provider information in the request.

~~~text
GET https://api.github.com/repos/frank-vpl/veloce/releases/latest
~~~

Use `v1.2.3` or `1.2.3` tags. Versions are compared numerically. A draft, a prerelease, an unknown tag, an inaccessible repository, a network failure and an API limit do not produce a false success. A 404 can mean a missing public release or a private repository. The app opens the fixed GitHub Releases URL for review. It does not sideload an APK.

For an update, increase the Android version code and match the release tag to the version name. Defaults are 100 and 1.0.0. You can set Gradle project properties from your shell before running the release script.

~~~bash
export ORG_GRADLE_PROJECT_veloceCode=101
export ORG_GRADLE_PROJECT_veloceVersion=1.0.1
python3 tools/release.py
~~~

Compare the signing fingerprint with the prior release. Attach the verified APK to a published GitHub release tagged `v1.0.1`.

## Import and manual editing

Veloce accepts HTTP(S) subscriptions with DNS hostnames, IPv4 literals and bracketed IPv6 addresses. It reads text, both Base64 alphabets, JSON arrays, JSON Lines, sing-box, SIP008, common Xray and Clash formats and a WireGuard INI subset. See the [format matrix, manual examples and limitations](docs/Profiles.md).

The **Server** and **Endpoint** forms read their fields from the embedded core's JSON Schema. Expand optional fields to see additional dial, transport, TLS and authentication settings. Use **JSON** for maps, arrays, unions or advanced options. **Config** accepts a reviewed native client document, including tagged outbound chains and groups. Veloce retains control of the Android TUN. Servers, background services, management listeners and arbitrary file paths do not belong in a mobile subscription.

### Deep links

Use a percent-encoded provider URL. An optional name labels the saved source.

~~~text
veloce://import?url=https%3A%2F%2Fprovider.example%2Fsub%3Fid%3Ddemo&name=Example
veloce://add?url=http%3A%2F%2F192.168.1.20%3A8080%2Fsub
veloce://sub?url=https%3A%2F%2F%5B2001%3Adb8%3A%3A1%5D%3A8443%2Ffeed
~~~

Veloce opens a review dialog before downloading. URLs containing user info or fragments are rejected. Only copy a private link to a trusted destination. Custom Android schemes can also be handled by another installed app. Treat every subscription URL, including its query string, as a secret.

## Real Delay

Each test builds an independent sing-box client containing one proxy or a WireGuard endpoint. An HTTPS HEAD request goes through that exact outbound. Redirects and responses other than HTTP 204 fail. The default destination is `https://www.gstatic.com/generate_204`. Change it to a trusted HTTPS endpoint that returns 204 for HEAD.

| Mode | What the number measures |
| --- | --- |
| **Cold** | Each sample opens a new HTTPS connection to the test site. Some protocols can reuse an underlying carrier. |
| **Warm** | A preliminary request establishes a connection. Only samples on a reused connection count. |

The result shows the median of successful attempts, success count out of three and minimum–maximum time in milliseconds. One success is less informative than three. The timeout defaults to 8 seconds per request. Batch tests run up to three at a time and can be stopped. Full native profiles and persistent endpoints show N/A because selecting one independent route would be ambiguous. Test times exclude initial core creation. No synthetic latency is generated.

## Routing

| Control | Effect |
| --- | --- |
| Iran · Disabled | Default. No special Iran bypass. |
| Iran · Automatic | Match Iranian websites, .ir, .ایران and Iranian IP ranges for direct routing. |
| Iran · Custom | Enable GeoSite and GeoIP individually. |
| Apps · All | Route eligible apps through Android VPN. |
| Apps · Exclude | Selected apps bypass the VPN. |
| Apps · Only | Only the selected apps use the VPN. An empty list is rejected. |
| Bypass local networks | Send private destination addresses directly. |
| Share proxy on LAN | Start an authenticated mixed HTTP/SOCKS listener on one private Wi-Fi or Ethernet IPv4 address. |

LAN sharing defaults to off. Use the displayed IP, port 2080 by default, username `veloce` and a password of 12–128 characters. Use a trusted network. Authentication does not encrypt the local client-to-proxy leg. The service stops if the selected LAN address changes. Android 17 can prompt for local network access. Per-app selection uses visible launcher packages and excludes Veloce itself. System lockdown can block excluded apps.

GeoIP and GeoSite come from [Iran sing-box rules](https://github.com/Chocolate4U/Iran-sing-box-rules). They are bundled during the build. Automatic selects the two lists. It is not a background list updater. DNS encryption, shared hosting and changing address assignments can affect routing.

## Network settings

| Option | Default | Details |
| --- | --- | --- |
| Resolver | Cloudflare DoH | HTTPS, TLS, UDP, TCP or a bare IP. Presets include Google and Quad9. |
| Bootstrap | 1.1.1.1 | Direct UDP for infrastructure names such as the proxy host. |
| Direct DNS | Off | Turning it on sends resolver traffic outside the selected proxy. |
| FakeDNS | Off | Uses the typed sing-box FakeIP server for A and AAAA queries with 198.18.0.0/15 and 2001:2::/48. |
| VPN MTU | 1500 | Allowed range 1280–9000. The VPN service and core share one value. |
| TUN stack | System | Mixed and gVisor are alternative build-enabled stacks. |
| Mux | Off | smux, yamux or h2mux, stream cap and optional padding for compatible servers. |
| TLS fragment | Off | Segment, disorder and record modes on eligible TCP TLS transports. Segment supports a fallback delay. |
| Log level | Warning | Maps to `warn`. Options include off, trace, debug, info, error, fatal and panic. |
| Subscription refresh | Off | When enabled, refresh feeds older than 24 hours at cold start while disconnected. |
| Updates | Off on launch | Manual checks are always available. |

Off for Mux or Fragment leaves profile-specific transport fields intact. Custom native documents own their DNS and routing. A detailed log level can expose destinations. The application does not create a persistent debug log by default.

## Data handling

Saved profiles, passwords, source URLs and preferences use an Android Keystore AES-GCM key and atomic writes to app-private storage. Android backup is disabled. Imports read the clipboard only on request. Plain HTTP can expose or alter subscription contents even when the URL contains a private token. Prefer HTTPS. Device-level routing can behave differently under Private DNS, other VPNs or a work profile.

Session counters use Android UID bytes and include overhead, update checks and other network activity by Veloce. They do not measure each app individually. This build does not provide an always-on guarantee or a kill switch.

## Project map

| Path | Responsibility |
| --- | --- |
| `app/src/main/java/com/pira/veloce/` | Compose screens, state, links, releases, storage and Android VpnService |
| `core/internal/feed/` | Decoding, protocol mappings, managed and native configuration construction |
| `core/bridge/` | gomobile API, core lifecycle, network callbacks, schema and HTTPS tests |
| `tools/release.py` | Local key creation, release build and signing verification |
| `.github/workflows/android.yml` | Debug build and automated checks |
| `docs/` | Examples, supported fields and release test plan |

## References

[sing-box documentation](https://sing-box.sagernet.org/en/docs/) · [JSON schema](https://sing-box.sagernet.org/schema.json) · [Android VPN guide](https://developer.android.com/develop/connectivity/vpn) · [Android signing](https://developer.android.com/studio/publish/app-signing) · [GitHub Releases API](https://docs.github.com/en/rest/releases/releases) · [Hiddify delay behavior](https://github.com/hiddify/hiddify-sing-box/blob/v5/docs/hiddify/features/groups/unified-delay.en.md)

Veloce is independent of SagerNet and Hiddify. The app links to [sing-box](https://github.com/SagerNet/sing-box/tree/v1.14.10), which is distributed under the GNU GPL. Review the upstream licenses and provide required notices and corresponding source when distributing derived binaries. Additional dependencies include SagerNet gomobile, Kotlin, AndroidX, Jetpack Compose, OkHttp and go-yaml.
