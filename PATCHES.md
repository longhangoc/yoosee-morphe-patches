# Patches

> Generated from `patches-list.json` — **v1.0.0** (`main`) · **6 patches** across **1 app** · back to [README](README.md)

---

## Yoosee (com.yoosee)

**Supported versions:** `6.48.1`

| Patch | Details |
|---|---|
| **Block Yoosee Ad &amp; Sensors Tracking** | Disables ad impression uploads, SensorsData tracking, Firebase Analytics events, and Bugly crash reporting. Controlled from in-app Mod Settings. |
| **Block Yoosee Ads** | Blocks Splash, Banner, Floating Banner, and optionally Rewarded ads, H5/Mall tab, and FreeAdButton. Controlled from in-app Mod Settings. |
| **Block Yoosee Promo Banners &amp; Popups** | Hides first-party promotion banners (home, my page, event, monitor), corner floating promo icons, and fullscreen promo popups (AI, community, gifts) served by NoticeMgrApiImpl. |
| **GmsCore support** | Redirects Google Play Services &amp; Google Sign-In (AndroidX Credential Manager -&gt; IdentitySignInService) to Morphe MicroG-RE (app.morphe.android.gms) with signature spoofing.<br><sub>Options: Package name</sub> |
| **Yoosee Fast Start** | Skips initializing third-party ad SDKs (AdMob, AppLovin, Pangle, TopOn) on launch when ad blocking is enabled, reducing startup delay, RAM, and battery usage. |
| **Yoosee Mod Settings** | Adds a customizable 'Cài đặt Yoosee Mod' menu inside Yoosee Settings (and long-press shortcut on the gear icon). |

---
