<div align="center">

[English](README.md) · [فارسی](README.fa.md) · [中文](README.zh.md) · [Русский](README.ru.md)

</div>

<div align="center">

<img src="docs/veloce.svg" width="112" alt="Veloce 标志" />

# Veloce

**快速、现代的 Android VPN 客户端，内置 Hiddify (x-ray, sing-box)、Aether (WARP)、Psiphon 和 Tor 内核。**

[![最新版本](https://img.shields.io/github/v/release/frank-vpl/Veloce?style=for-the-badge&label=Latest%20release&color=6d5df6)](https://github.com/frank-vpl/Veloce/releases/latest)
[![下载量](https://img.shields.io/github/downloads/frank-vpl/Veloce/total?style=for-the-badge&label=Downloads&color=00b894)](https://github.com/frank-vpl/Veloce/releases)
[![Android](https://img.shields.io/badge/Android-6.0%2B-3ddc84?style=for-the-badge&logo=android&logoColor=white)](https://github.com/frank-vpl/Veloce/releases/latest)
[![许可证](https://img.shields.io/badge/License-GPL--3.0-blue?style=for-the-badge)](LICENSE)

[下载](https://github.com/frank-vpl/Veloce/releases/latest) · [功能](#功能) · [协议](#协议) · [从源码构建](#从源码构建) · [开发者](#开发者) · [English](README.md)

</div>

---

## 介绍

Veloce 是一款原生 Android VPN 客户端，使用 Kotlin 和 Jetpack Compose
构建，[Hiddify (x-ray, sing-box)](https://github.com/hiddify/hiddify-core) v6.2.1 内核直接
内置在应用中，并附带用于 Cloudflare WARP 配置的
[Aether](https://github.com/CluvexStudio/Aether) 内核 **v2.5.0**。
还附带 Psiphon 内核和用于 Tor 配置的 Tor 内核 **0.4.9.18**。无需单独安装任何内核；安装 APK 即可连接。

它可以导入订阅和分享链接，通过代理测量真实延迟，并以智能路由引导
流量，包括与 Hiddify (x-ray, sing-box) 相同的区域路由（伊朗、中国、俄罗斯、阿富汗、印度尼西亚、土耳其、巴西和其他），内置 geoip 和 geosite 规则集。

## 功能

- **内置 Hiddify (x-ray, sing-box) 内核 v6.2.1 和 Aether 内核 v2.5.0** — 两个内核都以原生库形式包含在 APK 中，构建时下载并校验 SHA-256
- **Aether WARP 配置** — 添加服务器 → Aether：无需服务器或配置文件即可通过 Cloudflare WARP 连接；内置 [Aether](https://github.com/CluvexStudio/Aether) 内核 v2.5.0（AGPL-3.0）会注册免费身份并扫描网关（MASQUE / WireGuard / Gool / Gool classic / MASQUE-in-MASQUE），可随时通过服务器行上的铅笔图标编辑。32 位 x86 无上游 Aether 二进制文件，因此不支持
- **WireGuard、OpenConnect、OpenVPN、IKEv2、SSTP、MASQUE 和 Tailscale 配置** — 添加服务器 → VPN：完整表单（WireGuard 密钥/地址/允许的 IP/保活；服务器、类型/传输、用户名/密码、认证组、标识、预共享密钥、CA/客户端证书、OpenVPN TLS 密钥；SSTP 主机头/EAP 标识/认证方法/MPPE；自定义 MASQUE CONNECT-IP 的 HTTP 版本、路径和隧道地址——你自己的 MASQUE 服务器，与 Aether WARP 分开；Tailscale 认证密钥、控制 URL、主机名、出口节点和路由选项，节点身份保存在设备上），作为端点在 Hiddify (x-ray, sing-box) 核心内运行，支持所有 ABI，可通过服务器行上的铅笔图标编辑，并可在编辑界面确认后删除；`.ovpn`（没有保存凭据的 `auth-user-pass` 配置会在连接时询问用户名和密码）、strongSwan `.sswan`、Apple `.mobileconfig` 和 AnyConnect XML 配置文件可从文件/文本选项卡导入
- **本地订阅** — 没有 URL 的命名分组：通过**服务器 → 来源 → 新建订阅 → 本地**创建（或选**外部链接**添加订阅 URL，会打开预选 URL 类型的添加服务器窗口），然后逐个或以列表形式向其中添加配置（粘贴、文件、QR、手动、Aether、VPN、Psiphon、Tor）；每次本地导入都会询问配置属于哪个本地订阅；打开**服务器**时会定位到所选配置所属的订阅（可随时切换标签），重名的服务器会按原名显示，不添加任何编号
- ✏️ **所有协议均可手动添加和铅笔编辑** — WireGuard、OpenConnect、OpenVPN、IKEv2、SSTP、MASQUE、Tailscale、AmneziaWG、WARP、Tunnel 端点和所有代理协议（SSH、Juicity、Mieru、ShadowQUIC、Sudoku、TrustTunnel、DNSTT、MasterDNS、Soar、GooseRelay、Call、Bond、MASQUE (WARP)、旧版 WireGuard 和 Xray）逐字段填写，支持 Xray 传输（XHTTP、XDRIVE、mKCP、raw）、FinalMask、RMUX 多路复用和 VLESS Encryption；每个服务器（包括 VLESS）都可原地编辑，并可在其编辑界面确认后删除
- 🌀 **Psiphon 与代理链** — 免费 Psiphon 单独使用，或将任意服务器（VLESS、VMess、Trojan、Shadowsocks、Hysteria2、TUIC、WireGuard 等）或 Aether 串联在 Psiphon 之前/之后，保存为 Psiphon 配置（连接时从不询问）；出口国家可从本地化下拉框中选择
- 🌗 **深色 / 浅色主题** — 设置 → 外观，全应用生效并记住选择
- 🧅 **Tor 配置与链** — 添加服务器 → Tor：免费 Tor 单独使用（捆绑 Tor 0.4.9.18 二进制；32 位 x86 不支持），或串联为 Tor → 服务器、服务器 → Tor、Aether (WARP) → Tor，保存为 Tor 配置；可选出口国家和网桥行——通过捆绑的 lyrebird 支持 obfs4、WebTunnel 和 Snowflake 网桥。网桥是可选的——如果你的网络过滤 Tor，Tor 表单可以自动获取网桥（网桥类型 obfs4/WebTunnel/Snowflake/meek-azure/vanilla 加 IPv6 复选框，与 bridges.torproject.org/options 一致；如果 BridgeDB 要求验证码，Veloce 不会绕过它，而是改用 Tor 的公开默认网桥，或请你在浏览器中完成验证码后粘贴），也可以从 Tor 项目的 Telegram 机器人 [@GetBridgesBot](https://t.me/GetBridgesBot)（或 Tor 表单中的 **在 Telegram 打开 @GetBridgesBot** 按钮） 获取免费网桥行，并粘贴到 Tor 配置中
- **VPN / 代理服务模式** — 设置 → 服务模式：VPN（默认，Android VpnService 隧道）或代理（无隧道；本地 SOCKS5/HTTP 混合入站监听你的自定义端口，其他应用手动指向它），选择和端口会被记住
- **自定义路由规则** — 路由 → 自定义路由规则：按域名后缀/关键词、IP/CIDR、端口或范围、Android 包名和进程名（如支持）自定规则，分别路由到代理、直连或阻止，可排序（第一个匹配生效）并启用/禁用，在区域路由之前应用
- **LAN / Wi-Fi 共享** — 路由 → LAN 共享：将代理共享给其他设备，可选混合 SOCKS5+HTTP、仅 SOCKS5 或仅 HTTP，自定义端口，绑定所有接口或仅 LAN 地址，可选用户名/密码认证，显示 LAN IP 并提供二维码配置其他设备；用共享开关启停（连接时运行）
- **Clash YAML 导入** — 在文本或文件选项卡粘贴或打开 Clash/Clash.Meta 配置，其 `proxies` 条目会自动转换（常见代理类型及其 TLS/传输选项）；Clash 专属规则、代理组和提供者不会导入——请改用 Veloce 自定义路由规则和订阅；需要精确保留选项时请用原生 sing-box JSON
- **一个文件选项卡搞定一切** — WireGuard/AmneziaWG `.conf`、OpenVPN `.ovpn`、`.txt`、`.json`、Clash `.yaml`/`.yml`、Base64、分享链接、SIP008 和 VPN 配置文件都会按内容自动识别
- **订阅和分享链接** — 通过 URL 或链接导入配置
- **主页出口位置** — 连接时，所选服务器卡片显示出口旗帜和城市/国家，通过隧道从 ipwho.is 查询，失败时回退到 freeipapi.com；找到后会在整个连接期间保持不变——切换标签页或应用不会重新查询，断开连接或切换服务器时会清除
- **真实延迟测试** — 默认与 Hiddify 相同的统一延迟：请求通过每个服务器在同一连接上运行两次，只报告第二次（设置中可切换 Cold 模式及 URL/TCP/ICMP 测试）（WireGuard、OpenConnect、OpenVPN、IKEv2、SSTP、MASQUE、Tailscale 和 Tor 配置在任何模式下都没有 Ping/测试；Psiphon 始终使用 URL 测试）；批量测试按所选数量同时并行测试服务器（Settings → Real Delay → “Servers tested at once”，1–32，默认 32；每个完成的测试会立即把位置让给队列中的下一台服务器），快速服务器不会被慢速服务器拖住，结果一到就显示；主页会在电源按钮下显示已连接配置的延迟，点按即可重新测试该配置
- **智能路由** — 区域路由（伊朗、中国、俄罗斯、阿富汗、印度尼西亚、土耳其、巴西、其他），直连/代理模式，内置规则集
- **按应用代理** — 选择哪些应用通过隧道
- **不断开切换服务器** — 连接时更换服务器，自动重新连接
- **连接时导入** — 即使已连接，也可以在任意页面导入新服务器
- **现代 Material 3 界面** — 简洁、快速、以深色为主
- **安全存储** — 配置保存在加密保险库中

## 协议

| 类别 | 支持 |
| --- | --- |
| 代理 | VLESS · VMess · Trojan · Shadowsocks · Hysteria · Hysteria2 · TUIC · ShadowTLS · AnyTLS · Snell · SSH · Naive · SOCKS · HTTP · Juicity · Mieru · ShadowQUIC · Sudoku · TrustTunnel · DNSTT · MasterDNS · Soar · GooseRelay · Call · Bond · MASQUE (WARP) · WireGuard (legacy) · Xray |
| VPN 端点 | WireGuard · Tailscale · OpenConnect · OpenVPN · IKEv2 · SSTP · MASQUE · AmneziaWG · WARP · Tunnel |
| Psiphon | Psiphon (free, exit-country select, proxy chaining) |
| Tor | Tor（免费、捆绑 Tor Core 0.4.9.18、出口国家选择、网桥、代理链） |
| 传输 | TCP · WebSocket · HTTPUpgrade · gRPC (custom path) · QUIC · Xray transports: XHTTP · XDRIVE · mKCP · raw · FinalMask · RMUX multiplex · Shadowsocks obfs plugin |
| 安全 | TLS · REALITY · uTLS 指纹 |

## 下载

从 [GitHub Releases](https://github.com/frank-vpl/Veloce/releases/latest)
获取最新签名 APK。发布通用版以及各架构的单独版本（arm64-v8a、
armeabi-v7a、x86_64 和 x86）。需要 Android 6.0（API 23）或更高版本。

## 从源码构建

要求：JDK 17、Android SDK platform 37。

```bash
export ANDROID_HOME=/path/to/android-sdk
bash build.sh
```

该脚本会将 Hiddify (x-ray, sing-box) 内核库下载到
`app/libs/hiddify-core.aar`，并将 Aether 内核二进制文件下载到
`app/src/main/jniLibs/<abi>/libaether.so`（校验 SHA-256，arm64-v8a /
armeabi-v7a / x86_64），运行 Kotlin 测试，并构建 APK。

构建、测试、签名和发布在 GitHub Actions CI 中完成；见
`.github/workflows/android.yml`。

## 技术栈

| 层 | 技术 |
| --- | --- |
| 界面 | Kotlin · Jetpack Compose · Material 3 |
| 内核 | Hiddify (x-ray, sing-box) Core v6.2.1（代理）· Aether Core v2.5.0（Cloudflare WARP）· Psiphon Core v2.0.44 · Tor Core v0.4.9.18 |
| 网络 | OkHttp · coroutines |
| 构建 | Gradle · GitHub Actions |

## 开发者

**Hossein Pira** — Telegram [@h3dev](https://t.me/h3dev) · GitHub [@frank-vpl](https://github.com/frank-vpl) · h3dev.pira@gmail.com

## 许可证

Veloce 是采用
[GNU General Public License v3.0](LICENSE) 的自由软件。


[文档](docs/README.md)
