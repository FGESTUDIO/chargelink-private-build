# ChargeLink — AI Handoff

## Start here
GitHub is the project source of truth.

Before editing:
1. Read this file.
2. Read `docs/PROJECT_STATE.md`.
3. Read `docs/MULTI_AI_COLLABORATION.md`.
4. Read `docs/CURRENT_HANDOFF.md` when continuing another AI's unfinished work.
5. Inspect only task-relevant Android/backend code first.

## Working style
The user may describe goals in casual language. Convert the desired behavior into a technical plan and implementation yourself.
Reuse stable existing code or mature open-source components when appropriate; search GitHub/public sources before reinventing substantial infrastructure.
Check license, maintenance status, Android/Compose compatibility, security, privacy and dependency impact before integration.
Record third-party reuse in `docs/THIRD_PARTY_REUSE.md`.
Use custom development when no suitable reusable option exists.

## Project-specific guardrails
- Android app: Kotlin + Jetpack Compose.
- Backend: Cloudflare Worker + KV.
- Cross-device notifications use Firebase Cloud Messaging.
- Pairing credentials stay local to devices; do not weaken pairing/security for convenience.
- Never commit Firebase service-account private keys, Cloudflare secrets, API keys or private credentials.
- Background charging detection must remain reliable under normal Android lifecycle constraints.
- Do not change behavior so a source/charging device notifies itself.
- Threshold notifications should respect the user's configured threshold and charging-cycle reset rules.
- Ordinary Android apps cannot directly cut charging; do not falsely implement or claim that capability without external hardware.

## Autonomous execution
Normal reversible work—code changes, tests, CI/workflow fixes, dependency updates, refactors, docs and branch commits—may proceed without repeated confirmation.

Ask before irreversible data deletion, paid-service adoption, sensitive credential handling, unclear licensing, force-push/destructive Git operations, or major product-direction changes.

## Finish
Update project state and current handoff so ChatGPT/Codex/Claude can continue from the exact branch/commit.
