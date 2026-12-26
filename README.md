# Muse Auto — Multi-AI Android Auto Switchboard

**Muse Auto** brings hands-free voice controls for **Meta Muse**, **Google Antigravity**, **Claude**, and **Gemini Live** to **Android Auto** in a single hybrid app—plus an extensible smart-home hook ready for **Philips Hue Bridge** quick actions.

## Supported AI Assistants
| AI Assistant | Android Package |
| :--- | :--- |
| **Meta Muse** | `com.facebook.aura` |
| **Google Antigravity** | `com.google.android.apps.antigravity` |
| **Claude (Anthropic)** | `com.anthropic.claude` |
| **Gemini Live** | `com.google.android.apps.bard` |

## Two Android Auto Interfaces in One APK

1. **AI Voice Auto (Android Auto Media Controller — `MediaBrowserServiceCompat`)**
   - Works from your car's Now Playing card and **steering-wheel buttons**.
   - **Skip Next / Previous (steering wheel):** Cycle between your installed AIs (**Muse ↔ Antigravity ↔ Claude ↔ Gemini**) eyes-free!
   - **Mic button:** Toggle Voice Mode (Start / Hang Up) for the currently selected AI.
   - **Play / Pause (steering wheel):** Unmute / Mute microphone.
   - **Car Audio button:** Re-route voice communication to your vehicle's Bluetooth SCO microphone.
   - **Stop:** Hang up the active AI voice session.
2. **AI Auto Hub (Car App Library IoT Dashboard — `CarAppService`)**
   - Driving-safe one-tap `GridTemplate` with dedicated tiles for **Meta Muse**, **Antigravity**, **Claude**, **Gemini Live**, **Mute / Unmute Mic**, and **Car Audio (SCO)**, plus a top-bar **Hue Bridge** / **End** action slot (`SmartHomeRegistry`) ready for Phase 2.

## Phone Companion Features

- **Strictly Scoped Accessibility Service:** Locked both in XML (`android:packageNames`) and at runtime exclusively to the 4 allowlisted AI packages—cannot view or interact with any other app.
- **Car Audio (BT SCO) Fixer:** Helps resolve muffled or non-responsive car microphones over Android Auto via `AudioManager.setCommunicationDevice()` (Android 12+) and legacy SCO fallback.
- **Per-AI Live UI Node Inspector & Custom Matchers:** Pick any AI in the phone app, tap **Capture UI** while parked to inspect its button labels, and save custom overrides per AI without rebuilding.
- **Per-AI Artwork:** Distinct color-coded Android Auto emblems for Muse, Antigravity, Claude, and Gemini (plus custom Muse avatar upload).

---

## One-Time Setup on Your Phone (While Parked)

1. **Install the signed APK** (`MuseAuto-v1.1.0.apk`) on your Android phone (Android 9+ / API 28+).
   - *Samsung users:* If Auto Blocker blocks sideloading, temporarily toggle **Settings → Security and privacy → Auto Blocker** off to install, then turn it back on.
2. **Open Muse Auto** on your phone:
   - Tap **Grant Notification & Bluetooth Permissions**.
   - Tap **App Info** → tap **⋮ (top right) → Allow restricted settings** (required on Android 13+) → **Battery → Unrestricted**.
   - Tap **Accessibility** → enable **Muse Auto AI Voice Controller**.
3. **Enable Sideloaded Apps in Android Auto:**
   - Open **Android Auto Settings** on your phone → scroll to **Version** and tap it ~10 times to unlock Developer mode.
   - Open **⋮ → Developer settings** → turn **Unknown sources** **ON**.
   - Open **Customize launcher** → check **AI Voice Auto** and **AI Auto Hub** (drag near the top).
4. **Test while parked:** Pick Muse, Antigravity, Claude, or Gemini in the phone test panel and tap **Talk**. If any app updates its UI button text, tap **Capture UI** and add a custom label override right in the app!
