# 充电互联（ChargeLink）零基础保姆级配置教程

> **先花 15 秒搞懂：不用买服务器、不用懂编程、不用装任何电脑软件！**  
> 全程只需一个浏览器（Chrome / Edge / Safari 均可），用 **3 个免费账号** 点点鼠标就能搞定，耗时约 **8–10 分钟**，永久免费、不经过任何第三方服务器。

---

## 一、它们分别负责什么？（一看就懂）

| 免费平台 | 生活中好比…… | 只需要准备 |
| :--- | :--- | :--- |
| **[Firebase](https://console.firebase.google.com/)**（谷歌免费） | **快递员**：手机锁屏时把“该拔充电器了”的弹窗送达另一台手机 | 一个普通 Google 账号 |
| **[Cloudflare](https://dash.cloudflare.com/)**（免费） | **你的私人中转信箱**：充电达标就放纸条通知快递员，拔电立刻撕掉停止提醒 | 免费注册一个邮箱账号 |
| **[GitHub](https://github.com/)**（免费） | **免费云端工厂**：把你自己的推送配置自动打包成专属手机安装包（APK） | 免费注册一个账号 |

```text
手机 A 充满到 90%  ──▶  你的 Cloudflare 私人信箱  ──▶  你的 Firebase 快递员  ──▶  手机 B 立刻响铃提醒拔电
手机 A 拔掉电源    ──▶  你的 Cloudflare 私人信箱  ──▶  立刻发取消指令        ──▶  手机 B 通知自动消失
```

> **重要提醒**：不要把下面下载到的 `google-services.json` 或私钥文件直接上传到公开仓库；按照本教程填入**加密环境变量（Secrets）**就绝对安全。

---

## 二、全程零命令 · 4 步照着点就行

### 第 1 步：打开 Firebase 领两份小文件（约 3 分钟）

1. 打开 **[Firebase 控制台](https://console.firebase.google.com/)**，用 Google 账号登录。
2. 点击 **创建项目（Add project）** → 名字随便填（例如 `my-chargelink`）→ 下一步把 **Google Analytics 关掉** → 点击创建，等十几秒点「继续」。
3. **领第 1 份文件（给手机 App 用）**：
   - 在项目首页中间点 **Android 图标**（机器人图标）。
   - **Android 软件包名称（Package name）** 必须原封不动填写：
     ```text
     my.fgestudio.chargelink
     ```
   - 点 **注册应用（Register app）** → 点蓝色的 **下载 `google-services.json`** 保存到桌面 → 后面的步骤一路点「下一步 / 继续前往控制台」。
4. **领第 2 份文件（给中转服务器用）**：
   - 点左上角齿轮 **项目设置（Project settings）** → 顶部切换到 **服务账号（Service accounts）** 标签。
   - 点最下面的 **生成新的私钥（Generate new private key）** → 弹窗点确认，会下载一个 `.json` 文件到桌面。
   - 用**记事本**打开这个刚刚下载的私钥 `.json` 文件，找到里面这 3 行，一会儿直接复制粘贴用：
     - `project_id`（引号里的内容，比如 `my-chargelink-12345`）
     - `client_email`（引号里的邮箱，以 `.iam.gserviceaccount.com` 结尾）
     - `private_key`（从 `-----BEGIN PRIVATE KEY-----` 到 `-----END PRIVATE KEY-----\n` 的一整段）

> ✅ **第 1 步自检**：现在你桌面上有 **2 个 `.json` 文件**（`google-services.json` + 刚才下载的服务账号私钥文件），继续第 2 步！

---

### 第 2 步：在 Cloudflare 网页建你的私人中转（约 3 分钟，零代码）

完全不用装 Node.js，全部在网页里点几下完成：

#### 2.1 建一个用来存配对状态的免费小账本（KV）
1. 打开 **[Cloudflare 控制台](https://dash.cloudflare.com/)** 并登录。
2. 左侧菜单点击 **存储和数据库（Storage & Databases）→ KV**。
3. 点击 **创建命名空间（Create a namespace）** → 名称填 **`CHARGE_ROOMS`** → 点 **添加（Add）**。

#### 2.2 建你的中转 Worker 并粘贴代码
1. 左侧菜单点击 **Workers 和 Pages（Compute (Workers) → Workers & Pages）** → 点击 **创建（Create）** → 选择 **从 Hello World 开始（Start with Hello World!）**。
2. 名称填 **`charge-link-api`**（或你喜欢的英文名）→ 点击 **部署（Deploy）**。
3. 部署好后点 **编辑代码（Edit code）**：
   - 打开本仓库的 **[backend/src/worker.js](../backend/src/worker.js)**，点击右上角 **复制全部代码（Copy raw file）**。
   - 回到 Cloudflare 编辑器，把原本的几行示例代码全删掉，粘贴刚刚复制的全部代码 → 点右上角 **部署（Deploy）**！

#### 2.3 把小账本（KV）和第 1 步的 3 个密钥绑上去
1. 点左上角返回到这个 Worker 的管理页 → 点击顶部 **设置（Settings）**。
2. 找到 **绑定（Bindings）** → 点 **添加（Add）→ KV 命名空间**：
   - 变量名称（Variable name）必须填：**`CHARGE_ROOMS`**
   - KV 命名空间下拉选你刚刚建的 **`CHARGE_ROOMS`** → 点部署/保存。
3. 找到 **变量和机密（Variables and Secrets）** → 点 **添加（Add）**，类型全部选 **机密（Secret）**，依次添加以下 4 项：

| 变量名称（必须完全一致） | 填什么内容？ |
| :--- | :--- |
| `FIREBASE_PROJECT_ID` | 第 1 步记事本里的 `project_id` |
| `FIREBASE_CLIENT_EMAIL` | 第 1 步记事本里的 `client_email` |
| `FIREBASE_PRIVATE_KEY` | 第 1 步记事本里的 `private_key` 整段（包含首尾 `-----BEGIN/END PRIVATE KEY-----`） |
| `SERVER_ACCESS_KEY` | **强烈推荐**：自己随便编一个密码（例如 `MyCharge2026!`），防止别人扫到网址蹭你额度 |

4. 点 **部署（Deploy）** 保存全部机密。

#### 2.4 测一下中转通没通！
在 Worker 概览页顶部复制你的专属网址（形如 `https://charge-link-api.xxxx.workers.dev`），在后面加上 `/health` 用浏览器打开：
```text
https://charge-link-api.xxxx.workers.dev/health
```
> ✅ **第 2 步自检**：网页里看到 `"ok": true` 且 `"firebaseConfigured": true`，说明你的私人云端通道 **100% 搭好了**！（桌面上那个服务账号私钥文件现在就可以删掉了，更安全。）

<details>
<summary>💻 开发者快捷方式：如果你电脑装了 Node.js，一行命令自动完成第 2 步</summary>

```bash
cd backend
npm install
npm run setup
```
脚本会自动引导你登录 Cloudflare、创建 KV、部署 Worker、读取私钥 JSON 写入 Secrets 并设置 `SERVER_ACCESS_KEY`。

</details>

---

### 第 3 步：在 GitHub 网页免费打包你的专属安卓 APK（约 3 分钟，不用转码！）

因为 Firebase 推送要求手机 App 里装着你自己的 `google-services.json`，让 GitHub 免费云端工厂帮你打一次包即可（**全程不用敲任何命令，直接复制粘贴！**）：

1. 在本仓库页面右上角点 **Fork** → 点 **Create fork**（把项目复制一份到你自己的 GitHub 账号下）。
2. 进入你 Fork 后的仓库 → 点顶部 **Settings** → 左侧点 **Secrets and variables → Actions**。
3. 点绿色的 **New repository secret**：
   - **Name** 填：**`GOOGLE_SERVICES_JSON`**
   - **Secret** 框里：用记事本打开第 1 步下载的 **`google-services.json`**，按 `Ctrl+A` 全选 → `Ctrl+C` 复制 → 直接粘进 Secret 框 → 点 **Add secret**！
   - *(可选：切换到顶部的 **Variables** 标签，新建 `CHARGELINK_BACKEND_URL`，填入第 2 步拿到的 `https://xxxx.workers.dev`，这样打包出来的 App 连网址都帮你自动填好了！)*
4. 点仓库顶部的 **Actions** 标签（如果提示启用 workflow 点绿色按钮启用）→ 左侧选 **Build ChargeLink APK** → 点右侧 **Run workflow** → 绿色 **Run workflow**。
5. 等大约 **3 分钟** 看到绿色对勾后，点进这次任务，滑到页面最底部 **Artifacts**，点击 **`ChargeLink-debug-apk`** 下载并解压，里面的 `.apk` 就是**专属于你自己的安卓安装包**！

> ✅ **第 3 步自检**：把解压出来的 `.apk` 发到你的两台安卓手机（或平板）上安装，首次打开时允许通知权限。

<details>
<summary>💻 开发者本地编译 / 正式签名配置说明</summary>

- **本地编译**：把 `google-services.json` 放进 `app/google-services.json`（已被 `.gitignore` 忽略），运行 `./gradlew assembleDebug` 即可。
- **长期覆盖更新（正式签名）**：可在 Secrets 额外添加 `KEYSTORE_B64`、`KEYSTORE_PASSWORD`、`KEY_ALIAS`、`KEY_PASSWORD` 自动输出已签名的 Release APK（2.1 MB 瘦身版）。
- 旧版 `GOOGLE_SERVICES_JSON_B64`（Base64 编码）同样继续兼容。

</details>

---

### 第 4 步：打开 App 填地址、配对、开保活（约 1 分钟）

1. **连接你的服务器**：
   - 打开 **充电互联** → 点首页「快速开始」里的 **「1 填服务器」**（或进 **设置 → 自托管服务器**）。
   - 点输入框右侧的 **粘贴图标** 粘入第 2 步的 `https://xxxx.workers.dev`。
   - 如果设了 `SERVER_ACCESS_KEY`，填进「访问口令」。
   - 点 **测试服务器连接** → 看到绿色「连接成功」后点 **保存**！
2. **两台设备输入同一个 8 位配对码**：
   - 切到底部 **设备** 页：
   - **手机 A** 点 **创建配对组** → 会出现 8 位配对码（点击整张卡片就能复制）。
   - **手机 B** 点 **粘贴** → 点 **加入配对组** → 立刻就能看到对方电量！
   - 点 **发测试提醒**，手机 B 立刻响起通知就大功告成！
3. **开启防杀后台（非常关键，不然锁屏久了会收不到）**：
   - 切到底部 **设置 → 后台保活与通知诊断**：
   - 点 **电池优化设置** → 选 **不受限制 / 不优化**。
   - 华为 / 荣耀 / 小米 / OPPO / vivo / 一加手机：点 **打开应用启动管理** → 打开 **允许自启动 + 允许后台活动**。

---

## 三、想把 iPhone / iPad 也加进来？（双端互通）

苹果和安卓共用同一个 Cloudflare 网址和 8 位配对码：

1. 回到第 1 步的**同一个 Firebase 项目** → 点 **添加应用 → Apple (iOS)** → Bundle ID 填 `my.fgestudio.chargelink`（如用自己开发者账号请同步修改 `ios/project.yml`）→ 下载 **`GoogleService-Info.plist`**。
2. 用记事本打开 `GoogleService-Info.plist`，全选复制内容，存入你 Fork 仓库的 Secret，名字填 **`GOOGLE_SERVICE_INFO_PLIST`**（同样不用转 Base64！）。
3. 如需 iPhone 锁屏接收安卓发来的推送：在 Firebase **项目设置 → Cloud Messaging → Apple 应用配置** 上传你的 Apple Developer `.p8` 推送密钥。*(若无付费苹果开发者账号，侧载后仍可查看电量，并可通过下面第 5 步让 iPhone 充电时提醒安卓手机。)*
4. 在 GitHub **Actions → Build ChargeLink iOS → Run workflow**，免费用云端 macOS 打包下载 `ChargeLink-iOS-unsigned-ipa` 并用 AltStore / SideStore / Xcode 签名安装。
5. **1 分钟配置苹果锁屏零耗电自动提醒**：打开 iPhone 自带的 **「快捷指令」→ 自动化**：
   - 规则 1：`电池电量` → 高于 90% → **立即运行** → 添加动作 **`充电互联 → Sync ChargeLink Battery`**。
   - 规则 2：`充电器` → 已断开连接 → **立即运行** → 添加动作 **`充电互联 → Notify ChargeLink Unplugged`**。

---

## 四、遇到问题？对照这张表 10 秒解决

| 看到的提示 / 现象 | 一句话原因 & 马上怎么修 |
| :--- | :--- |
| 测试连接提示「Worker 尚未配置 Firebase 密钥」 | 回到 Cloudflare → 你的 Worker → **设置 → 变量和机密**，检查 3 个 `FIREBASE_*` 名字是否拼写完全一致，且保存后点了 **部署**。 |
| 创建或加入配对提示「需要访问口令」 | 你在 Cloudflare 设了 `SERVER_ACCESS_KEY`，在 App 服务器配置里把同一个口令填进去即可。 |
| 手机能看到电量，但对方收不到测试提醒 | 说明你装的是不含个人推送配置的公开示例 APK，请完成上面**第 3 步**用自己的 `google-services.json` 打包安装。 |
| 锁屏一段时间后提醒变慢 | 打开 App 的 **设置 → 后台保活与通知诊断**，把电池优化设为「不受限制」并允许自启动。 |
| 正在忙暂时走不开，不想一直响 | 下拉通知栏，点通知下方的 **「10 分钟后再提醒」** 或 **「本次充电不再提醒」**，下次插电自动恢复。 |
