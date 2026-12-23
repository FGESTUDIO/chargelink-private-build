<p align="center">
  <img src="docs/assets/chargelink-icon.png" width="108" height="108" alt="ChargeLink 液态玻璃图标" />
  <br /><br />
  <picture>
    <source media="(prefers-color-scheme: dark)" srcset="docs/assets/fgestudio-logo-dark.svg" />
    <source media="(prefers-color-scheme: light)" srcset="docs/assets/fgestudio-logo-light.svg" />
    <img src="docs/assets/fgestudio-logo-light.svg" height="22" alt="FGESTUDIO — FANTASY GENESIS ENTERTAINMENT STUDIO" />
  </picture>
</p>

# 充电互联（ChargeLink）

[English](README.md) · [简体中文](README_CN.md) · **FGESTUDIO 出品**

由 **FGESTUDIO（FANTASY GENESIS ENTERTAINMENT STUDIO）** 打造的开源、可自托管 **Android & iOS 双端互通** 跨设备防过充提醒应用。  
当你的一台手机或平板充到指定百分比（50%–100%）时，ChargeLink 会立刻通知配对组里的**其他设备**（支持安卓↔安卓、苹果↔苹果、**安卓↔苹果双端无缝互通**），提醒你手动拔掉电源防止过充。

> **为什么要做这个 App？**  
> 虽然现在设备大多内置智能充电保护算法，但很多人仍然更习惯自己掌控电量上限、手动断电。ChargeLink 完全运行在**你自己部署的免费 Cloudflare Worker + Firebase（FCM / APNs）** 上，不经过任何第三方中转服务器，也不收集任何隐私数据。

---

## 核心功能

- **Android ↔ iOS 双端无缝互通**：同一个 8 位配对码即可把手机、平板、iPhone、iPad（最多 **5 台设备**）加入同一组，互相显示实时电量、系统标识并互发拔电提醒。
- **彻底防断电后误报**：内置 4 秒插电稳定防抖（过滤关插排时充电头电容闪烁）、硬件放电状态硬判定、断电高优上报不排队与 90 秒 KV 缓存宽限保护。
- **断电自动停止 & 快捷静音**：达标后按设定间隔（1 / 2 / 3 / 5 分钟）重复提醒，拔掉电源后自动同步取消所有设备通知；通知栏支持一键「10 分钟后再提醒」或「本次充电不再提醒」。
- **iOS 原生锁屏自动化（App Intents）**：内置苹果快捷指令动作，在「快捷指令 → 个人自动化」配置 2 条规则后，iPhone / iPad 锁屏充电也能零耗电、零延迟通知安卓设备。
- **极简能量仪表盘 + 液态玻璃（Liquid Glass）UI**：Android（Jetpack Compose Material 3）与 iOS（原生 iOS 26 **`.glassEffect` / `GlassEffectContainer`**，并自动向下兼容 iOS 17–18 的 `.ultraThinMaterial`），带目标阈值刻度的动态能量环、悬浮液态玻璃导航栏，自适应深色 / 浅色主题。
- **真正面向自托管与免费额度的底层架构**：
  - 支持在 App 内直接填写并测试你的 Cloudflare Worker 地址。
  - 支持可选 `SERVER_ACCESS_KEY` 访问口令，防止陌生人白嫖你的免费 KV 配额。
  - 智能省写策略减少约 80% 无效 KV 写入，稳稳跑在 Cloudflare 免费层内。
- **中英双语自动切换**：随系统语言自动显示简体中文或英文。

---

## 工作原理

