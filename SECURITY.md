# Security Policy

## Supported Versions

ChargeLink is an open-source, self-hosted project by **FGESTUDIO (FANTASY GENESIS ENTERTAINMENT STUDIO)**. Security fixes are applied to the latest `main` branch and latest `1.x` release.

| Version | Supported |
| :--- | :--- |
| 1.0.x | Yes |
| < 1.0.0 (private builds) | No |

## Self-Hosting Security Best Practices

1. **Always set `SERVER_ACCESS_KEY`** on your Cloudflare Worker (`npx wrangler secret put SERVER_ACCESS_KEY`) so unauthorized users cannot create pairing rooms on your Worker or exhaust your free KV daily write quota.
2. **Never commit credentials** to any public repository:
   - Keep `app/google-services.json`, `ios/ChargeLink/GoogleService-Info.plist`, Firebase Service Account JSON files, and Android `.jks`/`.keystore` files out of git.
   - Use Cloudflare Worker Secrets and GitHub Actions Secrets (`GOOGLE_SERVICES_JSON_B64`, `GOOGLE_SERVICE_INFO_PLIST_B64`) instead.
3. **HTTPS Only**: Both Android (`network_security_config.xml`) and iOS (`NSAppTransportSecurity`) strictly forbid cleartext HTTP traffic.
4. **Rotate Compromised Tokens**: If a device is lost or an access key is leaked, unpair the device (or delete its room in Cloudflare KV) and rotate `SERVER_ACCESS_KEY`.

## Reporting a Vulnerability

Please **do not** open a public GitHub issue for security vulnerabilities.  
Instead, use GitHub's **Private Vulnerability Reporting** (Security tab → *Report a vulnerability*) with:
- A clear description of the vulnerability and affected component (`backend/`, `app/`, or `ios/`).
- Minimal reproduction steps or proof-of-concept.
- Suggested fix if available.

We aim to acknowledge reports within 72 hours and ship fixes promptly.
