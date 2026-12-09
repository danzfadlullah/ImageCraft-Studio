<p align="center">
  <img src="app/src/main/res/drawable-nodpi/ic_imagecraft_logo.png" alt="ImageCraft Studio logo" width="112">
</p>

<h1 align="center">ImageCraft Studio</h1>

<p align="center">
  A friendly Android photo studio — no internet needed for the things that matter most.
  <br>
  Non-destructive layers, curves, and on-device AI, with optional cloud AI when you want more.
</p>

<p align="center">
  <strong>English</strong> | <a href="README.id.md">Bahasa Indonesia</a> | <a href="README.es.md">Español</a> | <a href="README.ja.md">日本語</a> | <a href="README.ru.md">Русский</a> | <a href="README.zh-CN.md">简体中文</a>
</p>

<p align="center">
  </a>
  <img src="https://img.shields.io/badge/platform-Android%20API%2024%2B-3DDC84" alt="Android API 24+">
  <img src="https://img.shields.io/badge/Kotlin-2.4-7F52FF" alt="Kotlin 2.4">
  <img src="https://img.shields.io/badge/Jetpack%20Compose-Material%203-4285F4" alt="Jetpack Compose Material 3">
</p>

ImageCraft Studio is a photo editing app for Android that works **fully offline on your
device**, with **on-device AI** built in — and optional cloud AI as an add-on. Your photos
are never flattened behind your back: every edit lives on layers you can toggle, mask,
reorder, and revisit.

## Features

- **Non-destructive layers** — add photo, AI-generated, or solid-color layers; reorder
  them and control opacity and blend modes (Multiply, Screen, Overlay, Soft Light,
  Darken, Lighten).
- **Mask brush** — hide or reveal parts of the active layer with adjustable size,
  hardness, and opacity; invert or clear the mask anytime.
- **Curves** — master/R/G/B tone curves with S-Curve, Matte Fade, and High Key presets,
  plus a histogram for reading your tones.
- **Adjustments & filters** — exposure, contrast, highlights, shadows, saturation,
  vibrance, warmth, tint, clarity, and vignette; filter presets such as Cinematic
  Teal & Orange, Kodak Warm, Fuji Velvet, Matte Editorial, and Monochrome Noir —
  including presets of your own.
- **Transform** — crop with free/1:1/4:5/3:4/16:9 ratios, flip horizontally/vertically, rotate.
- **Hybrid offline/online AI**
  - Remove backgrounds with ML Kit selfie segmentation (used for masks).
  - One-tap enhance and local retouching (clothes/hair) run instantly on-device.
  - **On-device Stable Diffusion** — download the curated SD 1.5 TFLite set (~1 GB) from
    the Model Hub's Image tab and generate images locally with LiteRT (MediaTek/Qualcomm
    NPU, GPU, or CPU — chosen automatically per device).
  - **Embedded SD server** — a loopback-only SD-compatible server runs inside the app,
    so prompt generation works with no external host.
  - **External SD servers** — connect your own SD WebUI / ComfyUI (LAN or USB) for neural
    inpainting and higher-fidelity generation.
  - **AI Model Hub (diffusion only)** — curated image models matched to your device,
    plus free Hugging Face browsing. Models are checked against your device's RAM, ABI,
    and storage before use.
  - On-device 2x/4x AI upscaling.
- **Hybrid cloud fallback** — when the device or downloaded model can't run generation
  locally, a signed-in session routes it to Cloud Gemini automatically. Signing in is
  always optional; offline tools keep working without it.
- **Live telemetry HUD + developer logs** — steps/sec, CPU, RAM, and GPU/thermal while
  generating (customizable presets, metrics, and position), plus a log panel in Settings.
- **In-app updates** — checks GitHub Releases on start (at most once a day) and when you
  return to the app, shows the changelog, and downloads the right per-ABI APK. You can
  also check manually in Settings.
- **Full-resolution export** to `Pictures/ImageCraft Studio` as PNG or JPEG.
- **6 languages** — English, Bahasa Indonesia, 中文 (简体), Русский, 日本語, Español.
- **4 interface styles × light/dark** — the default is *Senja Studio* (warm paper &
  terracotta), joined by Material Design 3 (dynamic color from your wallpaper),
  Minimalist Mono, and Classic Warm Paper.

## Try the sample photos

The app ships three sample photos so you can start editing without importing anything:

<p>
  <img src="app/src/main/res/drawable/img_sample_portrait.jpg" alt="Studio Portrait, bundled sample photo" width="220">
  <img src="app/src/main/res/drawable/img_sample_landscape.jpg" alt="Alpine Lake, bundled sample photo" width="220">
  <img src="app/src/main/res/drawable/img_sample_neon.jpg" alt="Cyber Rain Alley, bundled sample photo" width="220">
</p>

## Local build

Requirements: **JDK 17+** and the **Android SDK** (API 36.1 platform). Gradle is
bundled via the wrapper.

```bash
./gradlew :app:testDebugUnitTest   # unit tests
./gradlew :app:assembleDebug       # debug APK → app/build/outputs/apk/debug/
```

On a clean checkout, generate the debug keystore first (the debug signing config
points at `./debug.keystore`):

```bash
keytool -genkeypair -keystore debug.keystore -storepass android -keypass android \
  -alias androiddebugkey -keyalg RSA -keysize 2048 -validity 10000 \
  -dname "CN=Android Debug,O=Android,C=US"
```

A release build needs your own upload keystore (`KEYSTORE_PATH`, `STORE_PASSWORD`,
`KEY_PASSWORD` — see the `signingConfigs` block in `app/build.gradle.kts`):

```bash
./gradlew :app:assembleRelease     # signed release APK
```

Release builds are split per ABI (`app-arm64-v8a-release.apk`,
`app-armeabi-v7a-release.apk`), so each device only downloads the libraries it needs.

Without a keystore the release build fails on purpose, so no unsigned or
un-updatable release can ever slip out by accident.

Firebase/Google sign-in features additionally need a `google-services.json` from
your Firebase project at `app/google-services.json`. Without it the app still
builds and runs fully offline — sign-in simply stays unavailable.

## Privacy & offline mode

- The default mode is **100% offline**: no account, no photo uploads, no telemetry.
- The embedded SD server binds loopback only (`127.0.0.1`) and serves the app itself;
  the telemetry HUD/logs stay on-device in Settings.
  The `INTERNET` permission is only used by optional features — downloading models from
  Hugging Face or URLs you choose, and cloud AI if you sign in.
- Hugging Face tokens and personal Gemini API keys are stored **on this device only**,
  per signed-in Google account.
- Exports go to a regular Pictures folder; nothing is uploaded quietly.

## Project layout

```
app/src/main/java/com/example/
├── ui/screens        StudioHub, EditorWorkspace, AiModelHub, FirstRunWizard
├── ui/components     canvas, curves, layer/mask, adjust/AI panels
├── ui/theme          4 interface styles × light/dark (default: Senja Studio)
├── engine/image      layer compositor, curves/LUT, enhancer, upscaler, bg remover
├── engine/ai         diffusion model hub, embedded SD server, LiteRT engine, cloud clients
├── engine/update     in-app update checker (GitHub Releases)
├── data/local        Room (projects) + DataStore (preferences)
└── di                AppContainer (manual dependency assembly)
```

## License

Licensed under the [Apache License 2.0](LICENSE). This covers the project's own code;
third-party dependencies remain under their own licenses.
