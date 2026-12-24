# Open-Source License & Third-Party Notices / 开源协议与第三方许可声明

## 1. ChargeLink License（本项目开源协议）

**ChargeLink（充电互联）** is released under the **[MIT License](LICENSE)**.  
**Copyright © 2026 FGESTUDIO (FANTASY GENESIS ENTERTAINMENT STUDIO) & ChargeLink Contributors.**

| Item / 项目 | Terms under MIT License / MIT 协议说明 |
| :--- | :--- |
| **Commercial Use / 商业使用** | Allowed / 允许 |
| **Modification / 二次开发修改** | Allowed / 允许 |
| **Distribution / 自由分发** | Allowed / 允许 |
| **Private & Self-Hosted Use / 私人自托管** | Allowed / 允许 |
| **Condition / 唯一条件** | Must retain the original copyright notice and MIT license text in copies or substantial portions.<br>在副本或重要衍生部分中保留原作者版权声明与 MIT 协议文本。 |
| **Warranty & Liability / 免责声明** | Provided "AS IS", without warranty of any kind.<br>软件按“现状”提供，不附带任何明示或暗示的担保责任。 |

> **Trademark & Brand Notice / 商标与品牌说明**  
> The source code of ChargeLink is licensed under the MIT License. The **FGESTUDIO** / **FANTASY GENESIS ENTERTAINMENT STUDIO** name and official studio logo remain the property of FGESTUDIO. When distributing modified forks, please clearly indicate your modifications and do not imply official endorsement by FGESTUDIO.  
> ChargeLink 源代码采用 MIT 协议开源；**FGESTUDIO（FANTASY GENESIS ENTERTAINMENT STUDIO）** 工作室名称及官方 Logo 归 FGESTUDIO 所有。二次分发修改版时请明确标注修改内容，勿冒充官方发行版。

---

## 2. Third-Party Open-Source Components（第三方开源依赖清单）

ChargeLink is built with the following open-source libraries and developer tools:

### Android App (`app/`)
| Component / 组件 | Scope / 用途 | License / 开源协议 | Upstream / 项目主页 |
| :--- | :--- | :--- | :--- |
| **Kotlin & Kotlinx Coroutines** (`org.jetbrains.kotlinx:kotlinx-coroutines-android`) | Language runtime & async coroutines | **Apache License 2.0** | https://github.com/Kotlin/kotlinx.coroutines |
| **AndroidX Jetpack Compose & Material 3** (`androidx.compose.*`) | Declarative UI, Liquid Glass animations & icons | **Apache License 2.0** | https://developer.android.com/jetpack/compose |
| **AndroidX Core / Activity / Fragment / Lifecycle** (`androidx.core`, `androidx.activity`, `androidx.fragment`, `androidx.lifecycle`) | Android system & lifecycle bindings | **Apache License 2.0** | https://developer.android.com/jetpack/androidx |
| **Firebase Android SDK** (`com.google.firebase:firebase-bom`, `firebase-messaging`) | Optional FCM push messaging client | **Apache License 2.0** | https://github.com/firebase/firebase-android-sdk |
| **Haze (`dev.chrisbanes.haze:haze`, `haze-materials`)** | Real-time GPU backdrop blur & frosted materials for Compose | **Apache License 2.0** | https://github.com/chrisbanes/haze |
| **AGSL Liquid Glass Refraction Optics** (`LiquidGlassShader.kt`) | Rounded-box SDF lensing & chromatic rim inspired by `Kyant0/AndroidLiquidGlass` | **Apache License 2.0** | https://github.com/Kyant0/AndroidLiquidGlass |
| **Sonner Toast & Craft Motion Design** (`LiquidSonnerToast.kt`, `CraftMotion.kt`) | Native Compose floating swipe-to-dismiss toast, exponential ease-out curves & craft-floor polish inspired by `emilkowalski/sonner`, `emilkowalski/skills`, `pbakaus/impeccable`, and `Leonxlnx/taste-skill` | **MIT / Apache-2.0** | https://github.com/emilkowalski/sonner |
| **Magic UI & Motion Native Primitives** (`MagicCraftComponents.kt`) | Native Compose BorderBeam, AnimatedBeam device link, NumberTicker odometer, ShimmerButton, DotPattern & Bento tiles inspired by `magicuidesign/magicui`, `motiondivision/motion`, and `shadcn-ui/ui` | **MIT License** | https://github.com/magicuidesign/magicui |
| **ZXing & ZXing Android Embedded** (`com.google.zxing:core`, `com.journeyapps:zxing-android-embedded`) | Offline QR code generation & GMS-free scanning | **Apache License 2.0** | https://github.com/journeyapps/zxing-android-embedded |
| **JUnit 4** (`junit:junit`) | Unit tests only (not bundled in APK) | **Eclipse Public License 1.0** | https://junit.org/junit4/ |

### iOS App (`ios/`)
| Component / 组件 | Scope / 用途 | License / 开源协议 | Upstream / 项目主页 |
| :--- | :--- | :--- | :--- |
| **Firebase iOS SDK** (`FirebaseCore`, `FirebaseMessaging`) | Optional FCM / APNs bridge | **Apache License 2.0** | https://github.com/firebase/firebase-ios-sdk |
| **Apple Platform Frameworks** (`SwiftUI`, `AppIntents`, `UserNotifications`, `Security`, `Combine`, `CoreImage`, `AVFoundation`) | System UI, Shortcuts, Keychain & native QR | Apple Platform SDK | https://developer.apple.com |

### Self-Hosted Backend (`backend/`)
| Component / 组件 | Scope / 用途 | License / 开源协议 | Upstream / 项目主页 |
| :--- | :--- | :--- | :--- |
| **ChargeLink Worker Runtime** (`backend/src/worker.js`) | Cloudflare Worker API | **MIT License** (Zero third-party runtime dependencies; Web Crypto & Fetch standards only) | This repository |
| **Cloudflare Wrangler CLI** (`wrangler`) | Dev/deploy CLI only (not bundled at runtime) | **MIT / Apache-2.0** | https://github.com/cloudflare/workers-sdk |

---

## 3. Full MIT License Text（MIT 协议完整原文）

```text
MIT License

Copyright (c) 2026 FGESTUDIO (FANTASY GENESIS ENTERTAINMENT STUDIO) & ChargeLink Contributors

Permission is hereby granted, free of charge, to any person obtaining a copy
of this software and associated documentation files (the "Software"), to deal
in the Software without restriction, including without limitation the rights
to use, copy, modify, merge, publish, distribute, sublicense, and/or sell
copies of the Software, and to permit persons to whom the Software is
furnished to do so, subject to the following conditions:

The above copyright notice and this permission notice shall be included in all
copies or substantial portions of the Software.

THE SOFTWARE IS PROVIDED "AS IS", WITHOUT WARRANTY OF ANY KIND, EXPRESS OR
IMPLIED, INCLUDING BUT NOT LIMITED TO THE WARRANTIES OF MERCHANTABILITY,
FITNESS FOR A PARTICULAR PURPOSE AND NONINFRINGEMENT. IN NO EVENT SHALL THE
AUTHORS OR COPYRIGHT HOLDERS BE LIABLE FOR ANY CLAIM, DAMAGES OR OTHER
LIABILITY, WHETHER IN AN ACTION OF CONTRACT, TORT OR OTHERWISE, ARISING FROM,
OUT OF OR IN CONNECTION WITH THE SOFTWARE OR THE USE OR OTHER DEALINGS IN THE
SOFTWARE.
```
