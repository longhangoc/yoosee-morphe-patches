## [1.6.0](https://github.com/longhangoc/yoosee-morphe-patches/compare/v1.5.0...v1.6.0) (2027-01-02)

### ✨ New Features

* Offer VieNeu-TTS voices that are downloaded into the app ([4c89464](https://github.com/longhangoc/yoosee-morphe-patches/commit/4c89464604ff6a8451f22d0483ee71b47098ddaa))

### 🐛 Bug Fixes

* Let the patched ONNX Runtime load the downloaded libraries ([244f528](https://github.com/longhangoc/yoosee-morphe-patches/commit/244f528a92c878e0e31fc27696b62a28de90df71))
* Set the voice pitch limit from labelled Vietnamese voices ([af8897d](https://github.com/longhangoc/yoosee-morphe-patches/commit/af8897d49ba230cc8b8eb2a665d94a0890f08c15))
* Tell female and male voices apart by their measured pitch ([d3f5742](https://github.com/longhangoc/yoosee-morphe-patches/commit/d3f574217ce02bed3d108faca606a166d1585379))

## [1.5.0](https://github.com/longhangoc/yoosee-morphe-patches/compare/v1.4.3...v1.5.0) (2027-01-02)

### ✨ New Features

* Choose text-to-speech voices by language and gender ([03285fe](https://github.com/longhangoc/yoosee-morphe-patches/commit/03285feb08ea5246f351994f2ca44125adb70ddf))
* put text-to-speech next to Talk in the function bar ([cec96e9](https://github.com/longhangoc/yoosee-morphe-patches/commit/cec96e9c8f97859a5b2008b6f3dae8f6f8db6089))
* speak typed text through the camera (prototype) ([60d6e79](https://github.com/longhangoc/yoosee-morphe-patches/commit/60d6e7928886a6801d70afe794ec7b593753f172))

### 🐛 Bug Fixes

* Make text-to-speech talk safe when the camera, screen or engine changes ([f9e54b7](https://github.com/longhangoc/yoosee-morphe-patches/commit/f9e54b7299ca7f4ef11e1e73c15d8f27f1e501ca))

## [1.4.3](https://github.com/longhangoc/yoosee-morphe-patches/compare/v1.4.2...v1.4.3) (2027-01-01)

### 🐛 Bug Fixes

* **yoosee:** restore rewarded ads, keep hidden views hidden and end Google sign-in when MicroG-RE is missing ([5f6b836](https://github.com/longhangoc/yoosee-morphe-patches/commit/5f6b8366a4054db6393e5ad57181703fb6f45557))

## [1.4.2](https://github.com/longhangoc/yoosee-morphe-patches/compare/v1.4.1...v1.4.2) (2026-12-31)

### ✨ Improvements

* **ui:** redesign Mod Settings as a full-screen native Yoosee settings page with custom blue pill switches and `@longhangoc` GitHub credits

## [1.4.1](https://github.com/longhangoc/yoosee-morphe-patches/compare/v1.4.0...v1.4.1) (2026-12-30)

### 🐛 Bug Fixes

* **yoosee:** fix HW decode hook, duplicate push permission, WebView multi-process safety, Debug dialogs & translator bugs ([1eab8bf](https://github.com/longhangoc/yoosee-morphe-patches/commit/1eab8bf2e53e1c7f478876746d4199eaea9a7f07))

## [1.4.0](https://github.com/longhangoc/yoosee-morphe-patches/compare/v1.3.1...v1.4.0) (2026-12-29)

### ✨ New Features

* **perf,i18n:** add 4 smoothness optimizations, Hardware Decode/QPlayer controls, and VI/EN Debug page localization (v1.4.0) ([383fa65](https://github.com/longhangoc/yoosee-morphe-patches/commit/383fa65ad619856e671f8a4903c10601bc912eb1))

## [1.3.1](https://github.com/longhangoc/yoosee-morphe-patches/compare/v1.3.0...v1.3.1) (2026-12-29)

### 🐛 Bug Fixes

* **ui:** suppress error 10901050 toast and disable startup clipboard auto-scan (v1.3.1) ([6091a4d](https://github.com/longhangoc/yoosee-morphe-patches/commit/6091a4ddc4b25ca6f33d3cef3dbb74bac2f6a606))

## [1.3.0](https://github.com/longhangoc/yoosee-morphe-patches/compare/v1.2.0...v1.3.0) (2026-12-27)

### ✨ New Features

* **i18n:** follow app locale with Vietnamese and English translations for Mod Settings and MicroG prompt (v1.3.0) ([96a2a82](https://github.com/longhangoc/yoosee-morphe-patches/commit/96a2a822759f2b4a778b609e574f40b8ebcb2520))

## [1.2.0](https://github.com/longhangoc/yoosee-morphe-patches/compare/v1.1.0...v1.2.0) (2026-12-27)

### ✨ New Features

* **gms:** prompt user to download Morphe MicroG-RE when tapping Google Sign-In without MicroG installed ([716cb69](https://github.com/longhangoc/yoosee-morphe-patches/commit/716cb690355e2d6f91ff9fa007c493c62d7cac71))
* **ui:** match Mod Settings row to native Yoosee Settings style and display current mod version (v1.2.0) ([bc2dab8](https://github.com/longhangoc/yoosee-morphe-patches/commit/bc2dab856324585705f1195faf32fda46cd75648))

## [1.1.0](https://github.com/longhangoc/yoosee-morphe-patches/compare/v1.0.0...v1.1.0) (2026-12-27)

### ✨ New Features

* **camera:** remove Yoosee logo watermark, keep screen awake on live/playback, and unlock FLAG_SECURE screenshots ([5054ec7](https://github.com/longhangoc/yoosee-morphe-patches/commit/5054ec732ef3f5affba9c168d6806f28b5ee614d))
* **system:** disable in-app update checks and dialogs so patched app is not overwritten ([70faa63](https://github.com/longhangoc/yoosee-morphe-patches/commit/70faa63ea6c63f445494663f1cc4e90b2c6229ce))
* **ui:** hide expired/inactive Cloud & 4G badges and clean up My tab cards (Equity Services, Orders, SVIP, Coins, Support icon) ([6984674](https://github.com/longhangoc/yoosee-morphe-patches/commit/6984674b805af7e576c21e3552d1a99332141c78))

## 1.0.0 (2026-12-27)

### ✨ New Features

* Yoosee 6.48.1 Morphe patches with modern Mod Settings UI and MicroG-RE Google Sign-In ([00803cd](https://github.com/longhangoc/yoosee-morphe-patches/commit/00803cde1ca7413d5873eee936b0940d1bad3d0d))
