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

## Publication / remaining work
- Implementation commit: 80bcc75394abe76154b57acf56ab6fe4b197cce1. CI fix: b7fb3ad6eeeb47f2b3f84b3d5d859a15bc9c2336.
- PR #6 merged to main at eb140d5a6c0eb179a09789401ba235cafc10824b.
- GitHub Actions run 37904166270 passed both Android and backend jobs. The removed SDK `tools` package is excluded from setup-android.
- Signed 0.1.6 APK delivered with the original signing certificate; no app code changed after that build.
- Production deployment run 37904824136 stopped before deployment: `Missing CLOUDFLARE_API_TOKEN repository secret`. The account ID guard was not reached, so its presence is unverified.
- Production /health still has no protocolVersion 2. Worker code, KV bindings and Firebase settings were not changed by the failed deployment.
- 2026-10-09 17:05 MYT: user authorized Cloudflare browser fallback. The login page reported “There was a problem with verification. Please reload and try again.” before credential entry; one reload did not resolve it. No account sign-in, Worker upload, binding change or secret change was performed.
- Browser fallback is currently blocked by site verification. Do not request authorization again for the already-approved deployment, and do not attempt to bypass the verification safeguard.
- Remaining: add/confirm CLOUDFLARE_API_TOKEN and CLOUDFLARE_ACCOUNT_ID as repository Actions secrets through the user's own account, then rerun deployment to the existing charge-link-api with existing bindings. Verify protocolVersion 2 and real-device behavior afterward. Never request private keys or token values in chat or replace CHARGE_ROOMS.
- Physical-device push, lockscreen and vendor power-manager behavior has not been measured.
