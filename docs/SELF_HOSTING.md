# ChargeLink Zero-Code Self-Hosting Guide (Android & iOS)

> **15-Second Summary:** No paid server, no coding, and no software to install on your computer!  
> Using just your web browser and **3 free accounts**, you can click through this setup in **8–10 minutes** — 100% free and completely private.

---

## How the 3 Free Services Work Together

| Free Service | Think of It Like… | What You Need |
| :--- | :--- | :--- |
| **[Firebase](https://console.firebase.google.com/)** (Google Free Tier) | **The Courier**: Wakes your other phone on the lock screen to deliver the alert | Any Google account |
| **[Cloudflare](https://dash.cloudflare.com/)** (Free Tier) | **Your Private Mailbox**: Receives battery updates, triggers the courier, and cancels alerts on unplug | Free email signup |
| **[GitHub](https://github.com/)** (Free) | **Free Cloud Builder**: Automatically builds your personal APK with your Firebase config | Free account |

> **Security Tip:** Never commit `google-services.json` or Firebase private keys directly into a public repository. Paste them only into Cloudflare **Secrets** and GitHub Actions **Secrets**.

---

## 4 Click-by-Click Steps (No Terminal Required)

### Step 1: Get 2 Files from Firebase (~3 Minutes)

1. Open **[Firebase Console](https://console.firebase.google.com/)** and sign in with Google.
2. Click **Add project** → give it any name (e.g., `my-chargelink`) → disable Google Analytics → **Create project**.
3. **File #1 (for your Android app)**:
   - Click the **Android icon** on the project homepage.
   - Set **Android package name** to exactly:
     ```text
     my.fgestudio.chargelink
     ```
   - Click **Register app** → download **`google-services.json`** to your desktop → click Next / Continue to console.
4. **File #2 (for your Cloudflare relay)**:
   - Click the gear icon (**Project settings**) → **Service accounts** tab.
   - Click **Generate new private key** → confirm to download the JSON key file.
   - Open it in Notepad / TextEdit and keep these 3 values handy:
     - `project_id`
     - `client_email`
     - `private_key` (the entire text from `-----BEGIN PRIVATE KEY-----` to `-----END PRIVATE KEY-----\n`)

> ✅ **Checkpoint:** You now have 2 JSON files on your desktop (`google-services.json` + the service account key).

---

### Step 2: 1-Click Deploy to Cloudflare (~2 Minutes, Auto-Creates KV!)

> **💡 Lazy Shortcut:** Open **[`docs/tools/firebase-key-helper.html`](tools/firebase-key-helper.html)** locally in your browser (100% offline, zero uploads):
> 1. Drag & drop the Firebase Service Account `.json` from Step 1 to auto-extract all 3 secret fields with 1-click Copy buttons.
> 2. Click **Generate** to create a strong `SERVER_ACCESS_KEY`.
> 3. Click the official **Deploy to Cloudflare** button below:

[![Deploy to Cloudflare](https://deploy.workers.cloudflare.com/button)](https://deploy.workers.cloudflare.com/?url=https://github.com/FGESTUDIO/chargelink-private-build/tree/main/backend)

1. Sign in to your free Cloudflare account and authorize GitHub when prompted.
2. Cloudflare **automatically creates and binds the `CHARGE_ROOMS` KV namespace** and prompts you for the 4 secrets right on the deploy page:

| Secret Name | Value to Paste |
| :--- | :--- |
| `FIREBASE_PROJECT_ID` | Extracted `project_id` from the offline helper |
| `FIREBASE_CLIENT_EMAIL` | Extracted `client_email` from the offline helper |
| `FIREBASE_PRIVATE_KEY` | Full `private_key` block from the offline helper |
| `SERVER_ACCESS_KEY` | *(Recommended)* Private password so strangers cannot use your quota |

3. Click **Deploy**, then open `https://<your-worker-url>/health` in your browser.

> ✅ **Checkpoint:** You should see `"ok": true` and `"firebaseConfigured": true`. You can now safely delete the downloaded service account key file from your desktop.

<details>
<summary>🛠️ Alternative: Manual Cloudflare Dashboard paste / CLI setup</summary>

1. In [Cloudflare Dashboard](https://dash.cloudflare.com/), create a KV namespace named **`CHARGE_ROOMS`**, create a Hello World Worker named **`charge-link-api`**, replace its code with [backend/src/worker.js](../backend/src/worker.js), bind **`CHARGE_ROOMS`**, and add the 4 secrets above.
2. Or with Node.js 20+: `cd backend && npm install && npm run setup`.

</details>

---

### Step 3: Build Your Personal Android APK in GitHub Browser (~3 Minutes, No Base64!)

1. Click **Fork** in the top-right corner of this repository to copy it to your own GitHub account.
2. In your forked repo, go to **Settings → Secrets and variables → Actions**.
3. Click **New repository secret**:
   - **Name**: `GOOGLE_SERVICES_JSON`
   - **Secret**: Open **`google-services.json`** in Notepad/TextEdit, Select All (`Ctrl+A` / `Cmd+A`), Copy, and paste the raw JSON directly! Click **Add secret**.
   - *(Optional)* Under **Variables**, add `CHARGELINK_BACKEND_URL` with your `https://….workers.dev` URL to prefill it automatically.
4. Go to **Actions → Build ChargeLink APK → Run workflow**.
5. Wait ~3 minutes, open the finished run, and download **`ChargeLink-debug-apk`** from **Artifacts** at the bottom. Unzip and install on your Android phones/tablets!

<details>
<summary>💻 Developer Local Build & Release Signing</summary>

- Place `google-services.json` at `app/google-services.json` (git-ignored) and run `./gradlew assembleDebug`.
- For signed upgradeable Release APKs in Actions, also add secrets `KEYSTORE_B64`, `KEYSTORE_PASSWORD`, `KEY_ALIAS`, and `KEY_PASSWORD`.
- Legacy `GOOGLE_SERVICES_JSON_B64` remains supported for backward compatibility.

</details>

---

### Step 4: Scan QR to Configure & Pair Every Phone in 3 Seconds!

1. **Phone A (scan your PC screen)**:
   - Paste your `https://….workers.dev` URL into Step 3 of **[`firebase-key-helper.html`](tools/firebase-key-helper.html)** to display your personal setup QR code.
   - Open **ChargeLink** → tap **Scan Setup QR (3-Sec)** → scan the QR to auto-save your Worker URL & Access Key!
   - Go to **Devices** → tap **Create Pairing Group** → tap **Show Setup & Pairing QR**.
2. **Phone B / C / D / E (Android or iPhone — scan Phone A)**:
   - Open **ChargeLink** on your other phone → tap **Scan Setup QR (3-Sec)** and point it at Phone A's QR code.
   - Server URL, Access Key, and 8-character pairing code are **all applied and joined automatically in 3 seconds**! Tap **Send Test Alert** to verify.
3. Go to **Settings → Background & Notification Diagnostics** → disable Battery Optimization (and allow Auto-Start on Huawei/Honor/Xiaomi/OPPO/vivo/OnePlus) so lock-screen alerts never sleep.

---

## Adding Apple iPhone / iPad (Cross-Platform)

1. In the **same Firebase project**, click **Add app → Apple (iOS)**, enter `my.fgestudio.chargelink` (or your custom Bundle ID in `ios/project.yml`), and download **`GoogleService-Info.plist`**.
2. Paste its raw text into a GitHub Secret named **`GOOGLE_SERVICE_INFO_PLIST`** (no Base64 needed!) and run **Actions → Build ChargeLink iOS**.
3. For lock-screen APNs push alerts to iOS, upload your Apple Developer `.p8` APNs key under Firebase **Project Settings → Cloud Messaging → Apple app configuration**.
4. In Apple's built-in **Shortcuts → Automation**, add 2 zero-drain rules (both set to **Run Immediately**):
   - **Battery Level rises above 90%** → `ChargeLink → Sync ChargeLink Battery`
   - **Charger is Disconnected** → `ChargeLink → Notify ChargeLink Unplugged`

---

## Quick Troubleshooting

| Symptom | Fix |
| :--- | :--- |
| "Firebase secrets are not configured on your Worker" | Check the 3 `FIREBASE_*` secret names in Cloudflare Worker **Settings → Variables and Secrets** and click **Deploy**. |
| "This server requires an Access Key" | Enter the same `SERVER_ACCESS_KEY` you created in Cloudflare into the app's Server Settings. |
| "Push Pending" / Test alert doesn't ring | Make sure you installed the APK built with **your own** `google-services.json` (Step 3), then open the app once. |
| Alerts delayed on lock screen | Disable Battery Optimization in **Settings → Background Diagnostics** (Android) or add the 2 Shortcuts automations (iOS). |