```text
+-------------------+      HTTPS (JSON)       +---------------------------+
| 正在充电的设备 A   | ----------------------> |  你的 Cloudflare Worker    |
| Android 前台监测  |  /v1/devices/update     |  + CHARGE_ROOMS KV        |
| 或 iOS 快捷指令   |  /v1/alerts             |  （协议 v3 · 免费层）      |
+-------------------+  /v1/shortcuts/battery  +-------------+-------------+
                                                            |
                                                            | FCM HTTP v1 (Android + iOS APNs)
                                                            v
                                              +---------------------------+
                                              |   你的 Firebase 项目       |
                                              |   (FCM + 苹果 APNs)        |
                                              +-------------+-------------+
                                                            |
                                                            v
                                              +---------------------------+
                                              | 同组其他设备 B / C / D / E |
                                              | Android & iOS 锁屏提醒    |
                                              +---------------------------+
```

---

## 快速开始（部署你自己的双端版本）

本开源仓库**不包含作者的 Cloudflare 域名或 Firebase 凭证**，全部由你用自己的免费账号部署。

[![Deploy to Cloudflare](https://deploy.workers.cloudflare.com/button)](https://deploy.workers.cloudflare.com/?url=https://github.com/FGESTUDIO/chargelink-private-build/tree/main/backend)

- **中文零基础保姆级教程**：[docs/SELF_HOSTING_CN.md](docs/SELF_HOSTING_CN.md)
- **离线密钥提取 & 手机扫码配置助手**：[docs/tools/firebase-key-helper.html](docs/tools/firebase-key-helper.html)（纯本地运行，拖入 Firebase JSON 一键复制 + 生成扫码二维码）
- **English Self-Hosting Guide**：[docs/SELF_HOSTING.md](docs/SELF_HOSTING.md)

### 零代码懒人 4 步（一键部署 + 3 秒扫码配对）
1. **Firebase（免费）**：用 Google 账号新建项目，下载 `google-services.json`（安卓）和一份服务账号私钥 JSON；拖进本地离线小工具自动拆出 3 个字段。
2. **Cloudflare 一键部署（免费）**：点上方 **Deploy to Cloudflare** 按钮，自动创建 `CHARGE_ROOMS` KV 并部署 Worker，粘贴密钥拿到 `https://xxx.workers.dev`。
3. **GitHub 免费云打包（免 Base64）**：Fork 本仓库 → Secrets 新建 **`GOOGLE_SERVICES_JSON`** 直接粘贴全文 → 点 **Actions → Build ChargeLink APK → Run workflow** 下载专属安装包（iOS 同理填 `GOOGLE_SERVICE_INFO_PLIST` 跑 `Build ChargeLink iOS`）。
4. **扫码 3 秒克隆配置并配对**：手机 A 扫电脑小工具二维码 3 秒填好服务器并建组，手机 B（安卓或 iPhone）扫手机 A 二维码 **3 秒自动填好服务器 + 口令 + 完成配对**！

---

## 重要说明

- **关于手动断电**：普通 Android 应用没有权限直接切断手机硬件供电，本应用通过及时提醒你手动拔电来保护电池；若需要全自动断电，可配合智能插座使用。
- **关于常驻通知**：Android 系统要求可靠的后台充电监测必须运行在前台服务中，因此开启监测时通知栏会保留一条低优先级状态通知，属正常系统机制。

---

## 开源协议与第三方许可

本项目由 **FGESTUDIO（FANTASY GENESIS ENTERTAINMENT STUDIO）** 基于 **[MIT License](LICENSE)** 开源：

- **允许事项**：允许免费个人自用、自托管部署、二次修改开发、自由分发及商业使用。
- **唯一要求**：在分发副本或重要衍生作品中保留原版权声明（`FGESTUDIO`）与 MIT 许可文本；软件按“现状”提供，不附带担保责任。
- **第三方开源组件**：Android 端使用 AndroidX Jetpack Compose、Kotlin Coroutines、Firebase Android SDK（均为 **Apache-2.0**），iOS 端使用 Firebase iOS SDK（**Apache-2.0**），Cloudflare Worker 运行时零第三方依赖。完整协议全文与依赖清单请查阅 **[THIRD_PARTY_NOTICES.md](THIRD_PARTY_NOTICES.md)**（App 内「设置 → 关于 → 开源协议与许可」亦可直接查看）。
