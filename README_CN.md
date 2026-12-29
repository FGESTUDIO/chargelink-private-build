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

## 核心功能（`v3.2.0`）

- **Android ↔ iOS 双端全链路互通**：同一个 8 位配对码（支持实时 `mm:ss` 倒计时与过期一键刷新）即可把手机、平板、iPhone、iPad（最多 **5 台设备**）加入同一组。开源公开版 **无需配置 Firebase 即可通过直连通道开箱使用**，也可按需接入 Firebase FCM / APNs 秒级推送。
- **实时充电曲线、充电功率（W）、预计达标耗时（ETA）与电池温度遥测**：
  - Android & iOS 双端首页内置原生 Canvas **实时充电曲线** 走势图，同时展示实时充电瓦数（`≥ 18W` 自动高亮「快充」徽章）、EWMA 平滑估算距离目标电量的剩余分钟数，以及实时电池温度（`°C`）。
  - 实时同步至 Android / iOS 互联设备卡片、**Android 零耗电桌面微件（4×2）**、**Material You 主题单色图标** 与 **Android 原生下拉控制中心磁贴（Quick Settings Tile）**。
- **跨设备电池过热保护 + 夜间免打扰独立静音通道**：
  - 独立电池高温守护（`40°C–46°C`，默认 `42°C`），充电异常发热时本机与同组设备双端即时告警（始终穿透免打扰），拔电后自动撤销通知。
  - 可选 **夜间免打扰柔音时段**（Android 端启用独立静音通知通道 `charge_alerts_quiet_v1`，iOS 端同步静音），睡眠时段保留横幅提醒、不响铃；内置通话中防打扰、闹钟音量归零与完全静音免打扰健康诊断。
- **智能插座 / Home Assistant 签名 Webhook（真·自动断电 + App 内一键联调）**：
  - 可直接在 Android App 的 **「一键部署 Worker」** 弹窗或 Cloudflare Secrets 中配置 `ALERT_WEBHOOK_URL` 与 `ALERT_WEBHOOK_SECRET`（HMAC-SHA256 签名头），并可在 Android & iOS 设置页 **一键测试 Webhook 连通性与延迟**——**即使配对组里只有 1 台设备也能自动触发智能插座断电**。
- **双端本地充电保护洞察 & 4 步端到端自检**：
  - Android & iOS 均内置 100% 仅保存在设备本地的最近 30 次充电日志（零云端上传），统计**安全拔电连胜、平均耗时、峰值温度与峰值功率**；设置页内置 **4 步端到端提醒自检** 与自动脱敏的 **本地诊断事件日志**（支持一键复制）。
- **国产系统防冻结 & 自适应 Doze 唤醒守护**：
  - 充电期专用 CPU/Wi-Fi 保活锁（拔电即释放，待机零耗电）、Doze 退出即时重连、动态自适应 `AlarmClock` + `WorkManager` 双重唤醒守护（临近阈值加密探测）、告警指数退避重试、荣耀/华为涓流伪断电免疫、4 秒插电防抖、断电自动撤销通知，以及 App 内高亮达标横幅（支持一键「静音本次」）。
- **光学液态玻璃（Liquid Glass）视觉与交互**：
  - Android 端搭载 `chrisbanes/haze` 实时模糊 + Android 13+ AGSL 光学折射、可拖拽悬浮玻璃底栏与 60 刻度表圈能量环；iOS 端采用原生 iOS 26 **`.glassEffect` / `GlassEffectContainer`**（兼容 iOS 17–18）+ 原生 `AppIntents` 快捷指令（支持一键打开「快捷指令」并显示最近触发状态）。
- **App 内一键部署 Worker & 3 秒扫码克隆配置**：
  - 支持直接在 Android App 内一键部署/无缝升级 Worker v4.1（自动校验 KV 绑定完整性），3 秒扫码自动填好服务器地址、口令并加入配对组（切换服务器前弹出二次确认），智能省写策略大幅减少免费层 KV 消耗。

---

## 工作原理

```text
+-------------------+      HTTPS (JSON)       +---------------------------+
| 正在充电的设备 A   | ----------------------> |  你的 Cloudflare Worker    |
| Android (FGS/磁贴)|  /v1/devices/update     |  + CHARGE_ROOMS KV        |
| 或 iOS 快捷指令   |  /v1/alerts             |  （协议 v4 · 免费层）      |
+-------------------+  /v1/shortcuts/battery  +------+-------------+------+
                                                     |             |
                              FCM 推送 / 直连轮询     |             | 签名 HTTPS Webhook
                                                     v             v
                                       +-------------------+  +---------------------------+
                                       | 同组其他设备 B–E  |  | Home Assistant / 智能插座 |
                                       | Android & iOS     |  | 达标 / 过热自动物理断电   |
                                       +-------------------+  +---------------------------+
```

