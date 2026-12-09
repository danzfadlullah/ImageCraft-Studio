<p align="center">
  <img src="app/src/main/res/drawable-nodpi/ic_imagecraft_logo.png" alt="Logo ImageCraft Studio" width="112">
</p>

<h1 align="center">ImageCraft Studio</h1>

<p align="center">
  Studio edit foto Android yang hangat dan ramah — tanpa perlu internet untuk hal-hal terpenting.
  <br>
  Layer non-destruktif, kurva, dan AI on-device, dengan AI cloud opsional bila kamu ingin lebih.
</p>

<p align="center">
  <a href="README.md">English</a> | <strong>Bahasa Indonesia</strong> | <a href="README.es.md">Español</a> | <a href="README.ja.md">日本語</a> | <a href="README.ru.md">Русский</a> | <a href="README.zh-CN.md">简体中文</a>
</p>

<p align="center">
  </a>
  <img src="https://img.shields.io/badge/platform-Android%20API%2024%2B-3DDC84" alt="Android API 24+">
  <img src="https://img.shields.io/badge/Kotlin-2.4-7F52FF" alt="Kotlin 2.4">
  <img src="https://img.shields.io/badge/Jetpack%20Compose-Material%203-4285F4" alt="Jetpack Compose Material 3">
</p>

ImageCraft Studio adalah aplikasi penyunting foto untuk Android yang bisa dipakai
sepenuhnya **offline di perangkat**, dengan **AI on-device** bawaan — dan, bila kamu mau,
AI cloud opsional sebagai tambahan. Fotonya tidak pernah diubah paksa: semua suntingan
tersimpan sebagai layer yang bisa dihidupkan/dimatikan, di-masking, dan diurutkan ulang.

## Fitur

- **Layer non-destruktif** — tambah layer foto/gambar AI/latar warna, atur urutan, opacity,
  dan blend mode (Multiply, Screen, Overlay, Soft Light, Darken, Lighten).
- **Mask brush** — sembunyikan atau tampilkan bagian layer dengan ukuran, hardness, dan
  opacity yang bisa diatur; mask bisa dibalik atau dibersihkan.
- **Curves** — kurva tone master/R/G/B dengan preset S-Curve, Matte Fade, dan High Key,
  plus histogram untuk membaca sebaran tone.
- **Penyesuaian & filter** — exposure, contrast, highlights, shadows, saturation, vibrance,
  warmth, tint, clarity, vignette; preset filter seperti Cinematic Teal & Orange,
  Kodak Warm, Fuji Velvet, Matte Editorial, dan Monochrome Noir — termasuk preset buatanmu sendiri.
- **Transformasi** — crop dengan rasio bebas/1:1/4:5/3:4/16:9, flip horizontal/vertikal, rotasi.
- **AI hybrid offline/online**
  - Hapus latar belakang dengan segmentasi selfie ML Kit (dipakai untuk mask).
  - Sempurnakan foto 1 ketuk dan retouch lokal (baju/rambut) berjalan instan di perangkat.
  - **Stable Diffusion on-device** — unduh set TFLite SD 1.5 terkurasi (~1 GB) dari tab Image
    di Model Hub dan generate gambar secara lokal dengan LiteRT (NPU MediaTek/Qualcomm,
    GPU, atau CPU — dipilih otomatis per perangkat).
  - **Server SD embedded** — server kompatibel-SD khusus loopback berjalan di dalam aplikasi,
    jadi generate prompt bekerja tanpa host eksternal.
  - **Server SD eksternal** — hubungkan SD WebUI / ComfyUI milikmu sendiri (LAN/USB) untuk
    inpainting neural dan kualitas generate yang lebih tinggi.
  - **AI Model Hub (khusus difusi)** — model gambar terkurasi yang dipilihkan untuk perangkatmu,
    plus penjelajahan Hugging Face yang bebas. Model dicek kesesuaiannya dengan RAM, ABI, dan
    ruang perangkat sebelum dipakai.
  - Upscale AI di perangkat 2x/4x.
- **Fallback cloud hybrid** — bila perangkat atau model unduhan tidak bisa menjalankan generasi
  secara lokal, sesi yang sudah login otomatis mengarahkannya ke Cloud Gemini. Login selalu
  opsional; alat offline tetap berfungsi penuh tanpanya.
- **HUD telemetri live + log pengembang** — step/detik, CPU, RAM, dan GPU/termal saat generate
  (preset, metrik, dan posisi bisa dikustomisasi), plus panel log di Pengaturan.
