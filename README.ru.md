<div align="center">

[English](README.md) · [فارسی](README.fa.md) · [中文](README.zh.md) · [Русский](README.ru.md)

</div>

<div align="center">

<img src="docs/veloce.svg" width="112" alt="Логотип Veloce" />

# Veloce

**Быстрый и современный VPN-клиент для Android на ядрах sing-box (Hiddify) и Aether (WARP) и Psiphon.**

[![Последняя версия](https://img.shields.io/github/v/release/frank-vpl/Veloce?style=for-the-badge&label=Latest%20release&color=6d5df6)](https://github.com/frank-vpl/Veloce/releases/latest)
[![Загрузки](https://img.shields.io/github/downloads/frank-vpl/Veloce/total?style=for-the-badge&label=Downloads&color=00b894)](https://github.com/frank-vpl/Veloce/releases)
[![Android](https://img.shields.io/badge/Android-6.0%2B-3ddc84?style=for-the-badge&logo=android&logoColor=white)](https://github.com/frank-vpl/Veloce/releases/latest)
[![Лицензия](https://img.shields.io/badge/License-GPL--3.0-blue?style=for-the-badge)](LICENSE)

[Скачать](https://github.com/frank-vpl/Veloce/releases/latest) · [Возможности](#возможности) · [Протоколы](#протоколы) · [Сборка из исходников](#сборка-из-исходников) · [Разработчик](#разработчик) · [English](README.md)

</div>

---

## О проекте

Veloce — нативный VPN-клиент для Android, написанный на Kotlin и
Jetpack Compose, с ядром [sing-box (Hiddify)](https://github.com/hiddify/hiddify-core)
v6.2.1 прямо внутри приложения и встроенным ядром
[Aether](https://github.com/CluvexStudio/Aether) **v2.5.0** для профилей
Cloudflare WARP. Отдельная установка sing-box (Hiddify) или Aether не нужна;
установите APK и подключайтесь.

Он импортирует подписки и ссылки для обмена, измеряет реальную задержку
через прокси и направляет трафик умной маршрутизацией, включая
региональную маршрутизацию, как в sing-box (Hiddify) (Иран, Китай, Россия, Афганистан, Индонезия, Турция, Бразилия и другие), со встроенными наборами правил
geoip и geosite.

## Возможности

- **Встроенные ядра sing-box (Hiddify) v6.2.1 и Aether v2.5.0** — оба ядра внутри APK в виде нативных библиотек, скачиваются и проверяются по SHA-256 при сборке
- **Профили Aether WARP** — Добавить серверы → Aether: подключение через Cloudflare WARP без сервера и файла конфигурации; встроенное ядро [Aether](https://github.com/CluvexStudio/Aether) v2.5.0 (AGPL-3.0) регистрирует бесплатную идентичность и ищет шлюз (MASQUE / WireGuard / Gool / Gool classic / MASQUE-in-MASQUE), редактируется в любой момент карандашом в строке сервера. Недоступно на 32-битном x86, для которого нет официального бинарника Aether
- **Профили WireGuard, OpenConnect, OpenVPN и IKEv2** — Добавить серверы → VPN: полная форма (ключи/адреса/разрешённые IP/поддержка соединения WireGuard; сервер, разновидность/транспорт, логин/пароль, группа аутентификации, идентификаторы, предварительный общий ключ, сертификаты CA/клиента, TLS-ключ OpenVPN), работающая как эндпоинты внутри ядра sing-box (Hiddify) на всех ABI и редактируемая карандашом в строке сервера; файлы `.ovpn` (профиль `auth-user-pass` без сохранённых учётных данных спросит логин и пароль при подключении), strongSwan `.sswan`, Apple `.mobileconfig` и XML-профили AnyConnect импортируются со вкладок «Файл»/«Текст»
- **Локальные подписки** — именованные группы без URL: создайте одну через **Серверы → Источники → Новая подписка → Локальная** (или **Внешняя ссылка** для URL подписки — откроется добавление серверов с предвыбранным типом URL) и добавляйте конфигурации по одной или списком (вставка, файл, QR, вручную, Aether, VPN); каждый локальный импорт спрашивает, к какой локальной подписке относится конфигурация
- ✏️ **Ручное добавление и редактирование карандашом для всех протоколов** — WireGuard, OpenConnect, OpenVPN и IKEv2 поле за полем; каждый сервер (включая VLESS) редактируется на месте и удаляется с экрана редактирования после подтверждения
- 🌀 **Psiphon и цепочки прокси** — бесплатный Psiphon сам по себе или цепочка любого сервера (VLESS, VMess, Trojan, Shadowsocks, Hysteria2, TUIC, WireGuard, …) или Aether перед/после Psiphon, сохранённым профилем Psiphon (при подключении никогда не спрашивается); страна выхода выбирается из локализованного списка
- 🌗 **Тёмная / светлая тема** — Настройки → Внешний вид, применяется во всём приложении и запоминается
- **Одна вкладка «Файл» для всего** — WireGuard `.conf`, OpenVPN `.ovpn`, `.txt`, `.json`, Clash `.yaml`/`.yml`, Base64, ссылки, SIP008 и файлы VPN-профилей определяются автоматически по содержимому
- **Подписки и ссылки** — импорт профилей по URL или ссылке
- **Тест реальной задержки** — измерение реального времени ответа HTTPS каждого сервера (у профилей WireGuard, OpenConnect, OpenVPN и IKEv2 нет пинга/теста: эндпоинты не поддерживают urltest)
- **Умная маршрутизация** — региональная маршрутизация (Иран, Китай, Россия, Афганистан, Индонезия, Турция, Бразилия, другие), режимы прямого подключения/прокси, встроенные наборы правил
- **Прокси для каждого приложения** — выбор, какие приложения идут через туннель
- **Смена сервера без отключения** — меняйте сервер во время подключения, переподключение автоматическое
- **Импорт во время подключения** — добавляйте новые серверы с любого экрана, даже будучи подключённым
- **Современный интерфейс Material 3** — чистый, быстрый, с акцентом на тёмную тему
- **Безопасное хранение** — профили хранятся в зашифрованном хранилище

## Протоколы

| Категория | Поддержка |
| --- | --- |
| Прокси | VLESS · VMess · Trojan · Shadowsocks · Hysteria · Hysteria2 · TUIC · ShadowTLS · AnyTLS · Snell · SSH · Naive · SOCKS · HTTP |
| VPN-эндпоинты | WireGuard · Tailscale · OpenConnect · OpenVPN · IKEv2 · SSTP · MASQUE |
| Psiphon | Psiphon (free, exit-country select, proxy chaining) |
| Транспорты | TCP · WebSocket · HTTPUpgrade · gRPC · QUIC |
| Безопасность | TLS · REALITY · отпечаток uTLS |

## Скачать

Возьмите последний подписанный APK из
[GitHub Releases](https://github.com/frank-vpl/Veloce/releases/latest).
Публикуются универсальная версия и отдельные сборки для каждой
архитектуры (arm64-v8a, armeabi-v7a, x86_64 и x86). Требуется
Android 6.0 (API 23) или новее.

## Сборка из исходников

Требования: JDK 17, Android SDK platform 37.

```bash
export ANDROID_HOME=/path/to/android-sdk
bash build.sh
```

Скрипт скачивает библиотеку ядра sing-box (Hiddify) в
`app/libs/hiddify-core.aar` и бинарники ядра Aether в
`app/src/main/jniLibs/<abi>/libaether.so` (с проверкой SHA-256, arm64-v8a /
armeabi-v7a / x86_64), запускает тесты Kotlin и собирает APK.

Сборка, тесты, подпись и публикация релизов выполняются в CI на
GitHub Actions; см. `.github/workflows/android.yml`.

## Технологии

| Слой | Технологии |
| --- | --- |
| Интерфейс | Kotlin · Jetpack Compose · Material 3 |
| Ядра | sing-box (Hiddify) Core v6.2.1 (прокси) · Aether Core v2.5.0 (Cloudflare WARP) · Psiphon Core v2.0.44 |
| Сеть | OkHttp · coroutines |
| Сборка | Gradle · GitHub Actions |

## Разработчик

**Hossein Pira** — Telegram [@h3dev](https://t.me/h3dev) · GitHub [@frank-vpl](https://github.com/frank-vpl) · h3dev.pira@gmail.com

## Лицензия

Veloce — свободное программное обеспечение под лицензией
[GNU General Public License v3.0](LICENSE).


[Документация](docs/README.md)
