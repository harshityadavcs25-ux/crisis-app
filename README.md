# Crisis Companion

An offline-first Android app for civilians during large-scale crises. Built around two pillars that work with no internet once installed:

1. **World map** — pre-downloaded vector map regions via MapLibre Native, with live GPS positioning.
2. **On-device AI assistant** — Gemma 4 E2B-IT (~2.3B effective params, native multimodal, 128K context) via Google's LiteRT-LM Android SDK. Conversations never leave the phone.

## Tech stack

- Kotlin + Jetpack Compose (Material 3)
- minSdk 29 · targetSdk 35
- Kotlin 2.2.21 · AGP 8.7.3 · JDK 17 (built with JDK 21 toolchain)
- MapLibre Native Android 11.5.2 (no API key)
- LiteRT-LM Android `com.google.ai.edge.litertlm:litertlm-android:0.12.0` (successor to MediaPipe `tasks-genai`; MediaPipe path is in maintenance mode for Gemma 4)
- DataStore (Preferences) · WorkManager · AOSP `LocationManager` (no Google Play Services)

## Project layout

```
app/
  src/main/kotlin/app/crisis/
    App.kt                 — initializes MapLibre + LlmRuntime
    MainActivity.kt        — single activity; gates on onboarding
    ui/theme/              — dark-first Material 3 theme
    ui/nav/                — bottom-nav (Map · Chat · Downloads · Settings)
    ui/onboarding/         — first-run flow with permission asks
    feature/map/           — MapScreen + LocationProvider + region picker
    feature/chat/          — Chat UI + LlmRuntime + ChatSession
    feature/downloads/     — Model + region downloads, foreground service
    feature/settings/      — Power saver + LLM tuning + about
    data/                  — Settings (DataStore), Storage paths/sizes
```

## Build

Prereqs: Android Studio's bundled JBR (JDK 21) and the Android SDK at `$ANDROID_HOME` (default `~/AppData/Local/Android/Sdk` on Windows).

```powershell
$env:JAVA_HOME = "D:\Android Studio\jbr"
$env:ANDROID_HOME = "$env:LOCALAPPDATA\Android\Sdk"
$env:GRADLE_USER_HOME = "D:\gradle-home"   # optional: route caches off C:

.\gradlew.bat :app:assembleDebug
.\gradlew.bat :app:testDebugUnitTest
.\gradlew.bat :app:lintDebug
```

The debug APK lands at `app/build/outputs/apk/debug/app-debug.apk` (~152 MB, mostly the LiteRT-LM + MapLibre native libs).

## Installing and using the model

The Gemma `.litertlm` model is **not bundled** — it's ~1.9 GB (Gemma 4 E2B-IT web variant) and would bloat install size for users who never reach the chat screen. Two ways to get it on the device:

1. **Sideload (default)** — push a `.litertlm` file to the device's Downloads folder and pick it via the Downloads screen's "Pick .litertlm file…" button. Works offline once it's on the device.
2. **Direct download** — `DEFAULT_MODEL_URL` defaults to `https://huggingface.co/litert-community/gemma-4-E2B-it-litert-lm/resolve/main/gemma-4-E2B-it-web.litertlm`. Tap "Download" in the Downloads tab. Resumable, checksummed, runs in a foreground service so it survives screen-off. Set `DEFAULT_MODEL_SHA256` in `app/build.gradle.kts` once a known-good checksum is captured.

## Map regions

The Map screen has an "Add region" FAB. Pan to the area you want, tap the FAB, set a name and a max zoom (8–10 covers a country, 12–14 zooms in on a city — but downloads grow geometrically). MapLibre's `OfflineManager` does the actual download.

## Permissions

- `ACCESS_FINE_LOCATION` — GPS dot on the map. Never leaves the phone.
- `POST_NOTIFICATIONS` (Android 13+) — download progress only.
- `INTERNET` — for downloads. The app fully works offline once content is cached.
- `FOREGROUND_SERVICE_DATA_SYNC` — long-running downloads.

## Testing

```powershell
.\gradlew.bat :app:testDebugUnitTest          # JUnit ViewModel-level tests
.\gradlew.bat :app:connectedDebugAndroidTest  # requires a device/emulator
```

### Manual airplane-mode pass

After building, on a physical device:
1. Plug in, install with `adb install -r app/build/outputs/apk/debug/app-debug.apk`.
2. On Wi-Fi: download the model + at least one map region.
3. Toggle airplane mode on, force-stop the app.
4. Cold-start: map renders downloaded region, GPS dot shows, chat answers a "first aid for heavy bleeding" prompt with streaming tokens, no errors in `logcat`.
