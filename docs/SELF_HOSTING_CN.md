# ChargeLink（充电互联）自托管保姆级教程

> **给新手的一句话说明**：你不需要买服务器、也不需要懂编程，全程使用 **Firebase 免费版 + Cloudflare 免费版**，照着下面 3 步做，约 **5–10 分钟**就能拥有只属于你自己的跨设备防过充提醒通道（无需本地装 Android Studio / Xcode）。

| 步骤 | 要做什么 | 完成后拿到什么 | 预计耗时 |
| :--- | :--- | :--- | :--- |
| **第 1 步** | 新建免费 Firebase 项目 | 推送配置文件 + 3 行推送密钥 | 约 3 分钟 |
| **第 2 步** | 运行 `cd backend && npm run setup` 部署免费 Cloudflare 中转 | 一个 `https://xxx.workers.dev` 网址 | 约 2 分钟 |
| **第 3 步** | 打开 App 粘贴网址测通，再用 8 位配对码连两台设备 | 插电达标提醒，拔电立刻停止 | 约 1 分钟 |

---

## 准备工作

1. 一个免费的 **[Firebase](https://console.firebase.google.com/)** 账号（Google 账号即可）—— 用于高可靠锁屏推送（FCM）。
2. 一个免费的 **[Cloudflare](https://dash.cloudflare.com/)** 账号 —— 用于部署后端 Worker 与 KV 存储（免费层完全够用）。
3. 一个免费的 **[GitHub](https://github.com/)** 账号 —— 用于在线免费云编译 APK（也可以选择本地 Gradle 编译）。

> **安全提醒**：切勿把 `google-services.json` 或 Firebase 服务账号私钥提交到公开的 GitHub 仓库中！请务必只把它们存放在 Cloudflare Secrets 和 GitHub Actions Secrets 里。

---

## 第一步：配置 Firebase（推送通道）

1. 打开 [Firebase 控制台](https://console.firebase.google.com/)，点击 **添加项目**（例如命名为 `my-chargelink`，无需开启 Google Analytics）。
2. 在项目主页点击 **添加应用 → Android**：
   - **Android 软件包名称** 填写：`my.fgestudio.chargelink`（必须与 `app/build.gradle` 中的 `applicationId` 一致）。
   - 点击 **注册应用**，然后下载 **`google-services.json`** 保存到电脑。
3. 点击左上角齿轮 **项目设置 → Cloud Messaging**，确认 **Firebase Cloud Messaging API (V1)** 已处于启用状态（新项目默认已启用）。
4. 切换到 **服务账号** 标签页 → 点击 **生成新的私钥** → 下载服务账号 JSON 文件。
5. 用记事本打开这个 JSON 文件，记下以下三个字段（第二步填入 Cloudflare 后即可删除该 JSON 文件）：
   - `project_id`
   - `client_email`
   - `private_key`（以 `-----BEGIN PRIVATE KEY-----` 开头的一整段文本）

---

## 第二步：部署你自己的 Cloudflare Worker

确认电脑已安装 [Node.js 20+](https://nodejs.org/)。

> **最省事方式（交互式向导）：** 直接运行 `cd backend && npm install && npm run setup`，脚本会一步步带你完成 Cloudflare 登录、Worker 部署、自动读取 Firebase 服务账号 JSON 上传密钥以及设置访问口令！  
> 也可以按下面手动命令逐步执行：

```bash
cd backend
npm install
npx wrangler login
```

浏览器会弹出 Cloudflare 授权页，点击允许登录。

### 2.1 创建 KV 命名空间并部署

```bash
npx wrangler kv namespace create CHARGE_ROOMS
```

执行后，Wrangler 会输出一段包含 `"id"` 的配置。你可以：
- 把这个 `"id"` 临时填入本地 `backend/wrangler.jsonc` 的 `kv_namespaces` 中（注意：如果你的仓库是公开的，不要把这个个人 ID 提交到 Git），然后执行：

```bash
npx wrangler deploy
```

部署成功后，终端会显示你的专属 Worker 地址，例如：
```text
https://charge-link-api.<你的子域名>.workers.dev
```

### 2.2 写入 Firebase 推送密钥（Secret）

依次执行以下 3 条命令，按提示粘贴第一步中对应的字段值：

```bash
npx wrangler secret put FIREBASE_PROJECT_ID
npx wrangler secret put FIREBASE_CLIENT_EMAIL
npx wrangler secret put FIREBASE_PRIVATE_KEY
```

### 2.3 （强烈推荐）设置私人访问口令

为了防止陌生人扫描到你的 Worker 域名后随意建房、消耗你的免费 KV 每日写入额度，强烈建议设置一个私人访问口令：

```bash
npx wrangler secret put SERVER_ACCESS_KEY
```

随便设置一个你自己记得住的密码即可，稍后在 App 里填一次就能永久使用。

### 2.4 验证后端是否就绪

在浏览器访问：
```text
https://charge-link-api.<你的子域名>.workers.dev/health
```

如果返回类似以下内容，说明后端部署成功：
```json
{
  "ok": true,
  "service": "charge-link-api",
  "protocolVersion": 3,
  "firebaseConfigured": true,
  "accessKeyRequired": true
}
```

---

## 第三步：编译属于你的 Android APK

由于 Firebase 推送机制要求客户端内置与你后端一致的 `google-services.json`，你需要用自己的配置文件编译一次 APK。

### 方案 A：GitHub Actions 免装环境云编译（最推荐）

不需要下载 Android Studio，全程在浏览器完成！

1. 点击本仓库右上角的 **Fork**，复制到你自己的 GitHub 账号下。
2. 将第一步下载的 `google-services.json` 转为一行 Base64 编码：
   - **Windows PowerShell**：
     ```powershell
     [Convert]::ToBase64String([IO.File]::ReadAllBytes("google-services.json")) | Set-Clipboard
     ```
     *(执行后会自动复制到剪贴板)*
   - **macOS**：
     ```bash
     base64 -i google-services.json | tr -d '\n' | pbcopy
     ```
   - **Linux**：
     ```bash
     base64 -w 0 google-services.json
     ```
3. 打开你 Fork 的仓库 → **Settings → Secrets and variables → Actions**：
   - 在 **Secrets** 中点击 **New repository secret**：
     - Name：`GOOGLE_SERVICES_JSON_B64`
     - Secret：粘贴刚才生成的 Base64 字符串
   - *（可选）* 在 **Variables** 中新增：
     - Name：`CHARGELINK_BACKEND_URL`
     - Value：`https://charge-link-api.<你的子域名>.workers.dev`（填写后安装包会自动预填你的服务器地址，之后仍可在 App 内修改）
   - *（可选：如需正式签名版 Release APK）* 额外添加 Secrets：`KEYSTORE_B64`、`KEYSTORE_PASSWORD`、`KEY_ALIAS`、`KEY_PASSWORD`。
4. 切换到仓库顶部的 **Actions** 标签页 → 左侧选择 **Build ChargeLink APK** → 点击右侧 **Run workflow**。
5. 等待约 3 分钟构建完成后，点进这次运行记录，在底部 **Artifacts** 下载 **`ChargeLink-debug-apk`**（或签名版 APK），解压后直接安装到手机和平板即可！

### 方案 B：本地使用 Gradle 编译

1. 将你的 `google-services.json` 放入 `app/google-services.json`（已被 `.gitignore` 忽略）。
2. 在项目根目录执行：
   ```bash
   ./gradlew assembleDebug
   ```
   如需把服务器地址直接编译进默认配置，可加上参数：
   ```bash
   ./gradlew assembleDebug -PCHARGELINK_BACKEND_URL=https://charge-link-api.<你的子域名>.workers.dev
   ```
3. 安装生成的 `app/build/outputs/apk/debug/app-debug.apk`。

---

## 第四步：在 App 内配置与多设备配对

1. 在所有需要互联的 Android 设备上安装同一个 APK（每组最多支持 **5 台设备**），首次打开时允许通知权限。
2. 在首页点击 **配置服务器地址**（或进入 **设置 → 自托管服务器**）：
   - 填入你的 Cloudflare Worker HTTPS 地址；
   - 如果设置了 `SERVER_ACCESS_KEY`，一并填入访问口令；
   - 点击 **测试服务器连接**，确认显示 **连接成功 · 协议版本 v3** 且无 Firebase 缺失警告后点击 **保存**。
3. 在 **设置 → 本机信息** 为每台设备起一个容易区分的名称（例如「主力手机」「床头平板」）并选择设备图标。
4. 进入 **设备** 页：
   - 第一台设备点击 **在这台设备创建配对组**，会生成 8 位配对码（10 分钟内有效）。
   - 第二台设备输入或粘贴配对码，点击 **使用配对码加入**。
   - **想添加第 3～5 台设备？** 配对完成后，在任意已配对设备点击 **添加更多设备（生成邀请码）** 即可生成新的一次性 10 分钟邀请码。
5. 点击 **测试提醒**，确认另一台设备能立刻收到弹窗通知！

---

## 第五步：各品牌手机后台保活设置

为了保证锁屏充电时系统不杀后台进程，请进入 App 的 **设置 → 后台保活与通知诊断**：

1. 点击 **电池优化设置**，将「充电互联」设为 **不受限制 / 不优化**。
2. **荣耀 / 华为 / 小米 / Redmi / OPPO / vivo / 一加** 用户：点击 **打开应用启动管理**，关闭自动管理，打开 **允许自启动、允许后台活动**。
3. 请勿在系统设置里手动「强行停止」本应用；若误点强行停止，重新打开一次 App 即可自动恢复监测。

---

## 第六步：添加苹果（iPhone / iPad）实现双端互通

iOS 版（`ios/`）与 Android 版共用同一个 Cloudflare Worker 和 8 位配对码。

### 6.1 配置 Firebase iOS 与 APNs 推送
1. 确定你的 Bundle ID（默认 `my.fgestudio.chargelink`；使用自己的苹果开发者账号签名时，请把 `ios/project.yml` 中的 `PRODUCT_BUNDLE_IDENTIFIER` 改为你自己的唯一包名，并在 Firebase 中填写一致的值）。
2. 在第一步的**同一个 Firebase 项目**中点击 **添加应用 → Apple (iOS)**，填入该 Bundle ID，下载 **`GoogleService-Info.plist`**。
3. 如需让 iPhone / iPad 在锁屏时接收安卓发来的弹窗推送，请在 **Firebase 项目设置 → Cloud Messaging → Apple 应用配置** 中上传你的 Apple Developer **APNs 密钥（`.p8`）**。
   > **关于免费 Apple ID 与付费开发者账号的区别**：苹果只向付费 Apple Developer 账号开放 APNs 推送密钥（`.p8`）和推送权限。如果使用免费 Apple ID（通过 AltStore / SideStore / Xcode 免费签名侧载），依然可以使用界面查看电量并通过「快捷指令自动化」实现 **iPhone 充电提醒安卓**，但 iOS 端实时接收锁屏推送需要付费开发者账号的 APNs 证书。

### 6.2 通过 GitHub Actions 云编译 iOS 安装包（无需 Mac）
1. 将 `GoogleService-Info.plist` 转为单行 Base64 字符串，保存到你 Fork 仓库的 Secrets，名称填 `GOOGLE_SERVICE_INFO_PLIST_B64`。
2. 打开 **Actions → Build ChargeLink iOS → Run workflow**，等待 macOS 云端跑完测试并生成 **`ChargeLink-iOS-unsigned-ipa`**。
3. 下载后通过 Xcode、AltStore、SideStore 或自己的苹果开发者证书签名安装。（如果本地有 Mac，请**先**把 `GoogleService-Info.plist` 放到 `ios/ChargeLink/` 目录下，再执行 `cd ios && xcodegen generate && open ChargeLink.xcodeproj`，这样 XcodeGen 才会把它打包进去。）

### 6.3 开启 iOS 锁屏零耗电自动提醒（苹果快捷指令）
由于苹果系统会在锁屏后冻结普通 App 的后台电量监听，在 iPhone / iPad 系统自带的 **「快捷指令」** App 中花 1 分钟配置 2 条自动化即可彻底解决：
1. **达到电量自动提醒**：打开「快捷指令」→ **自动化** → `+` → **电池电量** → 选择「高于 90%」（按你的目标值）→ 选择 **「立即运行」** → 添加操作：**充电互联 → Sync ChargeLink Battery**。
2. **拔电自动取消提醒**：再建一条自动化 → **充电器** → 选择「已断开连接」→ 选择 **「立即运行」** → 添加操作：**充电互联 → Notify ChargeLink Unplugged**。

---

## 常见问题排查

| 现象 | 原因与解决方法 |
| :--- | :--- |
| 测试连接提示「该 Worker 尚未配置 Firebase 推送密钥」 | 回到 `backend/` 目录重新执行 `wrangler secret put` 写入 3 个 Firebase 密钥。 |
| 创建或加入配对提示「需要访问口令」 | 你在 Worker 设置了 `SERVER_ACCESS_KEY`，请在 App 的服务器配置弹窗中填写一致的口令。 |
| 设备卡片显示「推送未注册」 | 检查安装包是否用你自己的 Firebase 配置编译（Android 需 `google-services.json`，iOS 需 `GoogleService-Info.plist` 与 APNs `.p8`），并重新打开一次 App。 |
| 锁屏很久后提醒延迟 | 安卓请完成第五步的电池优化白名单与自启动设置；iOS 请完成 6.3 的两条苹果快捷指令自动化。 |
| 暂时走不开，想让提醒先安静一会 | 直接下拉通知栏，点击提醒通知下方的 **「10 分钟后再提醒」** 或 **「本次充电不再提醒」**（下次重新插电会自动恢复）。 |
