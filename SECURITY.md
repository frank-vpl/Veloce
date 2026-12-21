<div align="center">

# 🔒 Security Policy

**Veloce takes security seriously. Thank you for helping keep its users safe.**

[![Latest release](https://img.shields.io/github/v/release/frank-vpl/Veloce?style=for-the-badge&label=Latest&color=6d5df6)](https://github.com/frank-vpl/Veloce/releases/latest)
[![License](https://img.shields.io/badge/License-GPL--3.0-blue?style=for-the-badge)](LICENSE)
[![Platform](https://img.shields.io/badge/Platform-Android-00b894?style=for-the-badge)](https://github.com/frank-vpl/Veloce)

</div>

---

## 📦 Supported versions

Only the **latest release** receives security fixes. Please update
before reporting — the issue may already be fixed.

| Version | Supported |
| :--- | :---: |
| Latest release | ✅ |
| Older releases | ❌ |

## 🚨 Reporting a vulnerability

**Please do not open a public issue for security problems.**

Report privately through one of these channels:

| Channel | Link |
| :--- | :--- |
| 💬 Telegram | [@h3dev](https://t.me/h3dev) |
| 📧 Email | [h3dev.pira@gmail.com](mailto:h3dev.pira@gmail.com) |

Include as much as you can:

- What the vulnerability is and where it lives
- Steps to reproduce it
- The impact you believe it has
- Your Veloce version and Android version

> ⚠️ Never include real server links, subscription URLs, UUIDs or
> passwords in a report. Use a throwaway test server instead.

## ⏱️ What to expect

- **Acknowledgement** as soon as the report is read.
- **Assessment** of severity and affected versions.
- **A fix** in a new release, with credit to the reporter if they want it.
- **Coordinated disclosure**: please give the fix time to reach users
  before publishing details.

## 🛡️ Security design

- Profiles and subscriptions are stored **only on your device**,
  encrypted at rest. Veloce runs no servers and collects no analytics.
- Traffic goes only to the server **you** configure.
- DNS queries are resolved through the tunnel, not your local network,
  except the server hostname itself, which must resolve before the
  tunnel exists.
- Releases are built and signed in GitHub Actions; every APK and the
  core library ship with a SHA-256 checksum so you can verify downloads.

## 📚 Related documents

- [Privacy Policy](PRIVACY.md)
- [Documentation](docs/README.md)
- [Changelog](CHANGELOG.md)
- [Contributing](CONTRIBUTING.md)
