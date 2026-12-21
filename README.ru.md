<div align="center">

[English](README.md) · [فارسی](README.fa.md) · [中文](README.zh.md) · [Русский](README.ru.md)

</div>

<div align="center">

<img src="docs/veloce.svg" width="112" alt="Логотип Veloce" />

# Veloce

**Быстрый и современный VPN-клиент для Android на ядре Hiddify.**

[![Последняя версия](https://img.shields.io/github/v/release/frank-vpl/Veloce?style=for-the-badge&label=Latest%20release&color=6d5df6)](https://github.com/frank-vpl/Veloce/releases/latest)
[![Загрузки](https://img.shields.io/github/downloads/frank-vpl/Veloce/total?style=for-the-badge&label=Downloads&color=00b894)](https://github.com/frank-vpl/Veloce/releases)
[![Android](https://img.shields.io/badge/Android-6.0%2B-3ddc84?style=for-the-badge&logo=android&logoColor=white)](https://github.com/frank-vpl/Veloce/releases/latest)
[![Лицензия](https://img.shields.io/badge/License-GPL--3.0-blue?style=for-the-badge)](LICENSE)

[Скачать](https://github.com/frank-vpl/Veloce/releases/latest) · [Возможности](#возможности) · [Протоколы](#протоколы) · [Сборка из исходников](#сборка-из-исходников) · [Разработчик](#разработчик) · [English](README.md)

</div>

---

## О проекте

Veloce — нативный VPN-клиент для Android, написанный на Kotlin и
Jetpack Compose, с ядром [Hiddify](https://github.com/hiddify/hiddify-core)
прямо внутри приложения. Отдельной загрузки ядра и внешних зависимостей
нет; установите APK и подключайтесь.

Он импортирует подписки и ссылки для обмена, измеряет реальную задержку
через прокси и направляет трафик умной маршрутизацией, включая
региональную маршрутизацию, как в Hiddify (Иран, Китай, Россия, Афганистан, Индонезия, Турция, Бразилия и другие), со встроенными наборами правил
geoip и geosite.

## Возможности

- **Встроенное ядро Hiddify** — полное ядро внутри APK в виде нативной библиотеки
- **Подписки и ссылки** — импорт профилей по URL или ссылке
- **Тест реальной задержки** — измерение реального времени ответа HTTPS каждого сервера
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

Скрипт скачивает библиотеку ядра Hiddify в
`app/libs/hiddify-core.aar`, запускает тесты Kotlin и собирает APK.

Сборка, тесты, подпись и публикация релизов выполняются в CI на
GitHub Actions; см. `.github/workflows/android.yml`.

## Технологии

| Слой | Технологии |
| --- | --- |
| Интерфейс | Kotlin · Jetpack Compose · Material 3 |
| Ядро | Hiddify core · gRPC |
| Сеть | OkHttp · coroutines |
| Сборка | Gradle · GitHub Actions |

## Разработчик

**Hossein Pira** — Telegram [@h3dev](https://t.me/h3dev) · GitHub [@frank-vpl](https://github.com/frank-vpl) · h3dev.pira@gmail.com

## Лицензия

Veloce — свободное программное обеспечение под лицензией
[GNU General Public License v3.0](LICENSE).


[Документация](docs/README.md)