---

## 快速开始（部署你自己的双端版本）

本开源仓库**不包含作者的 Cloudflare 域名或 Firebase 凭证**，全部由你用自己的免费账号部署。

[![Deploy to Cloudflare](https://deploy.workers.cloudflare.com/button)](https://deploy.workers.cloudflare.com/?url=https://github.com/FGESTUDIO/chargelink-private-build/tree/main/backend)

- **中文零基础保姆级教程**：[docs/SELF_HOSTING_CN.md](docs/SELF_HOSTING_CN.md)
- **离线密钥提取 & 手机扫码配置助手**：[docs/tools/firebase-key-helper.html](docs/tools/firebase-key-helper.html)（纯本地运行，拖入 Firebase JSON 一键复制 + 生成扫码二维码）
- **English Self-Hosting Guide**：[docs/SELF_HOSTING.md](docs/SELF_HOSTING.md)

### 最快上手（直连免 Firebase 模式 · 1 分钟可用）
1. **一键部署 Cloudflare Worker（免费）**：直接打开安卓 App 里的 **「一键部署 Worker」**，或点击上方 **Deploy to Cloudflare** 按钮即可自动建好 KV 并上线。
2. **3 秒扫码配对**：设备 A 创建配对组后点 **「分享配置与配对二维码」**，设备 B（安卓或 iPhone）扫一扫即可自动填好服务器、口令并完成配对。
3. **可选接入 Firebase 推送**：如需秒级 FCM/APNs 后台推送，再按教程填入 Firebase 密钥并在 GitHub Actions 免费云打包即可。

### 进阶玩法：接入智能插座 / Home Assistant 自动断电（Webhook）
想在手机充到 85% 或电池过热时自动关掉智能插座？
1. 在你的 Cloudflare Worker 环境变量（Secrets）中添加：
   - `ALERT_WEBHOOK_URL`：你的公网 HTTPS 回调地址（如 Home Assistant 的 `https://ha.你的域名/api/webhook/chargelink_cutoff`、n8n 等）。
   - `ALERT_WEBHOOK_SECRET`（可选，强烈推荐）：任意随机密钥，请求头会自动附带 `X-ChargeLink-Timestamp`（Unix 秒）与 `X-ChargeLink-Signature: sha256=<hex>`（签名原文为 `${timestamp}.${rawBody}`）。
2. 每次触发 `charge_threshold`（达标）、`charge_overheat`（过热）、`charge_stopped`（拔电）或 `charge_test`（测试）时，Worker 都会在 4 秒超时内非阻塞推送包含顶层 `event`、`deviceId`、`deviceName`、`batteryLevel`、`threshold`、`charging`、`temperatureC`、`powerWatts`、`sessionId` 与秒级 `timestamp` 的 JSON；在 Home Assistant 中新建 Webhook 自动化（判断 `trigger.json.event in ['charge_threshold', 'charge_overheat']`）即可实现**达标或过热自动断开插座电源**。

---

## 重要说明

- **关于手动断电与自动断电**：普通手机 App 无法直接切断硬件充电电路；ChargeLink 既可以提醒其他设备让你手动拔电，也支持通过 Worker 的 **签名 Webhook** 联动 Home Assistant / 智能插座实现全自动断电。
- **关于常驻通知**：Android 系统要求可靠的后台充电监测必须运行在前台服务中，因此开启监测时通知栏会保留一条低优先级状态通知，属正常系统机制。

---

## 开源协议与第三方许可

本项目由 **FGESTUDIO（FANTASY GENESIS ENTERTAINMENT STUDIO）** 基于 **[MIT License](LICENSE)** 开源：

- **允许事项**：允许免费个人自用、自托管部署、二次修改开发、自由分发及商业使用。
- **唯一要求**：在分发副本或重要衍生作品中保留原版权声明（`FGESTUDIO`）与 MIT 许可文本；软件按“现状”提供，不附带担保责任。
- **第三方开源组件**：Android 端使用 AndroidX Jetpack Compose、Kotlin Coroutines、Firebase Android SDK（均为 **Apache-2.0**），iOS 端使用 Firebase iOS SDK（**Apache-2.0**），Cloudflare Worker 运行时零第三方依赖。完整协议全文与依赖清单请查阅 **[THIRD_PARTY_NOTICES.md](THIRD_PARTY_NOTICES.md)**（App 内「设置 → 关于 → 开源协议与许可」亦可直接查看）。
