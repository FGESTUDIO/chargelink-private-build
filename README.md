<p align="center">
  <img src="docs/assets/chargelink-icon.png" width="108" height="108" alt="ChargeLink Liquid Glass Icon" />
  <br /><br />
  <picture>
    <source media="(prefers-color-scheme: dark)" srcset="docs/assets/fgestudio-logo-dark.svg" />
    <source media="(prefers-color-scheme: light)" srcset="docs/assets/fgestudio-logo-light.svg" />
    <img src="docs/assets/fgestudio-logo-light.svg" height="22" alt="FGESTUDIO — FANTASY GENESIS ENTERTAINMENT STUDIO" />
  </picture>
</p>

# ChargeLink (充电互联)

[English](README.md) · [简体中文](README_CN.md) · **by FGESTUDIO**

An open-source, self-hosted **Android & iOS** cross-device charging alert app by **FGESTUDIO (FANTASY GENESIS ENTERTAINMENT STUDIO)**.  
When any of your phones or tablets reaches your custom battery target (50%–100%), ChargeLink immediately notifies your **other paired devices** (Android ↔ Android, iOS ↔ iOS, or Android ↔ iOS) so you can unplug manually and prevent overcharging — even across different Wi-Fi or cellular networks.

> **Why ChargeLink?**  
> Modern devices ship with adaptive charging algorithms, yet many people prefer full manual control over when to unplug their phone, tablet, or backup device. ChargeLink runs on **your own free-tier Cloudflare Worker + Firebase FCM/APNs**, with zero third-party tracking and zero shared central server.

---

## Features (`v3.1.0`)

- **Android ↔ iOS Full Interoperability**: Mix up to **5 Android & Apple devices** in the same pairing group using the same 8-character pairing/invite code. Works in **Firebase-free Direct-Poll Mode** out of the box, or with **Firebase FCM/APNs** for instant wakeups.
- **Live Power (W), Charge ETA & Thermal Telemetry**:
  - Computes real-time charging wattage (`W`, fast-charge highlighted at `≥ 18W`), EWMA-smoothed minutes remaining to your target (`~14m to 90%`), and live battery temperature (`°C`).
  - Synced across Android & iOS peer cards, Android Home-Screen Live Glance Widget (4×2, zero extra polling), and native **Android Quick Settings Tile** (live status + 1-tap pause/resume).
- **Battery Overheat Protection + Night Quiet Hours**:
  - Independent thermal guard (`40°C–46°C`, default `42°C`) warns both the charging device and all paired peers immediately on overheat (always bypassing Quiet Hours) and clears automatically on unplug.
  - Optional **Night Quiet Hours** (Android & iOS) keeps visual heads-up banners active while muting loud alert chimes during your sleep window.
- **Smart-Plug / Home Assistant Signed Webhooks (Auto Power Cutoff)**:
  - Set optional Worker secrets `ALERT_WEBHOOK_URL` (public HTTPS, SSRF-hardened) and `ALERT_WEBHOOK_SECRET` (HMAC-SHA256 `X-ChargeLink-Signature: sha256=<hex>`) to automatically trigger smart plugs, Home Assistant, n8n, or Bark/ntfy on `charge_threshold`, `charge_overheat`, `charge_stopped`, and `charge_test` — even with 0 paired peer devices.
- **Local On-Device Charging Protection Insights**:
  - 100% private 30-session ring buffer tracking **Safe Unplug Streak**, **Average Duration**, **Peak Temperature**, and **Peak Charging Wattage** right on the Home screen.
- **Anti-Phantom-Alert & OEM Anti-Freeze Hardening**:
  - Hardware `EXTRA_PLUGGED` check (fixes Honor/MagicOS trickle false-unplugs), 4s plug-in debounce, charging-only CPU/Wi-Fi keep-alive, `AlarmClock` + `WorkManager` watchdog recovery, priority unplug stop-sync, and in-app glowing reached-threshold banners with 1-tap `Silence Cycle`.
