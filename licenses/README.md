<div align="center">

# 📜 Third-Party Licenses

**Veloce stands on the shoulders of great open-source projects.**
Every component below ships inside the app — here is who made it,
which version we use, and the full license text for each one.

[![License](https://img.shields.io/badge/Veloce-GPL--3.0-blue?style=for-the-badge)](../LICENSE)
[![Cores](https://img.shields.io/badge/Cores-Hiddify%20%2B%20Aether-6d5df6?style=for-the-badge)](https://github.com/hiddify/hiddify-core)
[![Platform](https://img.shields.io/badge/Platform-Android-00b894?style=for-the-badge)](https://github.com/frank-vpl/Veloce)

</div>

---

## 🚀 The cores: Hiddify and Aether

> **Veloce's tunneling engine is [Hiddify core](https://github.com/hiddify/hiddify-core).**
> All proxy protocols, DNS handling, routing and the TUN stack come from
> it. We download the official `hiddify-core.aar` (currently **v6.1.1**)
> from its GitHub releases at build time — we do not fork or modify it.
> Its complete source code lives at
> [github.com/hiddify/hiddify-core](https://github.com/hiddify/hiddify-core),
> and it is licensed under **GPL-3.0**, the same license as Veloce itself:
> [read the full text](GPL-3.0-hiddify-core.txt).

Hiddify core is built on [sing-box](https://github.com/SagerNet/sing-box)
by SagerNet, also GPL-3.0 — its license text is included below as well.

### The WARP core: Aether

Aether profiles run the bundled [Aether](https://github.com/CluvexStudio/Aether) core
**v2.5.0** as a separate child process: it registers a free Cloudflare
WARP identity, scans for a reachable gateway and serves loopback
SOCKS5 that sing-box dials. We download the official Android release
archives at build time, verify each against the SHA-256 published
with that release, and install only the `aether` executable as
`libaether.so` (arm64-v8a, armeabi-v7a, x86_64; no upstream 32-bit x86
binary exists, so Aether is disabled on x86) — we do not fork or
modify it.

Aether is **AGPL-3.0**; the corresponding source is the upstream
repository at the [v2.5.0 tag](https://github.com/CluvexStudio/Aether/tree/v2.5.0).
See [Aether.txt](Aether.txt) and [AGPL-3.0-Aether.txt](AGPL-3.0-Aether.txt).

---

## 📦 Every component in the app

| Component | Version | License | What it does in Veloce | License text |
| :--- | :---: | :---: | :--- | :---: |
| 🚀 [Hiddify core](https://github.com/hiddify/hiddify-core) | v6.1.1 | GPL-3.0 | The tunneling engine: protocols, DNS, routing, TUN | [📄](GPL-3.0-hiddify-core.txt) |
| ☁️ [Aether core](https://github.com/CluvexStudio/Aether) | v2.5.0 | AGPL-3.0 | Cloudflare WARP core for Aether profiles (separate process) | [📄](Aether.txt) |
| 🧩 [sing-box](https://github.com/SagerNet/sing-box) | inside Hiddify core | GPL-3.0 | The proxy platform Hiddify core is built on | [📄](GPL-3.0-sing-box.txt) |
| 🌍 [Region routing rule-sets](https://github.com/Chocolate4U/Iran-sing-box-rules) | bundled in core | GPL-3.0 | GeoIP/GeoSite rule sets behind region routing (Iran, China, Russia, Afghanistan, Indonesia, Turkey, Brazil, Other) | [📄](GPL-3.0-Iran-sing-box-rules.txt) |
| 🏳️ [Noto Emoji flags](https://github.com/hiddify-com/noto-emoji) | bundled | Apache-2.0 | All country flags in the routing region picker, from Hiddify | [📄](Apache-2.0-Noto-Emoji.txt) |
| 🔌 [Wire](https://github.com/square/wire) | 6.4.7 | Apache-2.0 | gRPC client that talks to Hiddify core | [📄](Apache-2.0-Wire.txt) |
| 🎨 [Jetpack Compose / AndroidX](https://developer.android.com/jetpack/compose) | BOM 2025.10.00 | Apache-2.0 | The entire user interface | [📄](Apache-2.0-AndroidX-Compose.txt) |
| 🧱 [AndroidX Activity & Lifecycle](https://developer.android.com/jetpack/androidx) | 1.11.0 / 2.9.4 | Apache-2.0 | Activity hosting and lifecycle-aware state | [📄](Apache-2.0-AndroidX-Compose.txt) |
| 💜 [Kotlin](https://kotlinlang.org) | 2.2.10 | Apache-2.0 | The language the app is written in | [📄](Apache-2.0-Kotlin.txt) |
| 🔀 [Kotlinx Coroutines](https://github.com/Kotlin/kotlinx.coroutines) | 1.10.2 | Apache-2.0 | Async work: imports, updates, delay tests | [📄](Apache-2.0-Kotlinx-Coroutines.txt) |
| 🌐 [OkHttp](https://square.github.io/okhttp/) | 4.12.0 | Apache-2.0 | Downloading subscriptions and update checks | [📄](Apache-2.0-OkHttp.txt) |
| 📷 [ZXing](https://github.com/zxing/zxing) | 3.5.3 | Apache-2.0 | Decoding QR codes from the camera and image files | [📄](Apache-2.0-ZXing.txt) |
| ✍️ [Vazirmatn](https://github.com/rastikerdar/vazirmatn) | — | SIL OFL 1.1 | Persian/Arabic font in the interface | [📄](OFL-Vazirmatn.txt) |

Test-only dependencies (JUnit, org.json) are not shipped in the app.

---

## ⚖️ Veloce itself

Veloce is free software under the
[GNU General Public License v3.0](../LICENSE) — the same license as
Hiddify core and sing-box, so the whole app can be studied, shared and
improved by anyone. The bundled Aether core is AGPL-3.0, attributed
above with its corresponding source.

## 📚 Related documents

- [Security Policy](../SECURITY.md)
- [Privacy Policy](../PRIVACY.md)
- [Documentation](../docs/README.md)
- [Changelog](../CHANGELOG.md)
