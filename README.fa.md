<div align="center">

[![English](https://img.shields.io/badge/Language-English-00b894?style=for-the-badge)](README.md)
[![فارسی](https://img.shields.io/badge/زبان-فارسی-6d5df6?style=for-the-badge)](README.fa.md)

</div>

<div align="center">

<img src="docs/veloce.svg" width="112" alt="لوگوی Veloce" />

# ولوچه (Veloce)

**کلاینت VPN سریع و مدرن اندروید، با هسته sing-box.**

[![آخرین نسخه](https://img.shields.io/github/v/release/frank-vpl/Veloce?style=for-the-badge&label=Latest%20release&color=6d5df6)](https://github.com/frank-vpl/Veloce/releases/latest)
[![دانلودها](https://img.shields.io/github/downloads/frank-vpl/Veloce/total?style=for-the-badge&label=Downloads&color=00b894)](https://github.com/frank-vpl/Veloce/releases)
[![اندروید](https://img.shields.io/badge/Android-6.0%2B-3ddc84?style=for-the-badge&logo=android&logoColor=white)](https://github.com/frank-vpl/Veloce/releases/latest)
[![لایسنس](https://img.shields.io/badge/License-GPL--3.0-blue?style=for-the-badge)](LICENSE)

[دانلود](https://github.com/frank-vpl/Veloce/releases/latest) · [قابلیت‌ها](#قابلیت‌ها) · [پروتکل‌ها](#پروتکل‌ها) · [ساخت از سورس](#ساخت-از-سورس) · [توسعه‌دهنده](#توسعه‌دهنده) · [English](README.md)

</div>

---

## معرفی

ولوچه یک کلاینت VPN بومی اندروید است که با Kotlin و Jetpack Compose ساخته
شده و هسته [sing-box](https://github.com/SagerNet/sing-box) مستقیماً داخل
خود اپ قرار دارد. دانلود جداگانه هسته یا وابستگی خارجی ندارد؛ APK را نصب
کن و وصل شو.

سابسکریپشن و لینک‌های اشتراکی را وارد می‌کند، تأخیر واقعی را از داخل
پروکسی اندازه می‌گیرد و ترافیک را با روتینگ هوشمند هدایت می‌کند؛ از جمله
روتینگ مخصوص ایران با rule setهای geoip و geosite داخلی.

## قابلیت‌ها

- **هسته داخلی sing-box** — هسته کامل داخل APK به‌صورت کتابخانه بومی هست
- **سابسکریپشن و لینک اشتراکی** — وارد کردن پروفایل از URL یا لینک
- **تست تأخیر واقعی** — اندازه‌گیری زمان پاسخ واقعی HTTPS از داخل هر سرور
- **روتینگ هوشمند** — حالت مستقیم/پروکسی ایران با rule set داخلی
- **پروکسی برای هر اپ** — انتخاب اینکه کدام اپ‌ها از تونل رد شوند
- **تغییر سرور بدون قطع کردن** — موقع اتصال سرور را عوض کن، خودکار reconnect می‌شود
- **ایمپورت موقع اتصال** — از هر صفحه‌ای حتی وقتی وصلی سرور جدید وارد کن
- **رابط مدرن Material 3** — تمیز، سریع و تاریک‌محور
- **ذخیره‌سازی امن** — پروفایل‌ها در خزانه رمزنگاری‌شده نگه داشته می‌شوند

## پروتکل‌ها

| دسته | پشتیبانی |
| --- | --- |
| پروکسی | VLESS · VMess · Trojan · Shadowsocks · Hysteria · Hysteria2 · TUIC · ShadowTLS · AnyTLS · Snell · SSH · Naive · SOCKS · HTTP |
| اندپوینت VPN | WireGuard · Tailscale · OpenConnect · OpenVPN · IKEv2 · SSTP · MASQUE |
| ترنسپورت | TCP · WebSocket · HTTPUpgrade · gRPC · QUIC |
| امنیت | TLS · REALITY · اثر انگشت uTLS |

## دانلود

آخرین APK ساین‌شده را از
[GitHub Releases](https://github.com/frank-vpl/Veloce/releases/latest) بگیر.
نسخه یونیورسال و نسخه‌های جدا برای هر معماری (arm64-v8a، armeabi-v7a،
x86_64 و x86) منتشر می‌شوند. نیازمند اندروید ۶٫۰ (API 23) یا بالاتر.

## ساخت از سورس

پیش‌نیازها: JDK 17، ‏Go 1.26، ‏Android SDK platform 37 و NDK r28c.

```bash
export ANDROID_HOME=/path/to/android-sdk
bash build.sh
```

این اسکریپت هسته sing-box را دانلود می‌کند، با gomobile به
`app/libs/veloce.aar` تبدیلش می‌کند، تست‌های Go و Kotlin را اجرا می‌کند و
APK را می‌سازد.

بیلد، تست، ساین و انتشار ریلیز در CI با GitHub Actions انجام می‌شود؛
`.github/workflows/android.yml` را ببین. توضیح هسته هم در
[core/README.md](core/README.md) هست.

## تکنولوژی‌ها

| لایه | تکنولوژی |
| --- | --- |
| رابط کاربری | Kotlin · Jetpack Compose · Material 3 |
| هسته | Go · sing-box (libbox) · gomobile |
| شبکه | OkHttp · coroutines |
| بیلد | Gradle · GitHub Actions |

## توسعه‌دهنده

**حسین پیرا** — تلگرام [@h3dev](https://t.me/h3dev) · گیت‌هاب [@frank-vpl](https://github.com/frank-vpl) · h3dev.pira@gmail.com

## لایسنس

ولوچه نرم‌افزار آزاد با لایسنس
[GNU General Public License v3.0](LICENSE) است.
