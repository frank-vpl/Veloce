<div align="center">

[English](README.md) · [فارسی](README.fa.md) · [中文](README.zh.md) · [Русский](README.ru.md)

</div>

<div align="center">

<img src="docs/veloce.svg" width="112" alt="لوگوی Veloce" />

# ولوچه (Veloce)

**کلاینت VPN سریع و مدرن اندروید، با هسته Hiddify.**

[![آخرین نسخه](https://img.shields.io/github/v/release/frank-vpl/Veloce?style=for-the-badge&label=Latest%20release&color=6d5df6)](https://github.com/frank-vpl/Veloce/releases/latest)
[![دانلودها](https://img.shields.io/github/downloads/frank-vpl/Veloce/total?style=for-the-badge&label=Downloads&color=00b894)](https://github.com/frank-vpl/Veloce/releases)
[![اندروید](https://img.shields.io/badge/Android-6.0%2B-3ddc84?style=for-the-badge&logo=android&logoColor=white)](https://github.com/frank-vpl/Veloce/releases/latest)
[![لایسنس](https://img.shields.io/badge/License-GPL--3.0-blue?style=for-the-badge)](LICENSE)

[دانلود](https://github.com/frank-vpl/Veloce/releases/latest) · [قابلیت‌ها](#قابلیت‌ها) · [پروتکل‌ها](#پروتکل‌ها) · [ساخت از سورس](#ساخت-از-سورس) · [توسعه‌دهنده](#توسعه‌دهنده) · [English](README.md)

</div>

---

## معرفی

ولوچه یک کلاینت VPN بومی اندروید است که با Kotlin و Jetpack Compose ساخته
شده و هسته [Hiddify](https://github.com/hiddify/hiddify-core) مستقیماً داخل
خود اپ قرار دارد. دانلود جداگانه هسته یا وابستگی خارجی ندارد؛ APK را نصب
کن و وصل شو.

سابسکریپشن و لینک‌های اشتراکی را وارد می‌کند، تأخیر واقعی را از داخل
پروکسی اندازه می‌گیرد و ترافیک را با روتینگ هوشمند هدایت می‌کند؛ از جمله
روتینگ منطقه‌ای مثل Hiddify برای ایران، چین، روسیه، افغانستان، اندونزی، ترکیه، برزیل و سایر، با rule setهای geoip و geosite داخلی.

## قابلیت‌ها

- **هسته داخلی Hiddify** — هسته کامل داخل APK به‌صورت کتابخانه بومی هست
- **سابسکریپشن و لینک اشتراکی** — وارد کردن پروفایل از URL یا لینک
- **تست تأخیر واقعی** — اندازه‌گیری زمان پاسخ واقعی HTTPS از داخل هر سرور
- **روتینگ هوشمند** — روتینگ منطقه‌ای (ایران، چین، روسیه، افغانستان، اندونزی، ترکیه، برزیل، سایر) با حالت مستقیم/پروکسی و rule set داخلی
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

پیش‌نیازها: JDK 17 و Android SDK platform 37.

```bash
export ANDROID_HOME=/path/to/android-sdk
bash build.sh
```

این اسکریپت کتابخانه هسته Hiddify را در
`app/libs/hiddify-core.aar` دانلود می‌کند، تست‌های Kotlin را اجرا می‌کند و
APK را می‌سازد.

بیلد، تست، ساین و انتشار ریلیز در CI با GitHub Actions انجام می‌شود؛
`.github/workflows/android.yml` را ببین.

## تکنولوژی‌ها

| لایه | تکنولوژی |
| --- | --- |
| رابط کاربری | Kotlin · Jetpack Compose · Material 3 |
| هسته | Hiddify core · gRPC |
| شبکه | OkHttp · coroutines |
| بیلد | Gradle · GitHub Actions |

## توسعه‌دهنده

**حسین پیرا** — تلگرام [@h3dev](https://t.me/h3dev) · گیت‌هاب [@frank-vpl](https://github.com/frank-vpl) · h3dev.pira@gmail.com

## لایسنس

ولوچه نرم‌افزار آزاد با لایسنس
[GNU General Public License v3.0](LICENSE) است.


[مستندات](docs/README.md)
