<h1 align="center">Yoosee Morphe Patches</h1>

<p align="center">
  Morphe patches for Yoosee (<code>com.yoosee</code>) with ad blocking, promo cleanup, privacy hardening, fast startup, and an in-app Mod Settings menu.
</p>

<p align="center">
  <a href="https://github.com/longhangoc/yoosee-morphe-patches/releases/latest"><img alt="Latest release" src="https://img.shields.io/github/v/release/longhangoc/yoosee-morphe-patches?display_name=tag&label=Release&style=for-the-badge"></a>
  <a href="https://github.com/longhangoc/yoosee-morphe-patches"><img alt="Total downloads" src="https://img.shields.io/github/downloads/longhangoc/yoosee-morphe-patches/total?label=Downloads&style=for-the-badge"></a>
  <a href="https://morphe.software/add-source?github=longhangoc/yoosee-morphe-patches"><img alt="Add to Morphe" src="https://img.shields.io/badge/Morphe-Add%20Source-00A8FF?style=for-the-badge"></a>
  <a href="https://github.com/longhangoc/yoosee-morphe-patches"><img alt="GitHub stars" src="https://img.shields.io/github/stars/longhangoc/yoosee-morphe-patches?style=social"></a>
</p>

## Overview

Yoosee Morphe Patches is a public Morphe source that removes third-party ads, first-party promotional banners and popups, background telemetry, and startup ad SDK overhead from Yoosee. Every feature can be toggled individually from the built-in **Cài đặt Yoosee Mod** dialog inside the app's Settings screen.

## Included Patches

### Ad &amp; Promotion Blocking

Remove both third-party ad networks (AdMob, AppLovin, Pangle, TopOn, Bigo) and Yoosee's internal marketing banners, floating widgets, and fullscreen dialogs.

<details>
  <summary><code>Block Yoosee Ads</code></summary>

  Intercepts ad slot resolution in <code>GwAdManager.getPositionId(GwellAdType)</code> to block Splash, Banner, and Floating Banner ads. Rewarded video ads (<code>GwellAdType.INTEGRAL_INCENTIVE_AD_TYPE</code>) are controlled separately and remain enabled by default so optional reward flows still work.

  Also hides the H5 / Mall tab (<code>GwAdManager.isShowH5Ad()</code> and <code>ll_mall</code>) and the <code>FreeAdButton</code> widget.
</details>

<details>
  <summary><code>Block Yoosee Promo Banners &amp; Popups</code></summary>

  Clears first-party promotional content served by <code>NoticeMgrApiImpl</code> (<code>SystemMessage</code>) without affecting camera alarm notifications:

  - <strong>List banners:</strong> home device list (top &amp; bottom), <em>My</em> page carousel, event page, and monitor event/float banners.
  - <strong>Single &amp; floating promos:</strong> corner floating promo icons (e.g., annual plan badges) and main head banners.
  - <strong>Fullscreen popups:</strong> AI upsell, community, and gift promotion dialogs (<code>getMainNotice</code>, <code>getPushMainNotice</code>).
</details>

### UI Cleanup &amp; Camera Experience

<details>
  <summary><code>Clean Yoosee UI</code></summary>

  Declutters the main screens while keeping core camera controls intact:

  - Hides expired/inactive Cloud &amp; 4G badges (<code>Đã hết hạn</code> / <code>Chưa kích hoạt</code>) on every camera card via <code>DeviceFunctionView</code>.
  - Collapses promotional cards on the <em>My</em> tab (<code>Dịch vụ quyền lợi</code>, <code>Đơn hàng của tôi</code>, SVIP, and Coins).
  - Optional toggle to hide the top-right CSKH / AI support icon.
</details>

<details>
  <summary><code>Yoosee Camera &amp; Player Enhancements</code></summary>

  - <strong>Remove Yoosee watermark:</strong> returns an empty watermark filter in <code>WaterMarkConfig</code> so camera snapshots and recordings stay clean.
  - <strong>Keep screen awake:</strong> applies <code>FLAG_KEEP_SCREEN_ON</code> automatically on live monitor and playback screens.
  - <strong>Allow screenshots everywhere:</strong> clears <code>FLAG_SECURE</code> across activities via <code>ActivityLifecycleCallbacks</code>.
</details>

### Privacy &amp; Performance

Reduce startup delay, RAM usage, battery drain, and unnecessary analytics uploads.

<details>
  <summary><code>Block Yoosee Ad &amp; Sensors Tracking</code></summary>

  Stops periodic ad telemetry uploads (<code>GwAdManager.uploadAdData()</code>), SensorsData event tracking (<code>SensorsDataAPI.track(String, JSONObject)</code>), Firebase Analytics events (<code>FirebaseAnalytics.logEvent(String, Bundle)</code>), and Tencent Bugly crash report initialization (<code>CrashReport.initCrashReport(...)</code>).
</details>

