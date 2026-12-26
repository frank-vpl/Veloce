<div align="center">

[English](README.md) · [فارسی](README.fa.md) · [中文](README.zh.md) · [Русский](README.ru.md)

</div>

<div align="center">

<img src="docs/veloce.svg" width="112" alt="لوگوی Veloce" />

# ولوچه (Veloce)

**کلاینت VPN سریع و مدرن اندروید، با هسته‌های Hiddify (x-ray, sing-box)، Aether (WARP)، Psiphon و Tor.**

[![آخرین نسخه](https://img.shields.io/github/v/release/frank-vpl/Veloce?style=for-the-badge&label=Latest%20release&color=6d5df6)](https://github.com/frank-vpl/Veloce/releases/latest)
[![دانلودها](https://img.shields.io/github/downloads/frank-vpl/Veloce/total?style=for-the-badge&label=Downloads&color=00b894)](https://github.com/frank-vpl/Veloce/releases)
[![اندروید](https://img.shields.io/badge/Android-6.0%2B-3ddc84?style=for-the-badge&logo=android&logoColor=white)](https://github.com/frank-vpl/Veloce/releases/latest)
[![لایسنس](https://img.shields.io/badge/License-GPL--3.0-blue?style=for-the-badge)](LICENSE)

[دانلود](https://github.com/frank-vpl/Veloce/releases/latest) · [قابلیت‌ها](#قابلیت‌ها) · [پروتکل‌ها](#پروتکل‌ها) · [ساخت از سورس](#ساخت-از-سورس) · [توسعه‌دهنده](#توسعه‌دهنده) · [English](README.md)

</div>

---

## معرفی

ولوچه یک کلاینت VPN بومی اندروید است که با Kotlin و Jetpack Compose ساخته
شده و هسته [Hiddify (x-ray, sing-box)](https://github.com/hiddify/hiddify-core) نسخه 6.2.1
مستقیماً داخل خود اپ قرار دارد؛ هسته داخلی
[Aether](https://github.com/CluvexStudio/Aether) نسخه **2.5.0** هم برای
پروفایل‌های Cloudflare WARP همراهش است. هسته Psiphon و هسته Tor نسخه **0.4.9.18** هم برای پروفایل‌های Tor همراهش است. نصب جداگانه هیچ هسته‌ای
لازم نیست؛ APK را نصب کن و وصل شو.

سابسکریپشن و لینک‌های اشتراکی را وارد می‌کند، تأخیر واقعی را از داخل
پروکسی اندازه می‌گیرد و ترافیک را با روتینگ هوشمند هدایت می‌کند؛ از جمله
روتینگ منطقه‌ای مثل Hiddify (x-ray, sing-box) برای ایران، چین، روسیه، افغانستان، اندونزی، ترکیه، برزیل و سایر، با rule setهای geoip و geosite داخلی.

## قابلیت‌ها

- **هسته داخلی Hiddify (x-ray, sing-box) نسخه 6.2.1 و Aether نسخه 2.5.0** — هر دو هسته داخل APK به‌صورت کتابخانه بومی هستند و هنگام ساخت با SHA-256 بررسی می‌شوند
- **پروفایل‌های WARP با Aether** — افزودن سرور ← Aether: بدون سرور یا فایل کانفیگ از Cloudflare WARP وصل شو؛ هسته داخلی [Aether](https://github.com/CluvexStudio/Aether) نسخه 2.5.0 (AGPL-3.0) هویت رایگان ثبت می‌کند و دروازه پیدا می‌کند (MASQUE / WireGuard / Gool / Gool classic / MASQUE-in-MASQUE) و با مداد روی ردیف سرورش هر وقت قابل ویرایش است. روی x86 سی‌ودوبیتی در دسترس نیست، چون باینری رسمی Aether برای آن وجود ندارد
- **پروفایل‌های WireGuard و OpenConnect و OpenVPN و IKEv2 و SSTP و MASQUE و Tailscale** — افزودن سرور ← VPN: فرم کامل (کلیدها/آدرس‌ها/IPهای مجاز/نگه‌داری اتصال WireGuard؛ سرور، نوع/ترانسپورت، نام کاربری/رمز، گروه احراز هویت، هویت‌ها، کلید از پیش مشترک، گواهی‌های CA/کلاینت و کلید TLS در OpenVPN؛ هدر هاست/هویت EAP/روش‌های احراز هویت/MPPE در SSTP؛ MASQUE سفارشی CONNECT-IP با نسخه HTTP و مسیر و آدرس‌های تونل — سرور MASQUE خودت، جدا از Aether WARP؛ کلید احراز هویت/URL کنترل/نام هاست/نود خروجی و گزینه‌های مسیر Tailscale با هویت نود روی خود دستگاه) که به‌صورت اندپوینت داخل هسته Hiddify (x-ray, sing-box) روی همه معماری‌ها اجرا می‌شود و با مداد روی ردیف سرورش قابل ویرایش و از صفحه ویرایش با تأیید قابل حذف است؛ فایل‌های `.ovpn` (پروفایل `auth-user-pass` بدون اطلاعات ورود ذخیره‌شده، هنگام اتصال نام کاربری و رمز را می‌پرسد) و `.sswan` و `.mobileconfig` و پروفایل XML مربوط به AnyConnect هم از زبانه فایل/متن وارد می‌شوند
- ✏️ **افزودن دستی و ویرایش با مداد برای همه پروتکل‌ها** — اندپوینت‌های WireGuard و OpenConnect و OpenVPN و IKEv2 و SSTP و MASQUE و Tailscale و AmneziaWG و WARP و Tunnel و همه پروتکل‌های پروکسی (SSH و Juicity و Mieru و ShadowQUIC و Sudoku و TrustTunnel و DNSTT و MasterDNS و Soar و GooseRelay و Call و Bond و MASQUE (WARP) و WireGuard قدیمی و Xray) فیلدبه‌فیلد، با ترنسپورت‌های Xray ‏(XHTTP و XDRIVE و mKCP و raw) و FinalMask و مالتی‌پلکس RMUX و رمزنگاری VLESS؛ هر سرور (حتی VLESS) در همان جای خودش قابل ویرایش است و از صفحه ویرایشش با تأیید قابل حذف است
- 🌀 **Psiphon و زنجیره پروکسی** — Psiphon رایگان به‌تنهایی، یا زنجیره هر سرور (VLESS، VMess، Trojan، Shadowsocks، Hysteria2، TUIC، WireGuard و…) یا Aether پشت/جلوی Psiphon، با ذخیره به‌صورت پروفایل Psiphon (هنگام اتصال هرگز پرسیده نمی‌شود)؛ کشور خروجی از یک باکس انتخاب محلی‌شده انتخاب می‌شود
- 🌗 **پوسته تیره / روشن** — تنظیمات ← ظاهر، در کل برنامه اعمال و ذخیره می‌شود
- **سابسکریپشن محلی** — گروه‌های نام‌دار بدون URL: از **سرورها ← منابع ← سابسکریپشن جدید ← محلی** یکی بساز (یا **لینک خارجی** برای URL سابسکریپشن، که افزودن سرور را با نوع URL از پیش انتخاب‌شده باز می‌کند) و کانفیگ‌ها را یکی‌یکی یا به‌صورت فهرست به آن اضافه کن (چسباندن، فایل، QR، دستی، Aether، VPN)؛ هر وارد کردن محلی می‌پرسد کانفیگ مال کدام سابسکریپشن محلی است؛ باز کردن **سرورها** روی سابسکریپشن کانفیگ انتخابی باز می‌شود (هر وقت خواستی با چیپ‌ها عوضش کن) و نام‌های تکراری سرور دقیقاً همان‌طور که هستند و بدون هیچ شماره‌ای نمایش داده می‌شوند
- 🧅 **پروفایل‌ها و زنجیره Tor** — افزودن سرور ← Tor: Tor رایگان به‌تنهایی (باینری همراه Tor 0.4.9.18؛ روی x86 سی‌ودوبیتی نیست) یا زنجیره Tor ← سرور، سرور ← Tor یا Aether (WARP) ← Tor به‌صورت پروفایل Tor؛ کشور خروجی و خطوط بریج اختیاری — بریج‌های obfs4 و WebTunnel و Snowflake با lyrebird همراه اپ پشتیبانی می‌شوند. بریج اختیاری است — اگر Tor روی شبکه‌ات فیلتر است، فرم Tor می‌تواند بریج‌ها را خودکار بگیرد (نوع بریج obfs4/WebTunnel/Snowflake/meek-azure/vanilla و چک‌باکس IPv6، مثل bridges.torproject.org/options؛ اگر BridgeDB کپچا بخواهد، Veloce آن را دور نمی‌زند و به بریج‌های پیش‌فرض عمومی Tor برمی‌گردد یا می‌گوید در مرورگر حلش کنی و پیست کنی)، یا می‌توانی خطوط بریج رایگان را از ربات تلگرام پروژه Tor یعنی [@GetBridgesBot](https://t.me/GetBridgesBot) (یا دکمه **باز کردن @GetBridgesBot در تلگرام** در فرم Tor) بگیری و در پروفایل Tor پیست کنی
- **حالت سرویس VPN / پروکسی** — تنظیمات ← حالت سرویس: VPN (پیش‌فرض، تونل VpnService اندروید) یا پروکسی (بدون تونل؛ ورودی ترکیبی SOCKS5/HTTP محلی روی پورت دلخواه تو که اپ‌های دیگر دستی به آن وصل می‌شوند)، با ذخیره انتخاب و پورت
- **قوانین مسیریابی سفارشی** — مسیریابی ← قوانین مسیریابی سفارشی: قوانین خودت بر اساس پسوند/کلمه کلیدی دامنه، IP/CIDR، پورت یا بازه، نام پکیج اندروید و نام پردازش (در صورت پشتیبانی)، هرکدام به پروکسی/مستقیم/مسدود، با ترتیب (اولین منطبق برنده است) و فعال/غیرفعال، قبل از مسیریابی منطقه‌ای
- **اشتراک LAN / وای‌فای** — مسیریابی ← اشتراک LAN: اشتراک پروکسی با دستگاه‌های دیگر به‌صورت ترکیبی SOCKS5+HTTP یا فقط SOCKS5 یا فقط HTTP، روی پورت دلخواه، بایند روی همه اینترفیس‌ها یا فقط آدرس LAN، با احراز هویت اختیاری نام کاربری/رمز، نمایش IP شبکه محلی و کد QR برای پیکربندی دستگاه دیگر؛ شروع/توقف با کلید اشتراک (هنگام اتصال اجرا می‌شود)
- **وارد کردن Clash YAML** — کانفیگ Clash/Clash.Meta را در زبانه متن یا فایل بچسبان یا باز کن تا ورودی‌های `proxies` آن خودکار تبدیل شوند (انواع رایج پروکسی با گزینه‌های TLS/ترانسپورت)؛ قوانین/گروه‌ها/ارائه‌دهنده‌های مخصوص Clash وارد نمی‌شوند — برای آن‌ها از قوانین مسیریابی سفارشی و اشتراک‌های Veloce استفاده کن و وقتی حفظ دقیق گزینه‌ها مهم است JSON بومی sing-box را به کار ببر
- **یک زبانه فایل برای همه‌چیز** — فایل‌های WireGuard/AmneziaWG ‏.conf و OpenVPN ‏.ovpn و ‏.txt و ‏.json و Clash ‏.yaml/.yml و Base64 و لینک‌های اشتراکی و SIP008 و فایل‌های پروفایل VPN بر اساس محتوا خودکار شناسایی می‌شوند
- **سابسکریپشن و لینک اشتراکی** — وارد کردن پروفایل از URL یا لینک
- **موقعیت خروج در خانه** — هنگام اتصال، کارت سرور انتخابی پرچم و شهر/کشور خروج را نشان می‌دهد که از داخل تونل از ipwho.is و در صورت خطا از freeipapi.com گرفته می‌شود؛ وقتی پیدا شد تا پایان همان اتصال می‌ماند — جابه‌جایی بین تب‌ها یا برنامه‌ها دوباره آن را جست‌وجو نمی‌کند و با قطع اتصال یا تعویض سرور پاک می‌شود
- **تست تأخیر واقعی** — تأخیر یکپارچه مثل Hiddify به‌صورت پیش‌فرض: درخواست دو بار روی یک اتصال از داخل هر سرور اجرا می‌شود و فقط دومی گزارش می‌شود (حالت Cold و تست‌های URL/TCP/ICMP در تنظیمات) (پروفایل‌های WireGuard و OpenConnect و OpenVPN و IKEv2 و SSTP و MASQUE و Tailscale و Tor در هیچ حالتی پینگ/تست ندارند؛ Psiphon همیشه تست URL می‌گیرد)؛ تست همگانی تعداد انتخاب‌شده سرور را هم‌زمان و موازی تست می‌کند (Settings → Real Delay → «Servers tested at once»، از 1 تا 32 و پیش‌فرض 32؛ هر تست تمام‌شده بلافاصله جایش را به سرور بعدی صف می‌دهد)، سرورهای سریع پشت سرورهای کند نمی‌مانند و هر نتیجه همان لحظه که برسد نمایش داده می‌شود؛ در صفحه اصلی پینگ کانفیگ متصل زیر دکمه پاور نمایش داده می‌شود و با زدن روی آن همان کانفیگ دوباره تست می‌شود
- **روتینگ هوشمند** — روتینگ منطقه‌ای (ایران، چین، روسیه، افغانستان، اندونزی، ترکیه، برزیل، سایر) با حالت مستقیم/پروکسی و rule set داخلی
- **پروکسی برای هر اپ** — انتخاب اینکه کدام اپ‌ها از تونل رد شوند
- **تغییر سرور بدون قطع کردن** — موقع اتصال سرور را عوض کن، خودکار reconnect می‌شود
- **ایمپورت موقع اتصال** — از هر صفحه‌ای حتی وقتی وصلی سرور جدید وارد کن
- **رابط مدرن Material 3** — تمیز، سریع و تاریک‌محور
- **ذخیره‌سازی امن** — پروفایل‌ها در خزانه رمزنگاری‌شده نگه داشته می‌شوند

## پروتکل‌ها

| دسته | پشتیبانی |
| --- | --- |
| پروکسی | VLESS · VMess · Trojan · Shadowsocks · Hysteria · Hysteria2 · TUIC · ShadowTLS · AnyTLS · Snell · SSH · Naive · SOCKS · HTTP · Juicity · Mieru · ShadowQUIC · Sudoku · TrustTunnel · DNSTT · MasterDNS · Soar · GooseRelay · Call · Bond · MASQUE (WARP) · WireGuard (legacy) · Xray |
| اندپوینت VPN | WireGuard · Tailscale · OpenConnect · OpenVPN · IKEv2 · SSTP · MASQUE · AmneziaWG · WARP · Tunnel |
| Psiphon | Psiphon (free, exit-country select, proxy chaining) |
| Tor | Tor (رایگان، هسته Tor 0.4.9.18 همراه اپ، انتخاب کشور خروجی، بریج، زنجیره پروکسی) |
| ترنسپورت | TCP · WebSocket · HTTPUpgrade · gRPC (custom path) · QUIC · Xray transports: XHTTP · XDRIVE · mKCP · raw · FinalMask · RMUX multiplex · Shadowsocks obfs plugin |
| امنیت | TLS · REALITY · اثر انگشت uTLS |

## دانلود

آخرین APK ساین‌شده را از
[GitHub Releases](https://github.com/frank-vpl/Veloce/releases/latest) بگیر.
نسخه یونیورسال و نسخه‌های جدا برای هر معماری (arm64-v8a، armeabi-v7a،
x86_64 و x86) منتشر می‌شوند. نیازمند اندروید 6.0 (API 23) یا بالاتر.

## ساخت از سورس

پیش‌نیازها: JDK 17 و Android SDK platform 37.

```bash
export ANDROID_HOME=/path/to/android-sdk
bash build.sh
```

این اسکریپت کتابخانه هسته Hiddify (x-ray, sing-box) را در
`app/libs/hiddify-core.aar` و باینری‌های هسته Aether را در
`app/src/main/jniLibs/<abi>/libaether.so` دانلود می‌کند (با بررسی SHA-256،
برای arm64-v8a / armeabi-v7a / x86_64)، تست‌های Kotlin را اجرا می‌کند و
APK را می‌سازد.

بیلد، تست، ساین و انتشار ریلیز در CI با GitHub Actions انجام می‌شود؛
`.github/workflows/android.yml` را ببین.

## تکنولوژی‌ها

| لایه | تکنولوژی |
| --- | --- |
| رابط کاربری | Kotlin · Jetpack Compose · Material 3 |
| هسته‌ها | Hiddify (x-ray, sing-box) Core v6.2.1 (پروکسی، با ترنسپورت‌های Xray) · Aether Core v2.5.0 (Cloudflare WARP) · Psiphon Core v2.0.44 · Tor Core v0.4.9.18 |
| شبکه | OkHttp · coroutines |
| بیلد | Gradle · GitHub Actions |

## توسعه‌دهنده

**حسین پیرا** — تلگرام [@h3dev](https://t.me/h3dev) · گیت‌هاب [@frank-vpl](https://github.com/frank-vpl) · h3dev.pira@gmail.com

## لایسنس

ولوچه نرم‌افزار آزاد با لایسنس
[GNU General Public License v3.0](LICENSE) است.


[مستندات](docs/README.md)
