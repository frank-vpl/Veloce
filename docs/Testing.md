# Validation and release checklist

[Back to Veloce](../README.md)

The project ships test code. This document describes the test plan, not completed device results.

## Automated checks

| Suite | Coverage |
| --- | --- |
| Kotlin JVM tests | Duration and byte accounting, links, version ordering, settings serialization and schema references |
| Build workflow | Hiddify (x-ray, sing-box) and Aether core downloads (SHA-256-verified), JVM tests, APK assembly and per-ABI `libaether.so` check |

~~~bash
bash build.sh
~~~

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
| Parallel tests, no Home ping | Connect any config: Home shows "Tap to disconnect" and no ping button, and nothing is measured automatically after connecting. A bulk URL test of 10+ servers in the server list starts every server one after another without waiting for an answer (even when the first servers are slow, the fast ones behind them report first), each result appearing as it lands and each row keeping its own result; Settings → Real Delay has no concurrency option. Disconnected, the test core for the group on screen starts when Servers opens and stays warm between bulk tests of the same group, so the first results land at once instead of after a cold core start; it stops after three idle minutes. Settings → Language is a select box. |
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