<details>
  <summary><code>Yoosee Fast Start</code></summary>

  Skips <code>GwAdSdk.init(Context, GwAdConfig)</code> when both ad blocking and fast startup are enabled. Third-party ad SDKs are never initialized on launch, allowing Splash to exit immediately while lowering startup latency, memory usage, and background battery drain.
</details>

<details>
  <summary><code>Disable Yoosee App Updates</code></summary>

  Blocks in-app update checks and update dialogs in <code>AppUpdateApiImpl</code> (<code>checkAppUpdate</code>, <code>appUpdateWithAppUpdateDialog</code>, <code>shouldCheckNeedUpdate</code>) so updates do not overwrite the patched APK.
</details>

### Settings &amp; Customization

<details>
  <summary><code>Yoosee Mod Settings</code></summary>

  Required base patch that initializes <code>SharedPreferences("morphe_yoosee_mod")</code> in <code>YooseeApplication.onCreate()</code> and adds a <strong>Cài đặt Yoosee Mod</strong> entry right above <em>About</em> in <code>SettingFrag</code> (with a fallback long-press shortcut on the Settings gear icon).

  Available toggles inside the dialog:

  - <strong>Block ads (Splash &amp; Banner)</strong> — default: <code>ON</code>
  - <strong>Block rewarded ads</strong> — default: <code>OFF</code>
  - <strong>Hide promo banners &amp; floating icons</strong> — default: <code>ON</code>
  - <strong>Block promo popups (AI, Community, Gifts)</strong> — default: <code>ON</code>
  - <strong>Hide H5 / Mall tab</strong> — default: <code>ON</code>
  - <strong>Hide "Remove Ads" button (<code>FreeAdButton</code>)</strong> — default: <code>ON</code>
  - <strong>Block ad telemetry uploads</strong> — default: <code>ON</code>
  - <strong>Block SensorsData tracking</strong> — default: <code>ON</code>
  - <strong>Fast start (skip ad SDK init)</strong> — default: <code>ON</code>
  - <strong>Block background tracking (Firebase &amp; Bugly)</strong> — default: <code>ON</code>

  Also includes automatic <strong>Vietnamese &amp; English</strong> localization following the app language, a MicroG-RE status badge, quick shortcuts to <strong>MicroG Settings</strong>, Yoosee's internal <code>ComposeDebugActivity</code>, a <strong>Reset defaults</strong> button, and a one-tap <strong>Restart app</strong> action.
</details>

<details>
  <summary><code>GmsCore support</code> <em>(on by default)</em></summary>

  Redirects Google Play Services &amp; Google Sign-In to <strong>Morphe MicroG-RE</strong> (<code>app.morphe.android.gms</code>) with signature spoofing using the verified original Yoosee SHA-1 (<code>e93f3b95893e95674539c033f012746e019465be</code>):

  - Routes Android 14+ (API 34+) AndroidX <code>CredentialManager</code> from the OS framework provider to <code>CredentialProviderPlayServicesImpl</code> so <code>GetSignInWithGoogleOption</code> binds to MicroG-RE's <code>IdentitySignInService</code>.
  - Bypasses <code>GoogleSignatureVerifier</code> and checks MicroG-RE availability in <code>GooglePlayServicesUtilLight</code>.
  - Configurable <strong>Package name</strong> option (default: <code>app.morphe.com.yoosee</code> to install alongside the official app).
  - Rewrites GMS/C2DM permissions, actions, authorities, and <code>content://</code> URIs to the <code>app.morphe</code> vendor prefix.
</details>

## Supported Version

| App | Package | Target Version |
| --- | --- | --- |
| Yoosee | <code>com.yoosee</code> | <code>6.48.1</code> |

## Install

Add this repository as a Morphe source:

- [Open in Morphe](https://morphe.software/add-source?github=longhangoc/yoosee-morphe-patches)
- Or manually add `https://github.com/longhangoc/yoosee-morphe-patches`

You can also download the latest prebuilt `.mpp` bundle directly from the [Releases](https://github.com/longhangoc/yoosee-morphe-patches/releases/latest) page and apply it with [Morphe Desktop](https://github.com/MorpheApp/morphe-desktop) or Morphe Manager.

## Notes

- Install **Morphe MicroG-RE** (`app.morphe.android.gms`) and add your Google account there to use Google Sign-In in the patched Yoosee app.
- Toggles in **Cài đặt Yoosee Mod** save instantly; tap **Khởi động lại app** in the dialog footer to apply changes immediately.
- Server-verified paid features (Cloud Storage, AI subscriptions, Play Billing) cannot be unlocked client-side.

## Build

Requires **JDK 21+** and the **Android SDK** (`ANDROID_HOME`).

Build the Android patch bundle:

```bash
./gradlew :patches:buildAndroid
```

On Windows PowerShell:

```powershell
.\gradlew.bat :patches:buildAndroid
```

Regenerate patch metadata:

```bash
./gradlew generatePatchesList
```

Generated outputs:

- `patches/build/libs/*.mpp`
- `patches-list.json`
- `patches-bundle.json`

## License

Released under the [GNU General Public License v3.0](LICENSE).
