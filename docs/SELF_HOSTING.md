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

### Step 2: Deploy Your Private Relay in Cloudflare Browser UI (~3 Minutes)

No Node.js or CLI needed — just click in your browser:

1. Open **[Cloudflare Dashboard](https://dash.cloudflare.com/)** and sign in.
2. **Create a free KV store**: Go to **Storage & Databases → KV** → **Create a namespace** → name it **`CHARGE_ROOMS`** → **Add**.
3. **Create your Worker**: Go to **Workers & Pages** → **Create** → **Start with Hello World!** → name it **`charge-link-api`** → **Deploy**.
4. **Paste the Worker code**:
   - Click **Edit code**.
   - Open **[backend/src/worker.js](../backend/src/worker.js)** in this repository and click **Copy raw file**.
   - Replace everything in Cloudflare's editor with the copied code and click **Deploy**.
5. **Attach KV & Firebase Secrets**:
   - Return to the Worker overview → open **Settings**.
   - Under **Bindings** → **Add → KV namespace** → Variable name: **`CHARGE_ROOMS`**, KV namespace: **`CHARGE_ROOMS`** → Save.
   - Under **Variables and Secrets** → **Add** (choose type **Secret** for all 4):

| Secret Name (Exact) | Value to Paste |
| :--- | :--- |
| `FIREBASE_PROJECT_ID` | `project_id` from Step 1 |
| `FIREBASE_CLIENT_EMAIL` | `client_email` from Step 1 |
| `FIREBASE_PRIVATE_KEY` | Full `private_key` string from Step 1 |
| `SERVER_ACCESS_KEY` | *(Recommended)* Any private password you choose to block strangers |

6. Click **Deploy** to apply the secrets, then open `https://<your-worker-url>/health` in your browser.

> ✅ **Checkpoint:** You should see `"ok": true` and `"firebaseConfigured": true`. You can now safely delete the downloaded service account key file from your desktop.

<details>
<summary>💻 Developer Shortcut: One-command interactive CLI deploy (Node.js 20+)</summary>

```bash
cd backend
npm install
npm run setup
```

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

### Step 4: Connect, Pair & Keep Background Monitoring Alive (~1 Minute)

1. Open **ChargeLink** → tap **1. Connect Server** on the Home Quick-Start bar (or **Settings → Self-Hosted Backend**).
2. Tap the **Paste icon** to paste your `https://….workers.dev` URL, enter your `SERVER_ACCESS_KEY` if set, tap **Test Connection**, and **Save**.
3. Go to **Devices**:
   - Tap **Create Pairing Group** on Phone A to get an 8-character code (tap the code card to copy).
   - Paste the code on Phone B and tap **Join**. Tap **Send Test Alert** to verify!
4. Go to **Settings → Background & Notification Diagnostics** → disable Battery Optimization (and allow Auto-Start on Huawei/Honor/Xiaomi/OPPO/vivo/OnePlus) so lock-screen alerts never sleep.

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
