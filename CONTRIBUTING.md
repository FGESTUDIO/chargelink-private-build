# Contributing to ChargeLink

Thank you for your interest in contributing to **ChargeLink** by **FGESTUDIO (FANTASY GENESIS ENTERTAINMENT STUDIO)**!

## Ways to Contribute

- Report bugs or device-specific OEM background issues via GitHub Issues.
- Improve Android (`app/`), iOS (`ios/`), or Cloudflare Worker (`backend/`) reliability and UI/UX.
- Add translations (Android `app/src/main/res/values-*/strings.xml` and iOS `ios/ChargeLink/Resources/*.lproj/Localizable.strings`).
- Improve self-hosting documentation and deployment scripts.

## Local Development Setup

### 1. Backend (Cloudflare Worker)
```bash
cd backend
npm install
npm run check
npm test
```

### 2. Android App
- Requires JDK 17+ and Android SDK 36.
- Optional: copy `app/google-services.example.json` to `app/google-services.json` with your own Firebase config to test live FCM push.
```bash
./gradlew testDebugUnitTest lintDebug assembleDebug
```

### 3. iOS App
- Requires macOS with Xcode 16+ (Xcode 26+ recommended for native iOS 26 Liquid Glass `.glassEffect`) and [XcodeGen](https://github.com/yonaskolb/XcodeGen).
```bash
cd ios
xcodegen generate
open ChargeLink.xcodeproj
```

## Pull Request Guidelines

1. **Never commit personal secrets or endpoints** (`google-services.json`, `GoogleService-Info.plist`, personal `.workers.dev` URLs, or Firebase project IDs).
2. Keep Android, iOS, and Worker **Protocol v3** changes backwards-compatible whenever possible.
3. Run backend tests (`cd backend && npm run check && npm test`) and Android verification (`./gradlew testDebugUnitTest lintDebug`) before opening a PR.
4. Keep PRs focused, clean, and well-described.