- **Pembaruan dalam aplikasi** — memeriksa rilis GitHub saat aplikasi dibuka (maksimal sekali
  sehari) dan saat kembali ke aplikasi, menampilkan changelog, dan mengunduh APK per-ABI yang
  tepat. Bisa juga dicek manual di Pengaturan.
- **Ekspor resolusi penuh** ke `Pictures/ImageCraft Studio` sebagai PNG atau JPEG.
- **6 bahasa** — English, Bahasa Indonesia, 中文 (简体), Русский, 日本語, Español.
- **4 gaya antarmuka × terang/gelap** — defaultnya *Studio Senja* (kertas hangat &
  terracotta), ditambah Material Design 3 (warna dinamis mengikuti wallpaper),
  Minimalist Mono, dan Classic Warm Paper.

## Coba foto contohnya

Aplikasi membawa tiga foto contoh untuk langsung dicoba tanpa mengimpor apa pun:

<p>
  <img src="app/src/main/res/drawable/img_sample_portrait.jpg" alt="Potret studio, foto contoh bawaan" width="220">
  <img src="app/src/main/res/drawable/img_sample_landscape.jpg" alt="Danau Alpen, foto contoh bawaan" width="220">
  <img src="app/src/main/res/drawable/img_sample_neon.jpg" alt="Gang neon malam, foto contoh bawaan" width="220">
</p>

## Build lokal

Syarat: **JDK 17+** dan **Android SDK** (platform API 36.1). Gradle dibundel lewat wrapper.

```bash
./gradlew :app:testDebugUnitTest   # unit test
./gradlew :app:assembleDebug       # APK debug → app/build/outputs/apk/debug/
```

Di checkout bersih, buat dulu debug keystore (konfigurasi signing debug menunjuk ke
`./debug.keystore`):

```bash
keytool -genkeypair -keystore debug.keystore -storepass android -keypass android \
  -alias androiddebugkey -keyalg RSA -keysize 2048 -validity 10000 \
  -dname "CN=Android Debug,O=Android,C=US"
```

Build release butuh keystore upload sendiri (`KEYSTORE_PATH`, `STORE_PASSWORD`,
`KEY_PASSWORD` — lihat blok `signingConfigs` di `app/build.gradle.kts`):

```bash
./gradlew :app:assembleRelease     # APK release bertanda tangan
```

Build release terpisah per ABI (`app-arm64-v8a-release.apk`, `app-armeabi-v7a-release.apk`),
jadi setiap perangkat hanya mengunduh library yang dibutuhkannya.

Tanpa keystore, build release gagal dengan sengaja, supaya tidak ada rilis tanpa
tanda tangan yang tidak bisa diperbarui keluar secara tidak sengaja.

Fitur Firebase/masuk Google juga butuh `google-services.json` dari proyek Firebase-mu
di `app/google-services.json`. Tanpanya aplikasi tetap ter-build dan berjalan penuh
secara offline — masuk saja yang tidak tersedia.

## Privasi & mode offline

- Mode bawaan **100% offline**: tidak ada akun, tidak ada unggahan foto, tidak ada telemetri.
- Server SD embedded hanya terikat ke loopback (`127.0.0.1`) dan melayani aplikasi itu sendiri;
  HUD telemetri dan log tetap di perangkat di Pengaturan.
  Izin `INTERNET` hanya dipakai fitur opsional — mengunduh model dari Hugging Face/URL
  pilihanmu, dan AI cloud bila kamu masuk.
- Token Hugging Face dan API key Gemini pribadi tersimpan **di perangkat saja**,
  per akun Google yang sedang masuk.
- Ekspor masuk ke folder Pictures biasa; tidak ada unggahan diam-diam.

## Struktur proyek ringkas

```
app/src/main/java/com/example/
├── ui/screens        StudioHub, EditorWorkspace, AiModelHub, FirstRunWizard
├── ui/components     canvas, curves, layer/mask, adjust/AI panels
├── ui/theme          4 gaya tema × terang/gelap (default: Studio Senja)
├── engine/image      kompositor layer, kurva/LUT, enhancer, upscaler, bg remover
├── engine/ai         hub model difusi, server SD embedded, engine LiteRT, klien cloud
├── engine/update     pemeriksa pembaruan dalam aplikasi (GitHub Releases)
├── data/local        Room (proyek) + DataStore (preferensi)
└── di                AppContainer (perakitan dependensi manual)
```

## Lisensi

Berlisensi [Apache License 2.0](LICENSE). Lisensi ini mencakup kode proyek ini sendiri;
dependensi pihak ketiga tetap berada di bawah lisensi masing-masing.
