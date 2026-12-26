# Muse Auto — Hybrid Android Auto Companion for Meta Muse

**Muse Auto** brings hands-free **Meta Muse** (`com.facebook.aura`) voice controls to **Android Auto** using a dual-interface hybrid architecture—plus an extensible smart-home hook ready for **Philips Hue Bridge** quick actions.

## Two Android Auto Interfaces in One APK

1. **Muse Voice (Android Auto Media Controller — `MediaBrowserServiceCompat`)**
   - Works from your car's Now Playing card and **steering-wheel media buttons**.
   - **Mic button:** Toggle Muse Voice Mode (Start / Hang Up).
   - **Play / Pause (steering wheel):** Unmute / Mute microphone.
   - **Car Audio button:** Re-route voice communication to your vehicle's Bluetooth SCO microphone.
   - **Stop:** Hang up active Muse Voice session.
2. **Muse Auto Hub (Car App Library IoT Dashboard — `CarAppService`)**
   - Driving-safe one-tap `GridTemplate` tiles: **Talk / Hang Up**, **Mute / Unmute Mic**, **Car Audio (SCO)**, **Open Muse**, and an extensible **Hue Bridge** slot (`SmartHomeRegistry`) ready for Phase 2.

## Phone Companion Features

- **Strictly Scoped Accessibility Service:** Locked both in XML (`android:packageNames="com.facebook.aura"`) and at runtime so it can *only* tap Voice/Hang-Up controls inside Meta Muse and never inspect other apps.
- **Car Audio (BT SCO) Fixer:** Helps resolve muffled or non-responsive car microphones over Android Auto via `AudioManager.setCommunicationDevice()` (Android 12+) and legacy SCO fallback.
- **Live Muse UI Node Inspector & Custom Matchers:** If a Meta Muse app update renames a button, tap **Capture Muse UI** while parked to inspect button labels and save custom overrides directly in the app—no rebuild required.
- **Custom Muse Avatar:** Pick your own Muse avatar image (cropped to 512×512) to display as Android Auto artwork.

---

## One-Time Setup on Your Phone (While Parked)

1. **Install the signed APK** (`MuseAuto-v1.0.0.apk`) on your Android phone (Android 9+ / API 28+).
   - *Samsung users:* If Auto Blocker blocks sideloading, temporarily toggle **Settings → Security and privacy → Auto Blocker** off to install, then turn it back on.
2. **Open Muse Auto** on your phone:
   - Tap **Grant Notification & Bluetooth Permissions**.
   - Tap **App Info** → tap **⋮ (top right) → Allow restricted settings** (required on Android 13+ before enabling Accessibility for sideloaded apps) → **Battery → Unrestricted**.
   - Tap **Accessibility** → enable **Muse Auto Voice Controller**.
3. **Enable Sideloaded Apps in Android Auto:**
   - Open **Android Auto Settings** on your phone → scroll to **Version** and tap it ~10 times to unlock Developer mode.
   - Open **⋮ → Developer settings** → turn **Unknown sources** **ON**.
   - Open **Customize launcher** → check **Muse Voice** and **Muse Auto Hub** (drag near the top).
4. **Test while parked:** Tap **Talk to Muse** in the phone test panel to confirm Meta Muse launches and taps Voice Mode, then connect to your car!

---

## Building From Source

Requires JDK 17+ and Android SDK 35.

```bash
gradle testDebugUnitTest assembleDebug assembleRelease
```

To sign your own release builds persistently (so future versions upgrade in place), generate a keystore and copy `release-signing.properties.example` to `release-signing.properties`.
