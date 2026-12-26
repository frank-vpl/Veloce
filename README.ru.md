<div align="center">

[English](README.md) · [فارسی](README.fa.md) · [中文](README.zh.md) · [Русский](README.ru.md)

</div>

<div align="center">

<img src="docs/veloce.svg" width="112" alt="Логотип Veloce" />

# Veloce

**Быстрый и современный VPN-клиент для Android на ядрах Hiddify (x-ray, sing-box), Aether (WARP), Psiphon и Tor.**

[![Последняя версия](https://img.shields.io/github/v/release/frank-vpl/Veloce?style=for-the-badge&label=Latest%20release&color=6d5df6)](https://github.com/frank-vpl/Veloce/releases/latest)
[![Загрузки](https://img.shields.io/github/downloads/frank-vpl/Veloce/total?style=for-the-badge&label=Downloads&color=00b894)](https://github.com/frank-vpl/Veloce/releases)
[![Android](https://img.shields.io/badge/Android-6.0%2B-3ddc84?style=for-the-badge&logo=android&logoColor=white)](https://github.com/frank-vpl/Veloce/releases/latest)
[![Лицензия](https://img.shields.io/badge/License-GPL--3.0-blue?style=for-the-badge)](LICENSE)

[Скачать](https://github.com/frank-vpl/Veloce/releases/latest) · [Возможности](#возможности) · [Протоколы](#протоколы) · [Сборка из исходников](#сборка-из-исходников) · [Разработчик](#разработчик) · [English](README.md)

</div>

---

## О проекте

Veloce — нативный VPN-клиент для Android, написанный на Kotlin и
Jetpack Compose, с ядром [Hiddify (x-ray, sing-box)](https://github.com/hiddify/hiddify-core)
v6.2.1 прямо внутри приложения и встроенным ядром
[Aether](https://github.com/CluvexStudio/Aether) **v2.5.0** для профилей
Cloudflare WARP. Также в комплекте ядро Psiphon и ядро Tor **0.4.9.18** для профилей Tor. Отдельная установка ядер не нужна;
установите APK и подключайтесь.

Он импортирует подписки и ссылки для обмена, измеряет реальную задержку
через прокси и направляет трафик умной маршрутизацией, включая
региональную маршрутизацию, как в Hiddify (x-ray, sing-box) (Иран, Китай, Россия, Афганистан, Индонезия, Турция, Бразилия и другие), со встроенными наборами правил
geoip и geosite.

## Возможности

- **Встроенные ядра Hiddify (x-ray, sing-box) v6.2.1 и Aether v2.5.0** — оба ядра внутри APK в виде нативных библиотек, скачиваются и проверяются по SHA-256 при сборке
- **Профили Aether WARP** — Добавить серверы → Aether: подключение через Cloudflare WARP без сервера и файла конфигурации; встроенное ядро [Aether](https://github.com/CluvexStudio/Aether) v2.5.0 (AGPL-3.0) регистрирует бесплатную идентичность и ищет шлюз (MASQUE / WireGuard / Gool / Gool classic / MASQUE-in-MASQUE), редактируется в любой момент карандашом в строке сервера. Недоступно на 32-битном x86, для которого нет официального бинарника Aether
- **Профили WireGuard, OpenConnect, OpenVPN, IKEv2, SSTP, MASQUE и Tailscale** — Добавить серверы → VPN: полная форма (ключи/адреса/разрешённые IP/поддержка соединения WireGuard; сервер, разновидность/транспорт, логин/пароль, группа аутентификации, идентификаторы, предварительный общий ключ, сертификаты CA/клиента, TLS-ключ OpenVPN; заголовок хоста/EAP-идентификатор/методы аутентификации/MPPE для SSTP; пользовательский MASQUE CONNECT-IP с версией HTTP, путём и адресами туннеля — ваш собственный MASQUE-сервер, отдельно от Aether WARP; ключ аутентификации/URL управления/имя хоста/выходной узел и параметры маршрутов Tailscale, идентичность узла хранится на устройстве), работающая как эндпоинты внутри ядра Hiddify (x-ray, sing-box) на всех ABI, редактируемая карандашом в строке сервера и удаляемая с экрана редактирования после подтверждения; файлы `.ovpn` (профиль `auth-user-pass` без сохранённых учётных данных спросит логин и пароль при подключении), strongSwan `.sswan`, Apple `.mobileconfig` и XML-профили AnyConnect импортируются со вкладок «Файл»/«Текст»
- **Локальные подписки** — именованные группы без URL: создайте одну через **Серверы → Источники → Новая подписка → Локальная** (или **Внешняя ссылка** для URL подписки — откроется добавление серверов с предвыбранным типом URL) и добавляйте конфигурации по одной или списком (вставка, файл, QR, вручную, Aether, VPN, Psiphon, Tor); каждый локальный импорт спрашивает, к какой локальной подписке относится конфигурация; открытие **Серверов** сразу показывает подписку выбранной конфигурации (вкладку можно сменить в любой момент), а одинаковые имена серверов показываются как есть, без добавления номеров
- ✏️ **Ручное добавление и редактирование карандашом для всех протоколов** — эндпоинты WireGuard, OpenConnect, OpenVPN, IKEv2, SSTP, MASQUE, Tailscale, AmneziaWG, WARP и Tunnel и все прокси-протоколы (SSH, Juicity, Mieru, ShadowQUIC, Sudoku, TrustTunnel, DNSTT, MasterDNS, Soar, GooseRelay, Call, Bond, MASQUE (WARP), устаревший WireGuard и Xray) поле за полем, с Xray-транспортами (XHTTP, XDRIVE, mKCP, raw), FinalMask, мультиплексом RMUX и VLESS Encryption; каждый сервер (включая VLESS) редактируется на месте и удаляется с экрана редактирования после подтверждения
- 🌀 **Psiphon и цепочки прокси** — бесплатный Psiphon сам по себе или цепочка любого сервера (VLESS, VMess, Trojan, Shadowsocks, Hysteria2, TUIC, WireGuard, …) или Aether перед/после Psiphon, сохранённым профилем Psiphon (при подключении никогда не спрашивается); страна выхода выбирается из локализованного списка
- 🌗 **Тёмная / светлая тема** — Настройки → Внешний вид, применяется во всём приложении и запоминается
- 🧅 **Профили и цепочки Tor** — Добавить серверы → Tor: бесплатный Tor сам по себе (встроенный бинарник Tor 0.4.9.18; нет на 32-битном x86) или цепочки Tor → сервер, сервер → Tor, Aether (WARP) → Tor, сохранённые профилем Tor; необязательные страна выхода и строки мостов — мосты obfs4, WebTunnel и Snowflake поддерживаются через встроенный lyrebird. Мосты необязательны — если Tor фильтруется в вашей сети, форма Tor может получить мосты автоматически (тип моста obfs4/WebTunnel/Snowflake/meek-azure/vanilla и флажок IPv6, как на bridges.torproject.org/options; если BridgeDB запросит капчу, Veloce не обходит её и переходит к публичным мостам Tor по умолчанию или просит решить её в браузере и вставить строки), а бесплатные строки мостов можно также получить у Telegram-бота проекта Tor [@GetBridgesBot](https://t.me/GetBridgesBot) (или кнопка **Открыть @GetBridgesBot в Telegram** в форме Tor) и вставить в профиль Tor
- **Режим службы VPN / Прокси** — Настройки → Режим службы: VPN (по умолчанию, туннель Android VpnService) или Прокси (без туннеля; локальный смешанный вход SOCKS5/HTTP на вашем порту, на который другие приложения указывают вручную), выбор и порт сохраняются
- **Пользовательские правила маршрутизации** — Маршрутизация → Пользовательские правила: свои правила по суффиксу/ключевому слову домена, IP/CIDR, порту или диапазону, имени пакета Android и имени процесса (где поддерживается), каждое — прокси, напрямую или блокировка, с порядком (первое совпадение побеждает) и включением/отключением, до региональной маршрутизации
- **Общий доступ LAN / Wi-Fi** — Маршрутизация → Общий доступ LAN: поделитесь прокси с другими устройствами — смешанный SOCKS5+HTTP, только SOCKS5 или только HTTP, свой порт, привязка ко всем интерфейсам или только к адресу LAN, необязательная аутентификация по логину/паролю, показ IP LAN и QR-код для настройки другого устройства; запуск/остановка переключателем (работает при подключении)
- **Импорт Clash YAML** — вставьте или откройте конфигурацию Clash/Clash.Meta на вкладке «Текст» или «Файл», и её записи `proxies` преобразуются автоматически (обычные типы прокси с параметрами TLS/транспорта); правила, группы и провайдеры Clash не импортируются — используйте пользовательские правила маршрутизации и подписки Veloce, а для точного сохранения параметров — нативный JSON sing-box
- **Одна вкладка «Файл» для всего** — WireGuard/AmneziaWG `.conf`, OpenVPN `.ovpn`, `.txt`, `.json`, Clash `.yaml`/`.yml`, Base64, ссылки, SIP008 и файлы VPN-профилей определяются автоматически по содержимому
- **Подписки и ссылки** — импорт профилей по URL или ссылке
- **Локация выхода на главном экране** — при подключении карточка выбранного сервера показывает флаг и город/страну выхода, запрашиваемые через туннель с ipwho.is с запасным freeipapi.com; после нахождения она сохраняется на всё соединение — переключение вкладок или приложений не запрашивает её заново, а при отключении или смене сервера она очищается
- **Тест реальной задержки** — унифицированная задержка, как в Hiddify, по умолчанию: запрос выполняется дважды по одному соединению через каждый сервер, показывается только второй (режим Cold и тесты URL/TCP/ICMP в настройках) (у профилей WireGuard, OpenConnect, OpenVPN, IKEv2, SSTP, MASQUE, Tailscale и Tor нет пинга/теста ни в одном режиме; Psiphon всегда использует URL-тест); групповой тест проверяет выбранное число серверов одновременно и параллельно (Settings → Real Delay → «Servers tested at once», 1–32, по умолчанию 32; каждый завершённый тест сразу освобождает место следующему серверу в очереди), быстрые серверы не ждут медленных, и каждый результат показывается сразу по получении; на главном экране пинг подключённого конфига показывается под кнопкой питания, и нажатие на него повторно тестирует этот конфиг
- **Умная маршрутизация** — региональная маршрутизация (Иран, Китай, Россия, Афганистан, Индонезия, Турция, Бразилия, другие), режимы прямого подключения/прокси, встроенные наборы правил
- **Прокси для каждого приложения** — выбор, какие приложения идут через туннель
- **Смена сервера без отключения** — меняйте сервер во время подключения, переподключение автоматическое
- **Импорт во время подключения** — добавляйте новые серверы с любого экрана, даже будучи подключённым
- **Современный интерфейс Material 3** — чистый, быстрый, с акцентом на тёмную тему
- **Безопасное хранение** — профили хранятся в зашифрованном хранилище

## Протоколы

| Категория | Поддержка |
| --- | --- |
| Прокси | VLESS · VMess · Trojan · Shadowsocks · Hysteria · Hysteria2 · TUIC · ShadowTLS · AnyTLS · Snell · SSH · Naive · SOCKS · HTTP · Juicity · Mieru · ShadowQUIC · Sudoku · TrustTunnel · DNSTT · MasterDNS · Soar · GooseRelay · Call · Bond · MASQUE (WARP) · WireGuard (legacy) · Xray |
| VPN-эндпоинты | WireGuard · Tailscale · OpenConnect · OpenVPN · IKEv2 · SSTP · MASQUE · AmneziaWG · WARP · Tunnel |
| Psiphon | Psiphon (free, exit-country select, proxy chaining) |
| Tor | Tor (бесплатный, Tor Core 0.4.9.18 в комплекте, выбор страны выхода, мосты, цепочки прокси) |
| Транспорты | TCP · WebSocket · HTTPUpgrade · gRPC (custom path) · QUIC · Xray transports: XHTTP · XDRIVE · mKCP · raw · FinalMask · RMUX multiplex · Shadowsocks obfs plugin |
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

Скрипт скачивает библиотеку ядра Hiddify (x-ray, sing-box) в
`app/libs/hiddify-core.aar` и бинарники ядра Aether в
`app/src/main/jniLibs/<abi>/libaether.so` (с проверкой SHA-256, arm64-v8a /
armeabi-v7a / x86_64), запускает тесты Kotlin и собирает APK.

Сборка, тесты, подпись и публикация релизов выполняются в CI на
GitHub Actions; см. `.github/workflows/android.yml`.

## Технологии

| Слой | Технологии |
| --- | --- |
| Интерфейс | Kotlin · Jetpack Compose · Material 3 |
| Ядра | Hiddify (x-ray, sing-box) Core v6.2.1 (прокси, включая Xray-транспорты) · Aether Core v2.5.0 (Cloudflare WARP) · Psiphon Core v2.0.44 · Tor Core v0.4.9.18 |
| Сеть | OkHttp · coroutines |
| Сборка | Gradle · GitHub Actions |

## Разработчик

**Hossein Pira** — Telegram [@h3dev](https://t.me/h3dev) · GitHub [@frank-vpl](https://github.com/frank-vpl) · h3dev.pira@gmail.com

## Лицензия

Veloce — свободное программное обеспечение под лицензией
[GNU General Public License v3.0](LICENSE).


[Документация](docs/README.md)
