# Changelog

All notable changes to **ChargeLink** are documented in this file.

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
