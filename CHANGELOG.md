# Changelog

All notable changes to **ChargeLink** are documented in this file.

## [3.2.0] - 2026-12-28

**Bulletproof Reliability, Modular Architecture & Full Dual-Platform Parity** — upgrading every layer across Cloudflare Worker v4.1, Android (Kotlin/Compose), and iOS (SwiftUI) with live charging curves, in-app smart-plug webhook setup & 1-tap testing, adaptive Doze/watchdog resilience, quiet-hours notification channel isolation, and modular UI architecture.

### Highlights
- **Cloudflare Worker v4.1 Optimizations & Smart-Plug Webhook Diagnostics (`backend/src/worker.js`)**:
  - Added authenticated `POST /v1/webhooks/test` endpoint (rate-limited, returns HTTP status + latency) and surfaced `webhookConfigured` on `GET /v1/rooms/:code` plus `webhookStatus` on `/v1/alerts`.
  - Eliminated redundant KV writes when device state is unchanged, added eventual-consistency alert guards against stale KV reads, moved unplug webhooks onto `ctx.waitUntil(...)` for faster unplug responses, and hardened `deploy-existing.mjs` with automatic binding integrity checks.
- **Android Core Reliability, Audio Discipline & In-App Webhook Deploy**:
  - **Adaptive Doze & Watchdog Engine**: Extracted shared `BackgroundWakeRunner` (de-duplicating `WatchdogAlarmReceiver` and `ChargeLinkRecoveryWorker`), added `ACTION_DEVICE_IDLE_MODE_CHANGED` Doze-exit immediate reconciliation, concurrent `ACTION_WAKE_POLL`, runtime-adaptive watchdog intervals (`90s` near threshold, `3m` peer charging, `60s` error retry), exponential alert retry backoff (`15s → 30s → 60s`), and 2-attempt overheat cloud retry.
  - **Notification & Audio Polish**: Added dedicated silent `charge_alerts_quiet_v1` channel for Night Quiet Hours, active voice-call chime guard (`MODE_IN_CALL` / `MODE_IN_COMMUNICATION` / `MODE_RINGTONE`), single-chime smart override (eliminating double audio with `AudioFocus` ducking), 4.5s `PARTIAL_WAKE_LOCK` alarm cue safety, and Settings diagnostics for Alarm volume `0` / Total-Silence DND + Readiness score pill (`X/4 Ready`).
  - **Keystore, Networking & Privacy Hardening**: Cached `SecureSecretStore` AES-GCM reads in memory with safe locked-keystore error signaling, switched `BackendClient` to a shared pooled `OkHttpClient` (preventing socket/thread churn), excluded local diagnostic/widget prefs from Android Auto Backup, removed dead manifest flags, and migrated Gradle to Kotlin 2.x `compilerOptions`.
  - **Modular Liquid Glass UI, Live Charging Curve & Material You**: Decomposed `LiquidGlass.kt` into focused components (`LiquidGlassSurface`, `LiquidGlassControls`, `LiquidGlassDock`, `EnergyRingHero` with precomputed 60-tick trig tables), added a native Compose Canvas **Live Charging Curve** sparkline (`ChargeCurveBuffer` + `ChargingCurveCard`), added optional Smart-Plug Webhook fields in One-Click Deploy & 1-tap **Test Smart-Plug Webhook** in Settings, enabled 0-peer alert testing when webhook is active, and added a Material You `<monochrome>` adaptive launcher icon.
- **iOS SwiftUI Modular Refactor & 100% Feature Parity (`ios/ChargeLink/`)**:
  - Decomposed monolithic `ContentView.swift` into `HomeTabView`, `DevicesTabView`, `SettingsTabView`, `ServerSetupSheet`, `ShortcutsGuideSheet`, and `OpenSourceLicenseSheet`.
  - Added native `ChargeHistoryStore` (30-session local protection insights & Safe Streak), `ChargeCurveBuffer` + SwiftUI Canvas `LiveChargingCurveView`, `DiagnosticTimeline` (40-event secret-redacted log + 1-tap Copy Diagnostics), **4-Step End-to-End Alert Self-Test**, **Smart-Plug Webhook** badge & 1-tap test, live `mm:ss` pairing countdown with expiry recovery, 1-tap **Open Apple Shortcuts** launch + last-run indicator, inline **Open iOS Settings** CTA when notifications are blocked, QR server-switch confirmation alert, full-room QR invite guard, `FlowTagLayout` wrapping telemetry pills, 44pt touch targets, and expanded XCTest coverage.

## [3.1.0] - 2026-12-28

**Live Power Telemetry, Smart-Plug Auto-Cutoff Webhooks & Full Dual-Platform Craft** — adding real-time charging wattage telemetry, signed Home Assistant / smart-plug auto-cutoff webhooks, a native Android Quick Settings Tile, and complete iOS SwiftUI feature & UX parity.

