# 充电互联（ChargeLink）

一款 Android 跨设备充电提醒 App。手机达到自定义电量阈值后，只提醒同一配对组里的其他设备；平板充电时则反向提醒手机。

## 已实现

- 自定义设备名称和 50%–100% 提醒阈值，默认 95%
- 8 位一次性配对码，配对凭证仅保存在设备本地
- 充电状态前台监测，锁屏后继续工作
- 每次充电只提醒一次，拔线后自动重置
- 服务端排除来源设备，不向正在充电的设备发送阈值提醒
- Firebase Cloud Messaging 系统级推送
- Cloudflare Worker + KV 免费层后端
- 设备状态、当前电量和测试提醒

## 目录

- `app/`：Kotlin + Jetpack Compose Android App
- `backend/`：Cloudflare Worker 推送及配对服务
- `SETUP_CN.md`：首次配置与构建步骤

## 重要限制

App 能提醒用户拔掉充电器，但普通 Android App 无权直接切断充电。若要自动断电，需要另外接入支持联网控制的智能插座。

后台监测使用 Android 前台服务，因此启用时会保留一条低优先级“正在监测”通知。这是 Android 对可靠后台运行的系统要求。

## AI 协同开发入口

- ChatGPT / Codex / Work：先读 [`AI_HANDOFF.md`](AI_HANDOFF.md)
- Claude / Claude Code：项目级入口 [`CLAUDE.md`](CLAUDE.md)
- 多 AI 协作规则：[`docs/MULTI_AI_COLLABORATION.md`](docs/MULTI_AI_COLLABORATION.md)
- 当前跨 AI 交接：[`docs/CURRENT_HANDOFF.md`](docs/CURRENT_HANDOFF.md)
- 第三方复用与 License 登记：[`docs/THIRD_PARTY_REUSE.md`](docs/THIRD_PARTY_REUSE.md)

ChatGPT/Codex 与 Claude 并行工作时使用独立任务分支，避免在同一分支同时修改同一任务。