- **Optical Liquid Glass Craft**:
  - Android: **[chrisbanes/haze](https://github.com/chrisbanes/haze)** GPU backdrop blur + **Android 13+ AGSL optical lens refraction**, draggable gelatinous Liquid Glass Dock, spring controls, and 60-tick Watch-Bezel energy core.
  - iOS: Native iOS 26 **`.glassEffect` / `GlassEffectContainer`** (with automatic iOS 17–18 `.ultraThinMaterial` fallback) + native `AppIntents` for zero-drain Apple Shortcuts lock-screen automation.
- **Self-Hosted & Hardened**:
  - In-app 1-click Cloudflare Worker deploy & safe in-place upgrade, 3-second Setup & Pairing QR cloning, optional `SERVER_ACCESS_KEY`, KV-quota-saving reporting (~80% fewer idle writes), and automatic English / Simplified Chinese switching.

---

## Architecture

```text
+-------------------+       HTTPS (JSON)       +---------------------------+
| Charging Device A | -----------------------> |   Your Cloudflare Worker  |
| Android (FGS/Tile)|   /v1/devices/update     |   + CHARGE_ROOMS KV       |
| or iOS (Shortcuts)|   /v1/alerts             |   (Protocol v4 · Free)    |
+-------------------+   /v1/shortcuts/battery  +------+-------------+------+
                                                      |             |
                              FCM HTTP v1 / Direct-Poll             | Signed HTTPS Webhook
                                                      |             | (HMAC-SHA256 · optional)
                                                      v             v
                                       +-------------------+  +---------------------------+
                                       | Paired Devices B-E|  | Home Assistant / SmartPlug|
                                       | Android & iOS     |  | Auto Power Shutoff / ntfy |
                                       +-------------------+  +---------------------------+
```

---

## Quick Start (Self-Hosting)

Because ChargeLink uses **your own** Cloudflare Worker (and optional Firebase project), **nothing connects to the author's servers**.

[![Deploy to Cloudflare](https://deploy.workers.cloudflare.com/button)](https://deploy.workers.cloudflare.com/?url=https://github.com/FGESTUDIO/chargelink-private-build/tree/main/backend)

- **English Zero-Code Guide**: [docs/SELF_HOSTING.md](docs/SELF_HOSTING.md)
- **Offline Key Extractor & Setup QR Helper**: [docs/tools/firebase-key-helper.html](docs/tools/firebase-key-helper.html) (100% local in-browser parsing + instant phone QR)
- **中文保姆级教程**: [docs/SELF_HOSTING_CN.md](docs/SELF_HOSTING_CN.md)

### Fastest Setup (Direct-Poll Mode — No Firebase Required)
1. **Deploy Worker (1 min, Free)**: Either tap **1-Click Deploy Worker** right inside the ChargeLink Android app (using a Cloudflare API Token) or click **Deploy to Cloudflare** above.
2. **Pair & Clone in 3 Seconds**: Create a pairing group on Device A, tap **Show Setup & Pairing QR**, and scan it from Device B (Android or iOS) to auto-fill server URL, Access Key, and join in one scan.
3. **Optional Firebase FCM/APNs**: Add Firebase credentials (`FIREBASE_PROJECT_ID`, `FIREBASE_CLIENT_EMAIL`, `FIREBASE_PRIVATE_KEY`) and cloud-build with `GOOGLE_SERVICES_JSON` / `GOOGLE_SERVICE_INFO_PLIST` for sub-second push wakeups.

### Optional: Smart-Plug / Home Assistant Auto Power Cutoff (Webhook)
Want your smart plug to physically cut wall power the moment your phone hits 85% or overheats?
1. In your Cloudflare Worker settings (or via `wrangler secret put`), add:
   - `ALERT_WEBHOOK_URL`: your public HTTPS webhook URL (e.g. Home Assistant `https://ha.yourdomain.com/api/webhook/chargelink_cutoff`, n8n, or Make/IFTTT).
   - `ALERT_WEBHOOK_SECRET` *(optional, recommended)*: any random string. Each request sends `X-ChargeLink-Timestamp` (Unix seconds) and `X-ChargeLink-Signature: sha256=<hex>`, computed as `HMAC_SHA256(secret, "${X-ChargeLink-Timestamp}.${rawBody}")`.
2. Your Worker sends a non-blocking JSON payload (4s timeout, `redirect: "error"`, private/loopback hosts blocked) on `charge_threshold`, `charge_overheat`, `charge_stopped`, and `charge_test` events:
   ```json
   {
     "event": "charge_threshold",
     "source": "chargelink-worker-v4",
     "roomCode": "A7K9M2P4",
     "deviceId": "phone-1",
     "deviceName": "Pixel 9 Pro",
     "platform": "android",
     "batteryLevel": 85,
     "threshold": 85,
     "charging": true,
     "temperatureC": 34.8,
     "powerWatts": 27.4,
     "sessionId": "sess-1",
     "eventId": "sess-1:thresh",
     "timestamp": 1766920000
   }
   ```
3. In Home Assistant, create a **Webhook Trigger** automation that turns off `switch.bedside_charger_plug` when `trigger.json.event in ['charge_threshold', 'charge_overheat']`.

---

## Project Structure

```text
.
├── app/                         # Android app (Kotlin + Compose + Liquid Glass + Widget + QS Tile)
│   ├── google-services.example.json
│   └── src/
├── ios/                         # Apple iOS app (SwiftUI + Native Liquid Glass + AppIntents)
│   ├── project.yml              # XcodeGen spec for zero-friction Xcode / macOS CI builds
│   ├── ChargeLink/
│   └── ChargeLinkTests/
├── backend/                     # Cloudflare Worker API + KV storage
│   ├── src/worker.js            # Protocol v4 (Direct-Poll + FCM + Shortcuts + Signed Webhooks)
│   ├── wrangler.jsonc           # Clean open-source Wrangler config
│   └── test/                    # Smoke, security, E2E concurrency & v4 power/webhook tests
├── docs/
│   ├── SELF_HOSTING.md          # Complete Android + iOS self-hosting guide (English)
│   └── SELF_HOSTING_CN.md       # Complete Android + iOS self-hosting guide (Chinese)
└── .github/workflows/           # Android APK, iOS IPA (macOS), and Worker deploy workflows
```

---

## Important Notes

- **Manual Unplug or Smart-Plug Automation**: Standard mobile apps cannot physically cut charging hardware on their own. ChargeLink alerts your other devices for manual unplugging, or fires signed **Smart-Plug / Home Assistant Webhooks** for fully automatic cutoff.
- **Foreground Notification**: Android requires an ongoing low-priority notification while background battery monitoring is active so OEM power managers do not kill monitoring on lock screen.

---

## License & Open-Source Notices

ChargeLink is open-sourced under the **[MIT License](LICENSE)** by **FGESTUDIO (FANTASY GENESIS ENTERTAINMENT STUDIO)**.

- **What you can do**: Free to use, self-host, modify, fork, redistribute, and use commercially.
- **What is required**: Retain the original copyright notice (`FGESTUDIO`) and MIT License text in copies or substantial portions.
- **Third-Party Libraries**: AndroidX Jetpack Compose, Kotlin Coroutines, and Firebase SDKs are licensed under **Apache-2.0**; Cloudflare Worker runtime has zero third-party runtime dependencies. See **[THIRD_PARTY_NOTICES.md](THIRD_PARTY_NOTICES.md)** for the full list and brand notice.
