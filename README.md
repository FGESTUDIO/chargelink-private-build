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

## Features

- **Android ↔ iOS Interoperability**: Mix up to **5 Android & Apple devices** in the same pairing group using the same 8-character pairing/invite code.
- **Cross-Device Anti-Overcharge Alerts**: Set an independent target (50%–100%) per device. Only your *other* devices ring — never the device sitting on the charger.
- **Anti-Phantom-Alert Hardening**: 4-second power-stability debounce (filters wall-switch & GaN charger capacitor flickers), `DISCHARGING` hardware check, priority unplug stop-sync, and Cloudflare KV propagation grace window.
- **Instant Stop on Unplug + Quick Actions**: Repeats on your chosen interval (1 / 2 / 3 / 5 min) until power is disconnected, then cancels active alerts across peers automatically. Notification buttons let you **Snooze 10m** or **Mute this charge**.
- **Native Apple Lock-Screen Automation (iOS)**: Exposes native `AppIntents` (`Sync ChargeLink Battery` & `Notify ChargeLink Unplugged`) for 1-tap Apple Shortcuts Personal Automations — giving iOS zero-drain, instant lock-screen alerts to Android/iOS peers.
- **v2.0.0 Optical Liquid Glass & Tactile Motion**: Powered on Android by **[chrisbanes/haze](https://github.com/chrisbanes/haze)** (Apache-2.0) real-time GPU backdrop blur + native **Android 13+ AGSL SDF optical lens refraction** (inspired by `Kyant0/AndroidLiquidGlass`), featuring a finger-draggable gelatinous Liquid Glass Dock, custom spring `LiquidToggle` / `LiquidThresholdSlider`, fluid-wave battery core, and native iOS 26 **`.glassEffect` / `GlassEffectContainer`** on Apple devices.
- **Instant Pairing Refresh & 3-Second QR Clone**: Live `mm:ss` pairing countdown with 1-tap code refresh (no waiting 10 min or unpairing), 24h solo-room persistence, and auto-refreshing Setup & Pairing QR codes.
- **Self-Hosted & Hardened**:
  - In-app 1-click Cloudflare Worker deploy & safe in-place upgrade, plus Firebase-free Direct Alert mode out of the box.
  - Optional `SERVER_ACCESS_KEY` secret protects your private Worker from unauthorized room creation.
  - KV-quota-aware reporting cuts idle writes by ~80% to stay comfortably within Cloudflare Workers Free Tier limits.
- **Bilingual UI**: Automatic English & Simplified Chinese switching based on system language.

---

## Architecture

```text
+-------------------+       HTTPS (JSON)       +---------------------------+
| Charging Device A | -----------------------> |   Your Cloudflare Worker  |
| Android (FGS) or  |   /v1/devices/update     |   + CHARGE_ROOMS KV       |
| iOS (Shortcuts)   |   /v1/alerts             |   (Protocol v3 · Free)    |
+-------------------+   /v1/shortcuts/battery  +-------------+-------------+
                                                             |
                                                             | FCM HTTP v1 (Android Data + iOS APNs)
                                                             v
                                               +---------------------------+
                                               |   Your Firebase Project   |
                                               |   (FCM + Apple APNs)      |
                                               +-------------+-------------+
                                                             |
                                                             v
                                               +---------------------------+
                                               | Other Paired Devices B..E |
                                               | Android & iOS Alerts      |
                                               +---------------------------+
```

---

## Quick Start (Self-Hosting)

Because ChargeLink uses **your own** Cloudflare Worker and Firebase project, **nothing connects to the author's servers**.

[![Deploy to Cloudflare](https://deploy.workers.cloudflare.com/button)](https://deploy.workers.cloudflare.com/?url=https://github.com/FGESTUDIO/chargelink-private-build/tree/main/backend)

- **English Zero-Code Guide**: [docs/SELF_HOSTING.md](docs/SELF_HOSTING.md)
- **Offline Key Extractor & Setup QR Helper**: [docs/tools/firebase-key-helper.html](docs/tools/firebase-key-helper.html) (100% local in-browser parsing + instant phone QR)
- **中文保姆级教程**: [docs/SELF_HOSTING_CN.md](docs/SELF_HOSTING_CN.md)

### 4-Step Lazy Flow (1-Click Deploy + 3-Second QR Setup)
1. **Firebase (Free)**: Create a Firebase project, download `google-services.json` (Android) / `GoogleService-Info.plist` (iOS) and a Service Account key JSON; drop the key JSON into our offline helper to copy all fields cleanly.
2. **1-Click Cloudflare Deploy (Free)**: Click **Deploy to Cloudflare** above to auto-create the `CHARGE_ROOMS` KV namespace, deploy the Worker, and enter your secrets.
3. **Cloud Build in GitHub (No Base64)**: Fork this repo, paste raw `google-services.json` into secret **`GOOGLE_SERVICES_JSON`** (or `GOOGLE_SERVICE_INFO_PLIST` for iOS), and run **Actions → Build ChargeLink APK / iOS**.
4. **Scan QR in 3 Seconds**: Scan the QR from the offline helper on Phone A, then tap **Show Setup & Pairing QR** on Phone A and scan it with Phone B (Android or iOS) to auto-configure server, Access Key, and pair in one shot!

---

## Project Structure

```text
.
├── app/                         # Android app (Kotlin + Jetpack Compose + Liquid Glass UI)
│   ├── google-services.example.json
│   └── src/
├── ios/                         # Apple iOS app (SwiftUI + Native Liquid Glass + AppIntents)
│   ├── project.yml              # XcodeGen spec for zero-friction Xcode / macOS CI builds
│   ├── ChargeLink/
│   └── ChargeLinkTests/
├── backend/                     # Cloudflare Worker API + KV storage
│   ├── src/worker.js            # Protocol v3 (Android Data + iOS APNs + Shortcuts webhook)
│   ├── wrangler.jsonc           # Clean open-source Wrangler config
│   └── test/                    # Smoke, security & Android/iOS cross-platform tests
├── docs/
│   ├── SELF_HOSTING.md          # Complete Android + iOS self-hosting guide (English)
│   └── SELF_HOSTING_CN.md       # Complete Android + iOS self-hosting guide (Chinese)
└── .github/workflows/           # Android APK, iOS IPA (macOS), and Worker deploy workflows
```

---

## Important Notes

- **Manual Unplug Reminder**: Standard Android apps cannot physically cut charging power. ChargeLink is designed to alert you on your other devices so you can unplug manually (if you want automatic power cut-off, pair with a smart plug).
- **Foreground Notification**: Android requires an ongoing low-priority notification while background battery monitoring is active so the OS does not kill the monitor on lock screen.

---

## License & Open-Source Notices

ChargeLink is open-sourced under the **[MIT License](LICENSE)** by **FGESTUDIO (FANTASY GENESIS ENTERTAINMENT STUDIO)**.

- **What you can do**: Free to use, self-host, modify, fork, redistribute, and use commercially.
- **What is required**: Retain the original copyright notice (`FGESTUDIO`) and MIT License text in copies or substantial portions.
- **Third-Party Libraries**: AndroidX Jetpack Compose, Kotlin Coroutines, and Firebase SDKs are licensed under **Apache-2.0**; Cloudflare Worker runtime has zero third-party runtime dependencies. See **[THIRD_PARTY_NOTICES.md](THIRD_PARTY_NOTICES.md)** for the full list and brand notice.
