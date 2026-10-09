# ChargeLink 0.1.6

2026-10-09 · versionCode 7 · baseline main 33c0fb60fe3343e229434a7efab4c507da0f2aff

## 修复

- 移除 20 秒电池轮询；电量/电源广播驱动本机状态变化。通知内容不变时不刷新常驻通知，不向磁盘写定时监测心跳。
- 已配对时才启动监测服务。前台 UI 网络刷新跟随 STARTED 生命周期，进入后台即暂停；重复的推送凭证注册在 6 小时内合并。
- 未达到阈值时使用较慢的恢复检查；接收端近期正常收到推送时跳过云端补偿查询。达到阈值后发送端仍立即提醒，每 60 秒重复。
- 充电状态依据电源连接值判断，避免断电后残留 FULL 状态继续提醒；监听断电和关机广播。关机同步属于尽力发送，系统/网络中断时不能保证送达。
- 断电更新不再被 60 秒限流或旧上报丢弃；更新队列合并到最新状态、请求串行、网络恢复时重新同步，失败作有限重试。
- 每台设备独立保存状态，避免 A/B 同时上报互相覆盖房间对象。旧充电周期有停止记录，客户端拒绝过期、重复和乱序消息。
- 云端提醒采用有短有效期的数据推送，断电与提醒共用合并键。接收端复用来源设备的同一条通知，并在收到停止状态时撤销；云端补偿与推送共用去重规则。
- 测试提醒不修改真实充电状态。暂停监测和解除配对时停止对应提醒。

## 界面

- 首页：本机电量、监测开关、阈值滑块和 80/90/95/100% 快捷选择、互联状态。
- 设备：建立/加入配对、设备电量与同步状态、刷新和测试提醒；解除配对需确认。
- 设置：监测与通知检查、系统权限入口、设备名称和版本说明。
- 支持系统深色主题，宽屏内容居中；后台设置说明从首页移出，普通成功提示自动收起。

## 验证

- Android: `compileDebugKotlin`、`testDebugUnitTest`（10 个场景）、`lintDebug`、`assembleRelease` 通过。
- Lint 无 Error/Fatal，保留 25 条非阻断 Warning、2 条 Hint；包括已有后台权限、旧 API 和 KTX 风格提示。没有宣称通过 Google Play 审核。
- Worker: 语法检查、配对/推送注册 smoke、断电/重复/乱序/重新插电/同时上报/身份校验集成测试、现有绑定继承部署测试通过。
- APK 包名 `my.fgestudio.chargelink`，0.1.6 / 7；签名证书与已交付 0.1.5 一致，APK 无签名密钥或服务账号文件。
- APK SHA-256: `cd712359831c18f746274434349dc8eb9e4163fa1a686dc10f3769883eefa993`。
- 尚未进行用户手机/平板上的真实 FCM、厂商电池管理及长时间锁屏测试。未用旧 APK 反向修改；旧 APK 只用于签名证书比对。

## 部署与限制

代码已通过 PR #6 合并到 main（`eb140d5a6c0eb179a09789401ba235cafc10824b`），GitHub Android/后端检查通过（run `37904166270`）。生产部署 run `37904824136` 在凭证检查阶段报告缺少 `CLOUDFLARE_API_TOKEN`，未执行上传；当前 Worker 仍未返回协议 2，断电取消机制尚未完整上线。需要恢复部署访问后再执行以下步骤。

1. 合并后运行 `Deploy ChargeLink Worker`。脚本读取现有 Worker 绑定元数据，严格继承 KV / 变量 / Secrets，只更新代码；缺失现有绑定时停止，不新建 namespace。
2. 检查 `/health` 返回 `protocolVersion: 2`。旧 Worker 下新版仍兼容配对与基本提醒，但旧 notification 推送不能在后台完整接受取消/去重校验。
3. 两台设备均覆盖安装新 APK，并打开一次。监测开关、阈值、配对凭证保留。
4. 电量达到阈值、关掉充电电源、迅速重新插电、两台设备交换角色以及不同网络下各验证一次。

Workers KV 仍是最终一致存储；停止推送和充电周期校验减少旧状态重复提醒，不宣称网络延迟、离线或系统强停情况下毫秒级零额外通知。收到停止状态前已在网络中传输的提醒仍可能到达。
常驻监测服务保留，以继续响应锁屏后的电源变化；厂商“高耗电应用”提示是否消失需要实机观察。

## 官方实现依据（仅参考，不复制第三方代码）

- Android battery monitoring: https://developer.android.com/training/monitoring-device-state/battery-monitoring
- FCM receive / data messages: https://firebase.google.com/docs/cloud-messaging/android/receive-messages
- FCM TTL: https://firebase.google.com/docs/cloud-messaging/customize-messages/setting-message-lifespan
- Worker binding inheritance: https://developers.cloudflare.com/api/resources/workers/subresources/scripts/methods/update/