### Highlights
- **Real-Time Charging Wattage (`powerWatts`) Telemetry**:
  - Android `BatteryReader` reads `EXTRA_VOLTAGE` + `BATTERY_PROPERTY_CURRENT_NOW` with automatic µA unit latching, inverted-sign normalization, and guarded legacy OEM mA fallback (`0.5–260W`), preventing false fast-charge spikes during 99–100% trickle float.
  - Displayed as a live charging pill on Home (`Fast · XX.XW` at `≥ 18W`), synced across Android & iOS paired peer cards via Worker v4 `powerWatts` (auto-cleared on unplug), surfaced on the Android Home-Screen Widget & Quick Settings Tile, and recorded as `peakPowerWatts` in local `ChargeHistoryStore`.
- **Signed Smart-Plug / Home Assistant Webhooks (`ALERT_WEBHOOK_URL` + `ALERT_WEBHOOK_SECRET`)**:
  - Cloudflare Worker v4 fires SSRF-hardened (public HTTPS only, blocks private/loopback/link-local hosts, `redirect: "error"`), non-blocking 4s-timeout JSON webhooks with optional HMAC-SHA256 `X-ChargeLink-Signature: sha256=<hex>` on `charge_threshold`, `charge_overheat`, `charge_stopped`, and `charge_test` — enabling automatic smart-plug power cutoff even with 0 paired peer devices.
  - Surfaced as `webhookConfigured` in `/health` and covered by dedicated backend tests (`worker-v4-power-webhooks.mjs`).
- **Native Android Quick Settings Tile (`ChargeLinkTileService`)**:
  - Live system control-center tile displaying current battery %, target, and live wattage (or `Paused`), allowing 1-tap monitoring pause/resume without opening the app (bidirectionally synced with `ChargeLinkApp`, `MonitorRuntime`, and `ChargeLinkWidgetProvider`).
- **iOS SwiftUI v3.1.0 Telemetry, ETA, Banner & Night Quiet Hours Parity**:
  - Added pure Swift `ChargeVelocityTracker` (EWMA ETA uploaded to Worker v4 & shown on Home) and `QuietHoursPolicy` with Settings toggle/window selector (visual banners stay active while sounds mute during quiet hours; overheat warnings always ring).
  - Upgraded `PeerDeviceRowView` to render live `powerWatts`, `etaMinutes`, and `temperatureC` (with red danger highlight when hot), added a glowing in-app reached-threshold peer banner with 1-tap `Silence Cycle`, and expanded `ChargeLinkLogicTests` XCTest coverage.

## [3.0.0] - 2026-12-28

**Smart Guardian & Full Cross-Platform Parity Edition** — evolving ChargeLink from a threshold alarm into an intelligent, battery-health-first cross-device charging companion across Android, iOS, and Cloudflare Workers.

### Highlights
- **Smart Charge Velocity & Live ETA to Target (`ChargeVelocityTracker`)**:
  - EWMA-smoothed charging speed estimation (`%/min`) computes live minutes remaining to reach your configured target threshold (resets cleanly on unplug).
  - Displayed on Android Home hero pill, foreground monitor notification, paired peer cards across devices, and the home-screen widget; synced via Worker v4 `etaMinutes` telemetry and cleared automatically on unplug.
- **Cross-Device Battery Overheat Protection (`40°C–46°C`, default `42°C`)**:
  - Monitors live charging battery temperature and triggers an urgent thermal safety alert on both the charging phone and all paired devices (always bypassing Night Quiet Hours), with a 5-minute cooldown and automatic cancellation on unplug.
  - Backed by a dedicated Cloudflare Worker v4 KV key (`overheat:{code}:{deviceId}`, 5m TTL) + FCM `charge_overheat` payload so overheat warnings coexist cleanly with threshold and test alerts and clean up on unplug / device removal.
  - Peer cards highlight live battery temperatures and warn in danger red when `>= 42°C`.
- **Night Quiet Hours / Soft Alert (`QuietHoursPolicy`)**:
  - Optional overnight/daytime schedule (`22:00–07:00`, `23:00–07:00`, `00:00–08:00`; OFF by default): visual heads-up banners still appear normally while the loud 3.5s alarm-stream chime is muted and replaced by a gentle tactile pulse.
- **Local Charging Protection Insights & History (`ChargeHistoryStore`)**:
  - Privacy-first, 100% on-device 30-session ring buffer (zero cloud upload, zero PII) tracking **Safe Unplug Streak**, **Average Charge Duration**, **Peak Temperature**, and expandable recent charging sessions right on the Home screen.
- **Zero-Drain Android Home-Screen Live Glance Widget (`ChargeLinkWidgetProvider`)**:
  - Resizable 4×2 dark Liquid Glass widget showing local device + primary paired peer battery %, charging/ETA/unplug state, and temperature — pushed instantaneously from `MonitorRuntime` (`updatePeriodMillis="0"`) with zero extra background polling.
