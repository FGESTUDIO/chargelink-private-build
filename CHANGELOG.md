# Changelog

All notable changes to **ChargeLink** are documented in this file.

## [2.5.0] - 2026-12-27

Major reliability, UX craft, and anti-freeze release (consolidating all `v2.0`–`v2.4` iterations).

### Highlights
- **Honor / Huawei / Xiaomi / OPPO / vivo Anti-Freeze Engine**:
  - Added **charging-only CPU (`PARTIAL_WAKE_LOCK`) + Wi-Fi (`WifiLock`) keep-alive** while plugged into wall power (released immediately on unplug — zero battery drain when unplugged), ensuring every 1% charge increment reports in real time even with the screen off for hours.
  - Added **System AlarmClock Watchdog (`AlarmManager.setAlarmClock`)** + `SCHEDULE_EXACT_ALARM` support so screen-off Doze/PowerGenie never defers 45-second direct-mode wakeups, with automatic watchdog re-arm in `BootReceiver`, `onTaskRemoved`, and `onDestroy`.
  - Upgraded alert delivery to `PRIORITY_MAX` / `CATEGORY_ALARM` with explicit vibration cadence, plus a glowing **in-app reached-threshold alert banner** with 1-tap `Silence Cycle`.
- **One-Tap System Settings Center & Live Sync Diagnostics**:
  - Added an always-visible **2×3 Bento One-Tap System Settings grid** inside Settings (App Notifications, Charge Alert Channel, Exact Alarm Wake, Battery Unrestricted, OEM App Launch Manager, System App Info).
  - Added **Live Sync Diagnostics** panel displaying last upload/poll time, error codes, Worker protocol version (with 1-tap Worker v3 upgrade prompt), wake engine mode, charging lock state, alert filter decision, and 1-tap Sync Check.
- **Direct-Poll Reliability & Real-Time Sync**:
  - Full **Direct-Poll Mode** (no Firebase required in public open-source APK) backed by Worker `activeAlerts` feed, 1% charging step reporting, 10s/15s foreground refresh (Android & iOS), live `MonitorRuntime` service/push-to-UI bridge, and VPN Fake-IP (`198.18.0.0/15`) / Tailscale (`100.64.0.0/10`) compatibility.
  - Eliminated concurrent `updateDevice` vs `sendAlert` `observedAt` race conditions on both client and Cloudflare Worker.
- **In-App One-Click Cloudflare Worker Deploy & Instant Pairing**:
  - Built in-app zero-CLI Cloudflare Worker deployer/upgrader (`CloudflareDeployer`) with KV/secret preservation, QR setup/pairing codes (`SetupQrCodec`), live pairing countdown, and 1-tap invite code refresh.
- **Liquid Glass Craft Overhaul (Android + iOS SwiftUI Parity)**:
  - Introduced native `LiquidSonnerToast`, `CraftMotion`, `BorderBeam`, `NumberTicker`, `DeviceLinkBeamCard`, `ShimmerButton`, `BentoActionTile`, 60-tick Watch-Bezel `EnergyRingHero`, cached `DotPattern`, unified `LiquidGlassDialog`, WCAG AA Dark/Light contrast polish, and full iOS SwiftUI parity.

## [1.0.0] - 2026-12-22

First public open-source release by **FGESTUDIO (FANTASY GENESIS ENTERTAINMENT STUDIO)** under the MIT License.

### Highlights
- **Open-Source Self-Hosting Architecture**:
  - Removed all hardcoded author Cloudflare URLs and Firebase project credentials.
  - Added in-app Cloudflare Worker URL + optional `SERVER_ACCESS_KEY` configuration with live `/health` diagnostics.
  - Added interactive backend setup CLI (`npm run setup`) and zero-install GitHub Actions cloud build workflows for both Android (`.apk`) and iOS (`.ipa`).
- **Android ↔ iOS Cross-Platform Interoperability (Protocol v3)**:
  - Brand-new native SwiftUI iOS client (`ios/`) with official iOS 26 Liquid Glass (`.glassEffect` / `GlassEffectContainer`) and seamless iOS 17–18 `.ultraThinMaterial` fallback.
  - Added Apple `AppIntents` (`Sync ChargeLink Battery` & `Notify ChargeLink Unplugged`) and `POST /v1/shortcuts/battery` for zero-drain iOS lock-screen automations.
  - Added dual-platform FCM HTTP v1 delivery (validated data-only on Android + Time-Sensitive APNs alerts with Snooze/Mute actions on iOS).
  - Support for up to **5 devices** per pairing group via one-time 10-minute invite codes (`POST /v1/rooms/invite`).
- **Liquid Glass Energy Dashboard Redesign**:
  - Modularized Android Compose UI with translucent Liquid Glass cards, ambient energy backdrop, glowing battery ring with target-threshold jewel marker, floating Liquid Glass dock, and full Dark/Light Edge-to-Edge support.
  - New unified Liquid Glass App Icon across iOS (`1024×1024`) and Android Adaptive Icons.
  - Full bilingual English & Simplified Chinese support.
- **Reliability & Security Fixes**:
  - Eliminated post-power-off phantom notifications via `BATTERY_STATUS_DISCHARGING` check, 2.5s post-disconnect guard, 4s plug-in stability debounce (filters GaN/wall-switch capacitor flickers), priority unplug stop-sync, and 90s Cloudflare KV propagation grace window.
  - Added KV-quota-saving `BatteryReportPolicy` (~80% fewer idle KV writes) and single-write event deduplication.
  - Added `SERVER_ACCESS_KEY` protection, constant-time auth comparison, true payload-size limit enforcement, IP pairing rate limiting, HTTPS-only `network_security_config.xml`, complete backup exclusion rules, offline-safe unpairing, and notification **Snooze 10m / Mute this charge** actions.
