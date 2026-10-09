# Current AI Handoff

## Active work
- Branch: codex/power-stop-ui-v016
- Baseline commit: 33c0fb60fe3343e229434a7efab4c507da0f2aff (main, 0.1.5)
- Release: 0.1.6 / 7
- Task: reduce unnecessary background work, stop stale remote reminders after unplugging, improve UI/UX.

## Completed / checks
- Implementation complete. Android compile, 10 unit tests, lint (no errors), signed release build and original certificate comparison passed.
- Worker smoke, reminder integration, and existing-binding preservation tests passed.
- APK SHA-256: cd712359831c18f746274434349dc8eb9e4163fa1a686dc10f3769883eefa993.
- Full details: RELEASE_0.1.6.md.

## Pending publication verification
- Push task branch, inspect GitHub Actions, merge and verify existing Worker deployment and protocolVersion 2 health.
- If repository Cloudflare credentials are absent, report the exact missing requirement; do not retrieve Firebase private keys or replace CHARGE_ROOMS.
- Physical-device push, lockscreen and vendor power-manager behavior has not been measured.
