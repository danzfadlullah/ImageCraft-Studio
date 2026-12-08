<p align="center">
  <img src="app/src/main/res/drawable-nodpi/ic_imagecraft_logo.png" alt="ImageCraft Studio 标志" width="112">
</p>

<h1 align="center">ImageCraft Studio</h1>

<p align="center">
  一款温暖亲切的 Android 照片编辑工作室——最重要的事，无需联网也能完成。
  <br>
  非破坏性图层、曲线与端侧 AI，并可选云端 AI 按需增强。
</p>

<p align="center">
  <a href="README.md">English</a> | <a href="README.id.md">Bahasa Indonesia</a> | <a href="README.es.md">Español</a> | <a href="README.ja.md">日本語</a> | <a href="README.ru.md">Русский</a> | <strong>简体中文</strong>
</p>

<p align="center">
  <a href="https://github.com/danzfadlullah/ImageCraft-Studio/actions/workflows/build.yml">
    <img src="https://github.com/danzfadlullah/ImageCraft-Studio/actions/workflows/build.yml/badge.svg" alt="构建状态">
  </a>
  <img src="https://img.shields.io/badge/platform-Android%20API%2024%2B-3DDC84" alt="Android API 24+">
  <img src="https://img.shields.io/badge/Kotlin-2.4-7F52FF" alt="Kotlin 2.4">
  <img src="https://img.shields.io/badge/Jetpack%20Compose-Material%203-4285F4" alt="Jetpack Compose Material 3">
</p>

ImageCraft Studio 是一款 Android 照片编辑应用，可在**设备上完全离线**使用，内置**端侧 AI**——
如你所愿，也可附加可选的云端 AI。你的照片不会被擅自压平：每一处编辑都保存在图层中，
可开关、蒙版、重排，随时回看。

## 功能

- **非破坏性图层** — 添加照片、AI 生成图或纯色图层；调整顺序、不透明度与混合模式
  （Multiply、Screen、Overlay、Soft Light、Darken、Lighten）。
- **蒙版画笔** — 以可调大小、硬度与不透明度隐藏或显示活动图层部分；可反转或清除蒙版。
- **曲线** — 主通道/R/G/B 曲线，含 S-Curve、Matte Fade、High Key 预设，并带直方图辅助判断影调。
- **调整与滤镜** — 曝光、对比度、高光、阴影、饱和度、鲜明度、色温、色调、清晰度、暗角；
  预设含 Cinematic Teal & Orange、Kodak Warm、Fuji Velvet、Matte Editorial、Monochrome Noir，
  也可保存你自己的预设。
- **变换** — 自由/1:1/4:5/3:4/16:9 比例裁剪、水平/垂直翻转、旋转。
- **默认离线，端侧 AI**
  - ML Kit 自拍分割实现背景移除。
  - 一键增强、本地润饰与内置的程序化提示生图引擎。
  - **AI 模型中心** — 从 Hugging Face 搜索安装模型，导入本地模型文件
    （`.litertlm`、`.task`、`.gguf`），或连接你自己的本地服务器
    （Ollama / llama.cpp、SD WebUI / ComfyUI）。使用前会按设备的内存、ABI 与空间做适配检查。
  - 设备端 2x/4x AI 超分，并带前后对比滑杆。
- **可选云端 AI（非必需）** — 使用 Google 登录 Firebase AI，或按账号保存你自己的 Gemini API 密钥
  （仅私密保存在本机）。不登录时，所有离线工具依然完整可用。
- **全分辨率导出** 为 PNG 或 JPEG，保存至 `Pictures/ImageCraft Studio`。
- **6 种语言** — English、Bahasa Indonesia、中文（简体）、Русский、日本語、Español。
- **4 种界面风格 × 浅色/深色** — 默认 *Studio Senja*（暖纸色与陶土色），另有 Material Design 3
  （随壁纸取色的动态配色）、Minimalist Mono 与 Classic Warm Paper。

## 试试示例照片

应用内置三张示例照片，无需导入任何内容即可上手编辑：

<p>
  <img src="app/src/main/res/drawable/img_sample_portrait.jpg" alt="影棚人像，内置示例照片" width="220">
  <img src="app/src/main/res/drawable/img_sample_landscape.jpg" alt="高山湖泊，内置示例照片" width="220">
  <img src="app/src/main/res/drawable/img_sample_neon.jpg" alt="雨夜霓虹巷，内置示例照片" width="220">
