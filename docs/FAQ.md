# Frequently Asked Questions

[Documentation](README.md) · [Back to Veloce](../README.md)

## Some sites or apps do not load, others work

This is usually DNS or routing, not the server. Check in order:

1. **Region routing** — if it is on (Iran, China, Russia, Afghanistan, Indonesia, Turkey, Brazil or Other), regional domains resolve with local
   DNS and connect directly. If a domestic site still fails, try
   **Off** to compare, then **Automatic** again.
2. **Old saved settings** — defaults improved over versions (mixed TUN
   stack, FakeDNS on, MTU 9000). If you installed long ago, your saved
   settings may still hold the old values: set stack **Mixed**, enable
   **FakeDNS** and set MTU **9000** in Settings, or clear the app data
   to start from the new defaults.
3. **IP strategy** — on IPv6 networks some apps break; try **IPv4 only**
   in [DNS settings](DNS.md#ip-strategy).
4. **The server itself** — run **Real Delay**; a server that fails the
   test will not carry traffic either. Try another server — you can
   switch while connected, no disconnect needed.

## Can I change servers or import while connected?

Yes. Tap another server and Veloce reconnects automatically. Importing
subscriptions and links, editing servers and refreshing feeds also work
while connected.

## Can I change settings while connected?

Yes. Theme, language, accent and other appearance settings apply live
with no disconnect. A setting that affects the tunnel itself (DNS,
routing, per-app mode, transport, LAN sharing, …) reconnects
seamlessly by itself — you never have to disconnect first.

## How do I update?

Veloce checks GitHub Releases (Settings → Check updates, optionally on
launch) and opens the download page. Install the new APK over the old
one — profiles and settings are kept, because every release is signed
with the same key.

## Does Veloce collect my data?

No. There is no account, telemetry, analytics or advertising. Profiles
stay in an encrypted vault on your device, and your traffic goes through
the server **you** chose. See the [Privacy Policy](../PRIVACY.md).

## Which APK should I download?

The **universal** APK works everywhere. Split builds are smaller:
`arm64-v8a` for almost all modern phones, `armeabi-v7a` for old 32-bit
devices, `x86_64`/`x86` for emulators and Chromebooks.

## Why does Android show a permanent notification?

Android requires a foreground-service notification while a VPN is
active. It also gives you a quick way back into the app.

## Where do I report a problem?

Open a [bug report](https://github.com/frank-vpl/Veloce/issues/new/choose)
with your version, device and protocol — never paste server links or
subscription URLs. For quick questions, Telegram [@h3dev](https://t.me/h3dev).
