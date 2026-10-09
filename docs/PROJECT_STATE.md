# ChargeLink — Project State

Updated: 2026-10-09

## Release / baseline
- Release: 0.1.6 (versionCode 7), developed from main 33c0fb60fe3343e229434a7efab4c507da0f2aff (0.1.5).
- Task branch: codex/power-stop-ui-v016.
- Implementation merged by PR #6 at eb140d5a6c0eb179a09789401ba235cafc10824b; Android and backend GitHub checks passed at b7fb3ad6eeeb47f2b3f84b3d5d859a15bc9c2336.
- Signed client APK ready. Production Worker upgrade is pending: deployment run 37904824136 reports missing CLOUDFLARE_API_TOKEN before any deployment.
- Details and validation: RELEASE_0.1.6.md.

## Product / architecture
Android Kotlin + Compose cross-device charging reminders. Each charging device immediately notifies its peers at its own 50%–100% threshold, repeats every 60 seconds, and ends its charging cycle on power disconnection. It never reminds itself. The devices only require internet access.
- Foreground service for reliable power broadcasts; changes drive reports, slow recovery/fallback checks, no periodic disk liveness writes.
- FCM push plus validated fallback. Per-source notification ID, short-lived data messages, charging-cycle close records, ordering / duplicate / repeat gates.
- Cloudflare Worker + CHARGE_ROOMS KV. Room credentials stay in existing room records; status and push tokens use separate per-device keys.
- Three UI tabs: home, devices, settings; UI network refresh pauses when stopped.
- One-time 8-character pairing, local credentials, names/thresholds retained on update.

## Guardrails / next checks
- Preserve source exclusion, minute repetition, existing Firebase configuration and original APK signing key.
- Deploy only to existing charge-link-api, inherit existing KV and secret bindings, never provision a replacement namespace or copy Firebase private keys.
- Full 0.1.6 cancellation requires protocolVersion 2 Worker plus updates on both devices.
- Compilation, Android 10-case unit suite, lint and release packaging passed; Worker regression and deployment-preservation tests passed.
- Original-signature APK produced; physical-device FCM/lockscreen/battery-manager testing is still needed.
- KV/network/system delivery is not instantaneous; do not claim zero latency or guarantee disappearance of vendor battery warnings.
