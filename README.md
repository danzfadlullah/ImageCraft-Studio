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
  <a href="https://github.com/danzfadlullah/ImageCraft-Studio/actions/workflows/build.yml">
    <img src="https://github.com/danzfadlullah/ImageCraft-Studio/actions/workflows/build.yml/badge.svg" alt="Build status">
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
- **Offline by default, AI on-device**
  - Remove backgrounds with ML Kit selfie segmentation.
  - One-tap enhance, local retouching, and a built-in procedural prompt-to-image engine.
  - **AI Model Hub** — discover and install models from Hugging Face, import local model
    files (`.litertlm`, `.task`, `.gguf`), or connect your own local server
    (Ollama / llama.cpp, SD WebUI / ComfyUI). Models are checked against your device's
    RAM, ABI, and storage before use.
  - On-device 2x/4x AI upscaling, with a before/after comparison slider.
- **Optional cloud AI (never required)** — sign in with Google to use Firebase AI, or
  save your own Gemini API key per account (stored privately on-device). Without signing
  in, every offline tool keeps working in full.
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
points at `./debug.keystore` — CI does this automatically):

```bash
keytool -genkeypair -keystore debug.keystore -storepass android -keypass android \
  -alias androiddebugkey -keyalg RSA -keysize 2048 -validity 10000 \
  -dname "CN=Android Debug,O=Android,C=US"
```

A release build needs your own upload keystore (`KEYSTORE_PATH`, `STORE_PASSWORD`,
`KEY_PASSWORD` — see the `signingConfigs` block in `app/build.gradle.kts`):

```bash
./gradlew :app:assembleRelease     # signed release APK
./gradlew :app:bundleRelease       # AAB for the Play Store
```

Without a keystore the release build fails on purpose, so no unsigned or
un-updatable release can ever slip out by accident.

Firebase/Google sign-in features additionally need a `google-services.json` from
your Firebase project at `app/google-services.json`. Without it the app still
builds and runs fully offline — sign-in simply stays unavailable.

## CI/CD & releases (GitHub Actions)

The [`build.yml`](.github/workflows/build.yml) workflow:

- **Push to `main`, pull requests, manual dispatch** → runs the unit tests, builds a
  debug APK, and uploads it as a workflow artifact.
- **Push a version tag `v*` (e.g. `v1.0.0`)** → after the build succeeds, the same
  workflow creates a **GitHub Release** for that tag with the built artifacts attached.
  - If the keystore secrets are configured (`KEYSTORE_BASE64`, `STORE_PASSWORD`,
    `KEY_PASSWORD`), the release contains the signed release APK + AAB.
  - If they are not, the release contains the CI-built APK (debug-signed) and says so
    in the release body — add the three secrets when you are ready for a
    Play-Store-ready release.

- **VirusTotal scan & assessment** — when the `VIRUSTOTAL_API_KEY` secret is set,
  every release artifact is uploaded to VirusTotal
  ([scripts/virustotal_scan.py](scripts/virustotal_scan.py)) before the GitHub
  Release is created, and only a link to each file's VirusTotal page goes into
  the release body (detection counts stay in the workflow log). Detections are
  then assessed: a likely **false positive** (generic/heuristic names, no
  established-engine agreement) is explained next to its link and the release
  proceeds; a suspected **real threat** (specific malware names corroborated by
  established engines) **cancels the release** and attaches a source-code audit
  report to the failed run. Get a free API key from your VirusTotal account
  page and add it as a repository secret. Without the key, the scan is skipped
  with a warning and the release body is stamped as unscanned.

Before tagging a release, bump `versionCode` and `versionName` in
`app/build.gradle.kts`, then:

```bash
git tag v1.1.0 && git push origin v1.1.0
```

## Privacy & offline mode

- The default mode is **100% offline**: no account, no photo uploads, no telemetry.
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
├── engine/ai         model hub, local LLM runner, local-diffusion & cloud clients
├── data/local        Room (projects) + DataStore (preferences)
└── di                AppContainer (manual dependency assembly)
```

## License

Licensed under the [Apache License 2.0](LICENSE). This covers the project's own code;
third-party dependencies remain under their own licenses.
