# ChargeLink — Project State

Last collaboration setup: 2026-09-29

## Product
Android cross-device charging reminder app. When one paired device reaches its configured charging threshold, other devices in the same pairing group are notified.

## Current architecture
- Android: Kotlin + Jetpack Compose
- Background monitoring: Android foreground service
- Push: Firebase Cloud Messaging
- Backend: Cloudflare Worker + KV
- Pairing: one-time 8-digit code; pairing credentials retained locally

## Existing capabilities
- Custom device name
- Configurable threshold from 50%–100%, default 95%
- Cross-device pairing
- Charging-state monitoring while locked/backgrounded
- One alert per charging cycle with unplug reset
- Source-device exclusion
- System push notifications
- Device status/current battery
- Test notification path

## Priority guardrails
1. Notification reliability.
2. Correct source-device exclusion.
3. No secrets in APK/repository/chat.
4. Pairing and backend authentication must not be weakened.
5. Performance/battery optimizations must not silently break background monitoring.
6. Any future repeated-reminder behavior must be implemented intentionally and tested across Android power-management constraints.
