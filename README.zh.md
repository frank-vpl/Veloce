<div align="center">

[English](README.md) · [فارسی](README.fa.md) · [中文](README.zh.md) · [Русский](README.ru.md)

</div>

<div align="center">

<img src="docs/veloce.svg" width="112" alt="Veloce 标志" />

# Veloce

**快速、现代的 Android VPN 客户端，内置 sing-box 内核。**

[![最新版本](https://img.shields.io/github/v/release/frank-vpl/Veloce?style=for-the-badge&label=Latest%20release&color=6d5df6)](https://github.com/frank-vpl/Veloce/releases/latest)
[![下载量](https://img.shields.io/github/downloads/frank-vpl/Veloce/total?style=for-the-badge&label=Downloads&color=00b894)](https://github.com/frank-vpl/Veloce/releases)
[![Android](https://img.shields.io/badge/Android-6.0%2B-3ddc84?style=for-the-badge&logo=android&logoColor=white)](https://github.com/frank-vpl/Veloce/releases/latest)
[![许可证](https://img.shields.io/badge/License-GPL--3.0-blue?style=for-the-badge)](LICENSE)

[下载](https://github.com/frank-vpl/Veloce/releases/latest) · [功能](#功能) · [协议](#协议) · [从源码构建](#从源码构建) · [开发者](#开发者) · [English](README.md)

</div>

---

## 介绍

Veloce 是一款原生 Android VPN 客户端，使用 Kotlin 和 Jetpack Compose
构建，[sing-box](https://github.com/SagerNet/sing-box) 内核直接内置在
应用中。无需单独下载内核，也没有外部依赖；安装 APK 即可连接。

它可以导入订阅和分享链接，通过代理测量真实延迟，并以智能路由引导
流量，包括内置 geoip 和 geosite 规则集的伊朗专用路由。

## 功能

- **内置 sing-box 内核** — 完整内核以原生库形式包含在 APK 中
- **订阅和分享链接** — 通过 URL 或链接导入配置
- **真实延迟测试** — 测量每个服务器的真实 HTTPS 响应时间
- **智能路由** — 使用内置规则集的伊朗直连/代理模式
- **按应用代理** — 选择哪些应用通过隧道
- **不断开切换服务器** — 连接时更换服务器，自动重新连接
- **连接时导入** — 即使已连接，也可以在任意页面导入新服务器
- **现代 Material 3 界面** — 简洁、快速、以深色为主
- **安全存储** — 配置保存在加密保险库中

## 协议

| 类别 | 支持 |
| --- | --- |
| 代理 | VLESS · VMess · Trojan · Shadowsocks · Hysteria · Hysteria2 · TUIC · ShadowTLS · AnyTLS · Snell · SSH · Naive · SOCKS · HTTP |
| VPN 端点 | WireGuard · Tailscale · OpenConnect · OpenVPN · IKEv2 · SSTP · MASQUE |
| 传输 | TCP · WebSocket · HTTPUpgrade · gRPC · QUIC |
| 安全 | TLS · REALITY · uTLS 指纹 |

## 下载

从 [GitHub Releases](https://github.com/frank-vpl/Veloce/releases/latest)
获取最新签名 APK。发布通用版以及各架构的单独版本（arm64-v8a、
armeabi-v7a、x86_64 和 x86）。需要 Android 6.0（API 23）或更高版本。

## 从源码构建

要求：JDK 17、Go 1.26、Android SDK platform 37 和 NDK r28c。

```bash
export ANDROID_HOME=/path/to/android-sdk
bash build.sh
```

该脚本会下载 sing-box 内核，使用 gomobile 将其转换为
`app/libs/veloce.aar`，运行 Go 和 Kotlin 测试，并构建 APK。

构建、测试、签名和发布在 GitHub Actions CI 中完成；见
`.github/workflows/android.yml`。内核说明见
[core/README.md](core/README.md)。

## 技术栈

| 层 | 技术 |
| --- | --- |
| 界面 | Kotlin · Jetpack Compose · Material 3 |
| 内核 | Go · sing-box (libbox) · gomobile |
| 网络 | OkHttp · coroutines |
| 构建 | Gradle · GitHub Actions |

## 开发者

**Hossein Pira** — Telegram [@h3dev](https://t.me/h3dev) · GitHub [@frank-vpl](https://github.com/frank-vpl) · h3dev.pira@gmail.com

## 许可证

Veloce 是采用
[GNU General Public License v3.0](LICENSE) 的自由软件。


[文档](docs/README.md)