- **Full iOS SwiftUI Direct-Poll v4 & Reliability Parity (`ios/`)**:
  - Added pure Swift `AlertDeliveryPolicy.swift` and full `NotificationManager.reconcile(roomStatus:)` supporting Direct-Poll threshold, overheat, and test alerts with Time-Sensitive banners and automatic unplug notification removal.
  - Upgraded `BackendClient.swift` to Protocol v4 (`reminderIntervalMinutes`, effective `charging && monitorEnabled`, custom no-redirect `URLSessionDelegate`), added `401 UNAUTHORIZED` auto-unpair in `ChargeLinkViewModel.swift`, guarded unknown `-1.0` battery sensor readings in `BatteryMonitorManager.swift`, hardened `AppPreferences.swift` SSRF URL checks (blocking octal/hex/shorthand IPs, IPv4-mapped IPv6, and non-root paths), and added comprehensive XCTest coverage.

## [2.6.0] - 2026-12-28

Deep alert delivery overhaul informed by multi-agent adversarial audits across Android background monitoring, Honor MagicOS charging HAL behavior, notification channels, and Cloudflare Worker KV state.

### Highlights
- **Critical Notification & Alert Pipeline Root-Cause Fixes**:
  - **Fixed Test-Alert Self-Cancellation**: Separated `ChargeAlertNotifier.testAlertId(sourceId)` from charging alert slots and gated `AlertDeliveryPolicy.stopped()` cancellation on `hadActiveCycle == true`, eliminating the `<1ms` same-pass test-notification cancellation when the sender was unplugged.
  - **Unblocked Step-2 Repeat Fallback (`RoomAlertReconciler`)**: Stopped stale 15-minute `activeAlerts` (`DUPLICATE_EVENT` / `EXPIRED`) from blocking Step-2 fallback repeat reminders, added `@Synchronized` protection, and fixed legacy `serverNow` clock-skew handling.
  - **Fresh Notification Channel (`charge_alerts_v2`) + Silent-Mode Alarm Chime Override**: Migrated away from the immutable v1 `charge_alerts` channel (deleting it cleanly on upgrade) so upgraded installs receive true `IMPORTANCE_HIGH` banners, sound, vibration (`VIBRATE` permission added), and lockscreen visibility; added a toggleable **Force Alarm Chime & Vibration** cue (`AudioAttributes.USAGE_ALARM`, 3.5s auto-stop) that alerts even when the phone is in Silent Mode, and tightened channel readiness checks to require `IMPORTANCE_HIGH`.
  - **Eliminated Clock-Skew / Re-Plug Lockouts (`AlertDeliveryPolicy`)**: Brand-new non-closed `sessionId`s now recover cleanly from poisoned `stoppedRevision` values and bypass legacy 90s `KV_STOP_GRACE`; bounded `recentEventIds` prevents test alerts from clobbering charging event deduplication.
- **Honor MagicOS & Background Survival Hardening**:
  - **Fixed Honor Smart Charge / Trickle False Unplugging (`BatteryReader`)**: Kept `charging = true` whenever `EXTRA_PLUGGED != 0` (even if Honor MagicOS reports `BATTERY_STATUS_DISCHARGING` / `NOT_CHARGING` / `FULL` at 97%–100% while still physically plugged in), with cached fallback if sticky battery intent is null.
  - **Unbreakable Watchdog + WorkManager Safety Net**: Added `ChargeLinkRecoveryWorker` (15-minute periodic + charging-triggered WorkManager recovery), retained strong handoff `WakeLock` references (preventing GC finalizer drops), armed the next watchdog alarm *before* network retries and in `finally`, stopped `!initialized` from cancelling the watchdog, added post-wake network retry for sleeping Wi-Fi radios, serialized all UI/Service/Watchdog/FCM uploads via process-wide `MonitorRuntime.syncMutex`, and added automatic `charging_cycle_stopped` session rotation.
  - **IPv6 Fake-IP VPN Support & Bounded DNS Timeout**: Allowed Clash/Mihomo IPv6 Fake-IP prefixes alongside `198.18.0.0/15` and bounded DNS lookup timeouts in `BackendClient`.
- **Cloudflare Worker Protocol v4 (`backend/src/worker.js` & `app/src/main/assets/worker.js`)**:
  - Isolated threshold alerts (`alert:{code}:{deviceId}`, 15m TTL) and test alerts (`testalert:{code}:{deviceId}`, 2m TTL) into dedicated KV keys so concurrent `updateDevice()` calls can never clobber `activeAlerts` and test alerts coexist with charging alerts.
  - Persisted unplug state & cleared `alert:` keys *before* best-effort FCM stop pushes so FCM outages never leave Direct-Poll peers stuck at `charging: true`.
- **Persistent Diagnostics & Automated End-to-End Test Suites**:
  - Added **Persistent Event Timeline** (`DiagnosticTimeline`, survives OEM process kills, redacts secrets, 1-tap **Copy Diagnostics**) + separate background-wake timestamp + **1-Tap 4-Step End-to-End Alert Self-Test** inside Settings.
  - Added full Android JVM end-to-end tests (`ChargeLinkEndToEndTest`, `LocalWorkerTestServer`, `BatteryReaderTest`, `DiagnosticTimelineTest`, expanded `AlertDeliveryPolicyTest`) and Worker v4 concurrency/edge-case tests (`worker-e2e-edge-cases.mjs`).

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
