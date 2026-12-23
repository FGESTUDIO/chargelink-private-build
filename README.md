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
- **Liquid Glass Energy Dashboard**: Jetpack Compose Material 3 (Android) & SwiftUI native iOS 26 **`.glassEffect` / `GlassEffectContainer`** (with automatic `.ultraThinMaterial` fallback on iOS 17–18), glowing battery ring with target-threshold tick marker, floating Liquid Glass dock, and adaptive Dark/Light/System themes.
- **Self-Hosted & Hardened**:
  - Configure your own Cloudflare Worker URL directly inside the app with built-in `/health` connection testing.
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

Follow the complete step-by-step guide (covers both Android & iOS):
- **English Guide**: [docs/SELF_HOSTING.md](docs/SELF_HOSTING.md)
- **中文保姆级教程**: [docs/SELF_HOSTING_CN.md](docs/SELF_HOSTING_CN.md)

### Summary of Steps (~10 Minutes)
1. **Firebase (Free)**: Create a Firebase project, add Android (`google-services.json`) and/or iOS (`GoogleService-Info.plist` + APNs `.p8` key), and generate a Service Account key.
2. **Cloudflare Worker (Free)**: Deploy `backend/` with `npx wrangler deploy` and set `FIREBASE_PROJECT_ID`, `FIREBASE_CLIENT_EMAIL`, `FIREBASE_PRIVATE_KEY` (and optional `SERVER_ACCESS_KEY`) as Worker secrets.
3. **Build Your Apps (Zero Local IDE Needed)**:
   - **Android**: Fork this repo, add `GOOGLE_SERVICES_JSON_B64` secret, and run **Build ChargeLink APK**.
   - **iOS**: Add `GOOGLE_SERVICE_INFO_PLIST_B64` secret and run **Build ChargeLink iOS** (`macos-latest` runner generates `ChargeLink.xcodeproj`, runs XCTest, and builds `ChargeLink-iOS-unsigned.ipa`).
4. **Open App & Pair**: Enter your Worker URL in **Settings → Self-Hosted Backend**, tap **Test Connection**, then pair your Android & Apple devices!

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