</p>

## 本地构建

环境要求：**JDK 17+** 与 **Android SDK**（API 36.1 平台）。Gradle 通过 wrapper 自带。

```bash
./gradlew :app:testDebugUnitTest   # 单元测试
./gradlew :app:assembleDebug       # 调试 APK → app/build/outputs/apk/debug/
```

在干净的克隆中，请先生成调试密钥库（调试签名配置指向 `./debug.keystore`，CI 会自动生成）：

```bash
keytool -genkeypair -keystore debug.keystore -storepass android -keypass android \
  -alias androiddebugkey -keyalg RSA -keysize 2048 -validity 10000 \
  -dname "CN=Android Debug,O=Android,C=US"
```

发布构建需要你自己的上传密钥库（`KEYSTORE_PATH`、`STORE_PASSWORD`、`KEY_PASSWORD`——
见 `app/build.gradle.kts` 的 `signingConfigs`）：

```bash
./gradlew :app:assembleRelease     # 已签名发布 APK
./gradlew :app:bundleRelease       # 适用于 Play 商店的 AAB
```

没有密钥库时发布构建会刻意失败，以免误发未签名或不可更新的版本。

Firebase/Google 登录功能还需要在 `app/google-services.json` 放置你 Firebase 项目的
`google-services.json`。缺少时应用仍可完整离线构建与运行，仅登录不可用。

## CI/CD 与发布（GitHub Actions）

工作流 [`build.yml`](.github/workflows/build.yml)：

- **推送至 `main`、拉取请求、手动触发** → 运行单元测试并构建调试 APK，上传为工作流工件。
- **推送版本标签 `v*`（如 `v1.0.0`）** → 构建成功后，同一工作流为该标签创建
  **GitHub Release** 并附上构建产物。
  - 若已配置密钥库机密（`KEYSTORE_BASE64`、`STORE_PASSWORD`、`KEY_PASSWORD`），
    发布含签名 APK + AAB。
  - 若未配置，发布含 CI 构建 APK（调试签名），且发布说明会明确标注——准备好发布
    Play 商店版本时再启用这三个机密。
- **VirusTotal 扫描与研判** — 当设置了 `VIRUSTOTAL_API_KEY` 机密时，每个发布工件都会在
  创建 GitHub Release 前上传至 VirusTotal 扫描
  （[scripts/virustotal_scan.py](scripts/virustotal_scan.py)），且只有每个文件在 VirusTotal
  页面上的链接会写入发布说明（检出计数不在发布页面展示，仅保留在工作流日志中）。
  随后对检出结果进行研判：疑似**误报**（通用/启发式名称，无权威引擎一致结论）的，
  在链接旁说明研判结论后继续发布；疑似**真实威胁**（有权威引擎佐证的具体恶意软件名称）的，
  **取消发布**，并将源码审计报告附加到失败的工作流运行中。
  你可从 VirusTotal 账户页获取免费 API 密钥并添加为仓库机密。未配置密钥时扫描会跳过并给出
  警告，发布说明也会标注未扫描。

创建发布标签前，请先在 `app/build.gradle.kts` 中提升 `versionCode` 与 `versionName`，然后：

```bash
git tag v1.1.0 && git push origin v1.1.0
```

## 隐私与离线模式

- 默认模式 **100% 离线**：无需账号、不上传照片、没有遥测。`INTERNET` 权限仅用于可选功能——
  从 Hugging Face 或你选定的 URL 下载模型，以及登录后的云端 AI。
- Hugging Face 令牌与个人 Gemini API 密钥**仅保存在本设备**上，按已登录的 Google 账号隔离。
- 导出文件进入常规 Pictures 文件夹；不会有任何静默上传。

## 项目结构

```
app/src/main/java/com/example/
├── ui/screens        StudioHub, EditorWorkspace, AiModelHub, FirstRunWizard
├── ui/components     canvas, curves, layer/mask, adjust/AI panels
├── ui/theme          4 种界面风格 × 浅色/深色（默认：Studio Senja）
├── engine/image      图层合成器、曲线/LUT、增强、超分、背景移除
├── engine/ai         模型中心、本地 LLM 运行器、本地扩散与云端客户端
├── data/local        Room（项目）+ DataStore（偏好）
└── di                AppContainer（手动依赖组装）
```

## 许可证

以 [Apache License 2.0](LICENSE) 授权。涵盖本项目自身代码；第三方依赖仍遵循各自许可证。
