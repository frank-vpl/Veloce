# Validation and release checklist

[Back to Veloce](../README.md)

The project ships test code. This document describes the test plan, not completed device results.

## Automated checks

| Suite | Coverage |
| --- | --- |
| Kotlin JVM tests | Duration and byte accounting, links, version ordering, settings serialization and schema references; parallel delay completion order and selected concurrency limit, cancellation, unique source routes and full-probe timeout |
| Build workflow | Hiddify (x-ray, sing-box) and Aether core downloads (SHA-256-verified), JVM tests, APK assembly and per-ABI `libaether.so` check |

~~~bash
bash build.sh
~~~

A lightweight scheduler/cancellation regression check also runs without an Android SDK:
```bash
bash scripts/test-parallel-delay.sh
```
This tests the JVM scheduler and loopback source sockets only; it is not a substitute for the device/core integration checks below.

## Device matrix

Use API 23 and 37 as the endpoints. Include 26 for service channels, 30 for package visibility, 33 for notification permission, 34 for foreground service behavior, 35 for edge-to-edge and 36 for compatibility. Include ARM64 with 16 KiB memory pages and a 32-bit device before release.

| Scenario | Expected behavior |
| --- | --- |
| First connection and denied consent | No active state after denial. Granting access creates one VPN interface and one notification. |
| Stop or revoke | The foreground service and the TUN close. Android can start another VPN. |
| URL review | No download on opening an external link. HTTP requires confirmation. Test domain, IPv4, bracketed IPv6, invalid port, duplicate URL parameters and redirect handling. |
| Subscription refresh | A failed response leaves the original source intact. No token appears in failure messages. |
| Manual edit | Validate a nested TLS field, convert to JSON and back, save, reopen, change the name and remove it. |
| Routing | Compare egress at controlled endpoints for every app mode, both region lists, private IPs, IPv6 and Private DNS. |
| FakeDNS | Inspect A and AAAA responses and confirm proxy-side domain resolution. Test exclusions and IP-based rules. |
| Real Delay | Verify traffic at a controlled HTTPS 204 endpoint and the selected server. Block the server. No local direct success should replace the failure. WireGuard, OpenConnect, OpenVPN, IKEv2, SSTP, MASQUE, Tailscale, AmneziaWG, WARP, Tunnel and Tor rows show no Test button and bulk Real Delay skips them in URL, TCP and ICMP modes. Add servers → VPN offers all seven endpoint protocols; pencil edit and delete-with-confirmation work for each. Sources → New subscription offers Local (local creation flow) and External link (Add servers preset to URL). |
| Parallel tests and Home ping | Disconnect, open Servers with 47 standard proxy configs (VLESS/VMess/Trojan etc.), and tap Real Delay. The selected number of actual independent URL probes runs concurrently (Settings → Real Delay → "Servers tested at once", 1–32, default 32; verify at least 1, 5 and 32); fast servers return before a slow first server and the next queued probe starts whenever a worker finishes. Connected Warm native tests and TCP/ICMP bulk tests honor the same selected limit. Verify each row against its own exit at a controlled URL. Re-test, switch subscription, Stop midway, immediately re-test, and connect midway; no stale results should leak into the new run. The test core starts asynchronously when Servers opens and stays warm for three idle minutes. Connected Warm mode uses native per-tag priority URL tests without switching the tunnel selector. Connected Cold and special Aether/Psiphon chains retain their existing specialized paths. On Home, a connected config with a delay test shows its ping under the power button (measured once after connecting, no "Tap to disconnect" text) and tapping it re-tests that config; a connected endpoint/Tor profile keeps "Tap to disconnect" and shows no ping. |
| Warm mode | Unified delay: two HEAD requests on one connection through the server, only the second reported, comparable to Hiddify's number for the same config. A server closing every connection should show a failure instead of an invented warm result. Cold mode reports one request including the connect. |
| LAN | Verify that sharing is off by default. For mixed/SOCKS/HTTP protocol choices, both bind addresses, auth on (wrong credentials rejected, authorized device connects, QR code scans) and auth off, check a second device on the same Wi-Fi, a changed Wi-Fi address and Android 17 permission denial. Sharing stops on disconnect. |
| Service mode | Proxy mode connects with no VPN permission prompt and no TUN; a SOCKS5 and an HTTP client pointed at 127.0.0.1:<custom port> reach the selected server; a busy port shows a clear error; switching back to VPN restores the tunnel. |
| Custom rules | A direct rule for a test domain/IP/port/package bypasses the proxy, a block rule refuses it, order and disable are honored, and rules apply before region routing in VPN and Proxy modes. |
| Tor | Tor alone exits through Tor; server-after-Tor exits through the server; Tor-after-server and Tor-after-Aether exit through Tor; exit country (e.g. Germany, with its flag) and a bridge line are honored. Automatic bridge fetch: each bridge type (obfs4/WebTunnel/Snowflake/meek-azure/vanilla) with and without the IPv6 checkbox adds lines to the bridges field without overwriting pasted lines; a captcha answer falls back to Tor's public defaults with a notice, or shows the captcha message with the options-page link. |
| GitHub | Test stable, older, unknown, missing and inaccessible releases. Confirm that only the target repository opens. |
| Updates | Install a signed build, then a higher version code with the same certificate. Verify profile persistence. |
| Lifecycle | Test rotation, screen lock, background operation, airplane mode, cellular handoff, process death, tablet layout, large fonts and TalkBack. |

## Deep link smoke test

This command opens a harmless example. Cancel the review instead of importing it.

~~~bash
adb shell am start -W -a android.intent.action.VIEW -d 'veloce://import?url=https%3A%2F%2Fprovider.example%2Fdemo' com.pira.veloce
~~~

## Release gate

Confirm the artifact ID, version name, increasing version code and signing fingerprint. Test with a valid provider on a separate device before treating the VPN as operational. Check the source archive and CI logs for signing material and subscription secrets. Keep a recoverable offline backup of the original key.
