# 充电互联首次配置

当前代码已经包含完整 App 与后端逻辑。跨设备推送需要你自己的 Firebase 项目和 Cloudflare Worker，避免把任何私钥放进 APK。

## 一、Firebase

1. 在 Firebase Console 建立项目，或使用你现有的 Firebase 项目。
2. 添加 Android App，套件名称必须填写：`my.fgestudio.chargelink`。
3. 下载 `google-services.json`，放入 `charge-link/app/google-services.json`。
4. 到 Google Cloud Console 确认 **Firebase Cloud Messaging API (V1)** 已启用。
5. 在 Firebase 项目设置 → 服务账号，建立一个服务账号 JSON 私钥。只取其中的：
   - `project_id`
   - `client_email`
   - `private_key`

私钥只会放入 Cloudflare Secret，不要放进 Android 项目、GitHub 或聊天信息里。Cloudflare 配置完成后，可删除下载到电脑的服务账号 JSON。

## 二、Cloudflare Worker

`backend/wrangler.jsonc` 已配置 Firebase 项目 ID。首次部署时，Wrangler 会自动建立并绑定 `CHARGE_ROOMS` KV。

在 `backend` 目录执行：

```bash
npm install
npm run deploy:check
npx wrangler secret put FIREBASE_CLIENT_EMAIL
npx wrangler secret put FIREBASE_PRIVATE_KEY
npx wrangler deploy
```

输入 `FIREBASE_PRIVATE_KEY` 时，完整粘贴服务账号 JSON 里的私钥内容。部署后先打开：

```text
https://你的-worker.workers.dev/health
```

看到 `{"ok":true,"service":"charge-link-api"}` 代表后端已上线。

## 三、构建 Android APK

把 Worker 地址作为 Gradle 参数传入：

```bash
./gradlew assembleDebug -PCHARGELINK_BACKEND_URL=https://charge-link-api.fgestudio-management.workers.dev
```

APK 会生成在：

```text
app/build/outputs/apk/debug/app-debug.apk
```

## 四、两台设备首次使用

1. 手机和平板都安装同一个 APK，并允许通知。
2. 两台设备分别填写容易辨认的名称，例如“主手机”和“平板”。
3. 第一台点“在这台设备建立配对”。
4. 第二台输入第一台显示的 8 位配对码，配对码 10 分钟内有效。
5. 两台都保持“充电监测”开启，并各自设置阈值。
6. 点“测试提醒”确认另一台设备能收到通知。

## 五、Android / Honor 后台设置

若手机系统有严格的省电管理，请把“充电互联”设为允许后台运行或“不受限制”。不要强制停止 App；若曾强制停止，重新打开一次即可恢复监测。
