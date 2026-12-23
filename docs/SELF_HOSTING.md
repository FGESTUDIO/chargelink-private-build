# ChargeLink Self-Hosting Guide

> **Plain-English Summary:** No paid server and no local IDE required. Using **Firebase Free Tier + Cloudflare Workers Free Tier**, you can set up your own private Android & iOS charging alert relay in **5–10 minutes**.

| Step | What You Do | What You Get | Time |
| :--- | :--- | :--- | :--- |
| **Step 1** | Create a free Firebase project | Push config file + 3 service-account values | ~3 min |
| **Step 2** | Run `cd backend && npm run setup` on Cloudflare | Your private `https://….workers.dev` URL | ~2 min |
| **Step 3** | Paste URL into ChargeLink, tap Test, pair devices | Instant cross-device alerts & auto-stop | ~1 min |

---

## What You Need

1. A free **[Firebase](https://console.firebase.google.com/)** account (Google account) — used for reliable lock-screen push delivery (FCM).
2. A free **[Cloudflare](https://dash.cloudflare.com/)** account — hosts the ChargeLink Worker API & KV storage.
3. A free **[GitHub](https://github.com/)** account (for zero-install cloud APK builds) OR local JDK 17 + Android SDK.

> **Security Tip:** Never commit `app/google-services.json` or Firebase private keys into a public GitHub repository. Always store them in Cloudflare Worker Secrets and GitHub Actions Secrets.

---

## Step 1: Set Up Firebase (Push Notifications)

1. Go to the [Firebase Console](https://console.firebase.google.com/) and click **Add project** (e.g. `my-chargelink`). Google Analytics is not required.
2. In the project overview, click **Add app → Android**:
   - **Android package name:** `my.fgestudio.chargelink` *(must match `applicationId` in `app/build.gradle`; if you change it, update both places)*.
   - Click **Register app**, then download **`google-services.json`** and keep it safe.
3. Open **Project settings** (gear icon) → **Cloud Messaging** tab and make sure **Firebase Cloud Messaging API (V1)** is enabled (it is enabled by default on new projects).
4. Switch to the **Service accounts** tab → click **Generate new private key** → download the service account JSON file.
5. Open that JSON file locally and note these three fields (you will paste them into Cloudflare Secrets in Step 2, then you can delete the JSON file from your computer):
   - `project_id`
   - `client_email`
   - `private_key` (starts with `-----BEGIN PRIVATE KEY-----`)

---

## Step 2: Deploy Your Own Cloudflare Worker

Make sure you have [Node.js 20+](https://nodejs.org/) installed locally.

> **Fastest Path (Interactive Wizard):** Run `cd backend && npm install && npm run setup` — the wizard guides you through Cloudflare login, Worker deployment, Firebase secret upload, and optional `SERVER_ACCESS_KEY` automatically!  
> Or follow the manual commands below:

```bash
cd backend
npm install
npx wrangler login
```

### 2.1 Create the KV Namespace & Deploy

```bash
npx wrangler kv namespace create CHARGE_ROOMS
```

Wrangler prints a JSON snippet containing an `"id"`. Either:
- Add that `"id"` inside `backend/wrangler.jsonc` under `kv_namespaces` locally (do not commit personal IDs if you plan to keep your fork public), **OR**
- Deploy directly with Wrangler 4 (which can provision/bind KV interactively):

```bash
npx wrangler deploy
```

Note your deployed Worker URL, e.g.:
```text
https://charge-link-api.<your-subdomain>.workers.dev
```

### 2.2 Set Required Worker Secrets

Run each command and paste the matching value from your Firebase service account JSON:

```bash
npx wrangler secret put FIREBASE_PROJECT_ID
npx wrangler secret put FIREBASE_CLIENT_EMAIL
npx wrangler secret put FIREBASE_PRIVATE_KEY
```

### 2.3 (Strongly Recommended) Set a Private Access Key

To stop strangers who discover your `.workers.dev` URL from creating rooms or burning your free KV quota, set an access key:

```bash
npx wrangler secret put SERVER_ACCESS_KEY
```

Choose any strong passphrase you like — you will enter this same passphrase inside the ChargeLink app.

### 2.4 Verify Your Backend

Open in your browser:
```text
https://charge-link-api.<your-subdomain>.workers.dev/health
```

You should see:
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

## Step 3: Build Your Android APK

Because FCM ties an APK to its `google-services.json`, you must build the APK with **your** `google-services.json`.

### Option A: Zero-Install Cloud Build via GitHub Actions (Recommended)

No Android Studio required!

1. **Fork** this repository on GitHub (you can make your fork Private if you prefer).
2. Convert your downloaded `google-services.json` to a single-line Base64 string:
   - **macOS / Linux:**
     ```bash
     base64 -w 0 google-services.json   # Linux
     base64 -i google-services.json | tr -d '\n'   # macOS
     ```
   - **Windows PowerShell:**
     ```powershell
     [Convert]::ToBase64String([IO.File]::ReadAllBytes("google-services.json")) | Set-Clipboard
     ```
3. In your GitHub fork, go to **Settings → Secrets and variables → Actions**:
   - Under **Secrets**, click **New repository secret**:
     - Name: `GOOGLE_SERVICES_JSON_B64`
     - Value: *(paste the Base64 string)*
   - *(Optional)* Under **Variables**, add:
     - Name: `CHARGELINK_BACKEND_URL`
     - Value: `https://charge-link-api.<your-subdomain>.workers.dev` *(pre-fills the server URL in the APK; you can still change it inside the app anytime)*
   - *(Optional — for signed release APKs)* Add Secrets: `KEYSTORE_B64`, `KEYSTORE_PASSWORD`, `KEY_ALIAS`, `KEY_PASSWORD`.
4. Go to the **Actions** tab → select **Build ChargeLink APK** → click **Run workflow**.
5. Wait ~3 minutes, then download the **`ChargeLink-debug-apk`** (or signed release APK) from the workflow run's **Artifacts** section and install it on your Android devices!

### Option B: Build Locally with Gradle

1. Copy your `google-services.json` into `app/google-services.json` (already listed in `.gitignore`).
2. Run:
   ```bash
   ./gradlew assembleDebug
   ```
   *(Optionally pre-fill your Worker URL with `-PCHARGELINK_BACKEND_URL=https://charge-link-api.<your-subdomain>.workers.dev`.)*
3. Install `app/build/outputs/apk/debug/app-debug.apk` on each device.

---

## Step 4: Configure the App & Pair Your Devices

1. Install the APK on all Android devices you want to link (up to **5 devices** per group) and allow **Notifications** when prompted.
2. On each device, tap **Configure Server** (or **Settings → Self-Hosted Backend**):
   - Paste your Cloudflare Worker HTTPS URL.
   - Enter your `SERVER_ACCESS_KEY` if you set one.
   - Tap **Test Connection** — verify it shows **Connected · Protocol v3** with no Firebase warning — then tap **Save**.
3. Give each device a clear name & icon in **Settings → This Device** (e.g., `Main Phone`, `Bedside Tablet`).
4. Go to the **Devices** tab:
   - On Device 1, tap **Create Pairing Group** to get an 8-character code (valid 10 minutes).
   - On Device 2, paste the 8-character code and tap **Join with Code**.
   - To add a 3rd, 4th, or 5th device later, tap **Add Another Device (Generate Invite)** on any paired device to create a fresh one-time invite code.
5. Tap **Test Alert** to confirm instant delivery!

---

## Step 5: Keep Background Monitoring Reliable on Android

Many Android vendors aggressively kill background apps when the screen turns off. In **Settings → Reliability & Notifications**:

1. Tap **Battery Optimization Settings** and set ChargeLink to **Unrestricted / Don't optimize**.
2. On **Honor / Huawei / Xiaomi / Redmi / OPPO / vivo / OnePlus**, tap **Open App Launch Manager** and enable **Manual Management / Auto-start / Background running**.
3. Avoid force-stopping the app in system settings; if force-stopped, simply open ChargeLink once to resume monitoring.

---

## Step 6: Adding Apple (iOS / iPadOS) Devices

ChargeLink iOS (`ios/`) shares the exact same Cloudflare Worker and pairing codes with Android.

### 6.1 Firebase iOS & APNs Setup
1. Choose your Bundle ID (default `my.fgestudio.chargelink`; when signing with your own Apple Developer team, change `PRODUCT_BUNDLE_IDENTIFIER` in `ios/project.yml` to your own unique reverse-DNS ID and match it in Firebase).
2. In the **same Firebase project** from Step 1, click **Add app → Apple (iOS)** with that Bundle ID and download **`GoogleService-Info.plist`**.
3. To receive live lock-screen push alerts on iPhone/iPad, upload your **Apple Developer APNs Authentication Key (`.p8`)** in **Firebase Project Settings → Cloud Messaging → Apple app configuration**.
   > **Apple Developer Account Note:** Receiving real-time APNs pushes on iOS requires a paid Apple Developer Program account (Apple does not issue `.p8` push keys or push entitlements to free Apple IDs). Free sideloading (AltStore/SideStore/free Xcode signing) still works for outbound iOS → Android alerts via Apple Shortcuts and manual status checks.

### 6.2 Build iOS IPA via GitHub Actions (No Mac Required)
1. Base64-encode `GoogleService-Info.plist` and save it in your fork's GitHub Actions Secrets as `GOOGLE_SERVICE_INFO_PLIST_B64`.
2. Open **Actions → Build ChargeLink iOS → Run workflow**.
3. Download **`ChargeLink-iOS-unsigned-ipa`** and sign/install via Xcode, AltStore, SideStore, or your Apple Developer signing profile.
   *(On a Mac locally, copy `GoogleService-Info.plist` into `ios/ChargeLink/` **before** running `cd ios && xcodegen generate && open ChargeLink.xcodeproj` so XcodeGen bundles it automatically.)*

### 6.3 Enable Zero-Drain Lock-Screen Alerts on iOS (Apple Shortcuts)
Because iOS pauses normal background apps while locked, create two 1-minute Personal Automations in Apple's built-in **Shortcuts** app:
1. **Target Reached**: Shortcuts → **Automation** → `+` → **Battery Level** → *Rises Above 90%* (match your target) → **Run Immediately** → Action: **ChargeLink → Sync ChargeLink Battery**.
2. **Stop on Unplug**: Shortcuts → **Automation** → `+` → **Charger** → *Is Disconnected* → **Run Immediately** → Action: **ChargeLink → Notify ChargeLink Unplugged**.

---

## Troubleshooting

| Symptom | Cause & Fix |
| :--- | :--- |
| **Test Connection** warns *"Firebase secrets are not yet configured"* | Run `wrangler secret put` for `FIREBASE_PROJECT_ID`, `FIREBASE_CLIENT_EMAIL`, and `FIREBASE_PRIVATE_KEY` in `backend/`. |
| Pairing says *"This server requires an Access Key"* | Enter the exact `SERVER_ACCESS_KEY` you configured on Cloudflare in **Settings → Self-Hosted Backend**. |
| Device shows *"Push not registered"* | Verify your APK/IPA was compiled with your own Firebase config (`google-services.json` / `GoogleService-Info.plist` + APNs `.p8`) and open the app once. |
| Alerts stop after screen locks for a while | Android: disable battery optimization & enable vendor Auto-start (Step 5). iOS: add the two Apple Shortcuts Personal Automations (Step 6.3). |
