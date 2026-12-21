# Validation and release checklist

[Back to Veloce](../README.md)

The project ships test code. This document describes the test plan, not completed device results.

## Automated checks

| Suite | Coverage |
| --- | --- |
| Go feed tests | URI and JSON input, Base64, Clash, WireGuard, safety boundaries, duplicate handling, DNS and route generation |
| Go bridge tests | Native configuration validation and local TLS tests with cold connections, warm reuse and a non-204 response |
| Kotlin JVM tests | Duration and byte accounting, links, version ordering, settings serialization and schema references |
| Build workflow | Android AAR generation, JVM tests and debug APK assembly |

~~~bash
cd core
go test -mod=mod ./internal/feed
go test -mod=mod ./internal/feed -run '^$' -fuzz FuzzRead -fuzztime 20s
cd ..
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
| Routing | Compare egress at controlled endpoints for every app mode, both Iran lists, private IPs, IPv6 and Private DNS. |
| FakeDNS | Inspect A and AAAA responses and confirm proxy-side domain resolution. Test exclusions and IP-based rules. |
| Real Delay | Verify traffic at a controlled HTTPS 204 endpoint and the selected server. Block the server. No local direct success should replace the failure. |
| Warm mode | A server closing every connection should show a failure instead of an invented warm result. |
| LAN | Verify that sharing is off by default. Check wrong credentials, an authorized device, private binding, a changed Wi-Fi address and Android 17 permission denial. |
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
