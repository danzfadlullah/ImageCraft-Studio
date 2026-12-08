<p align="center">
  <img src="app/src/main/res/drawable-nodpi/ic_imagecraft_logo.png" alt="ImageCraft Studio ロゴ" width="112">
</p>

<h1 align="center">ImageCraft Studio</h1>

<p align="center">
  あたたかく、やさしい Android 写真編集スタジオ。大事な作業はインターネットなしで完結します。
  <br>
  非破壊レイヤー、カーブ、オンデバイス AI。必要なら任意のクラウド AI も追加できます。
</p>

<p align="center">
  <a href="README.md">English</a> | <a href="README.id.md">Bahasa Indonesia</a> | <a href="README.es.md">Español</a> | <strong>日本語</strong> | <a href="README.ru.md">Русский</a> | <a href="README.zh-CN.md">简体中文</a>
</p>

<p align="center">
  <a href="https://github.com/danzfadlullah/ImageCraft-Studio/actions/workflows/build.yml">
    <img src="https://github.com/danzfadlullah/ImageCraft-Studio/actions/workflows/build.yml/badge.svg" alt="ビルドステータス">
  </a>
  <img src="https://img.shields.io/badge/platform-Android%20API%2024%2B-3DDC84" alt="Android API 24+">
  <img src="https://img.shields.io/badge/Kotlin-2.4-7F52FF" alt="Kotlin 2.4">
  <img src="https://img.shields.io/badge/Jetpack%20Compose-Material%203-4285F4" alt="Jetpack Compose Material 3">
</p>

ImageCraft Studio は **デバイス上で完全にオフライン** で使える Android 向け写真編集アプリです。
**オンデバイス AI** を標準搭載し、任意のクラウド AI を追加することもできます。
写真が勝手にフラット化されることはありません。すべての編集は、表示を切り替えたり、
マスクしたり、並べ替えたりできるレイヤーとして残ります。

## 機能

- **非破壊レイヤー** — 写真、AI 生成画像、単色レイヤーを追加し、順序・不透明度・
  ブレンドモード（Multiply、Screen、Overlay、Soft Light、Darken、Lighten）を制御できます。
- **マスクブラシ** — サイズ・硬さ・不透明度を調整して、アクティブレイヤーの一部を隠したり
  表示したりできます。マスクの反転やクリアも可能です。
- **カーブ** — マスター/R/G/B のトーンカーブに S-Curve、Matte Fade、High Key プリセットと、
  トーンの分布を読むためのヒストグラムを備えています。
- **調整とフィルター** — 露出、コントラスト、ハイライト、シャドウ、彩度、鮮やかさ、
  色温度、色かぶり、明瞭度、ビネット。Cinematic Teal & Orange、Kodak Warm、Fuji Velvet、
  Matte Editorial、Monochrome Noir などのプリセットに加え、自分のプリセットも保存できます。
- **変換** — 自由/1:1/4:5/3:4/16:9 の比率でクロップ、水平・垂直フリップ、回転。
- **既定はオフライン、オンデバイス AI**
  - ML Kit のセルフィーセグメンテーションで背景を除去。
  - ワンタップ補正、ローカルレタッチ、同梱の手続き型プロンプト・トゥ・イメージエンジン。
  - **AI モデルハブ** — Hugging Face からモデルを検索・インストールしたり、ローカル
    モデルファイル（`.litertlm`、`.task`、`.gguf`）をインポートしたり、自分のローカル
    サーバー（Ollama / llama.cpp、SD WebUI / ComfyUI）に接続したりできます。使用前に
    RAM・ABI・空き容量との適合性をチェックします。
  - デバイス上での AI アップスケール 2x/4x（ビフォア・アフター比較スライダー付き）。
- **任意のクラウド AI（必須ではありません）** — Google でサインインして Firebase AI を使うか、
  アカウントごとに自分の Gemini API キーを保存できます（デバイス上に非公開で保存）。
  サインインしなくても、オフライン機能はすべて完全動作します。
- **フル解像度書き出し** — PNG または JPEG で `Pictures/ImageCraft Studio` へ。
- **6 言語** — English、Bahasa Indonesia、中文 (简体)、Русский、日本語、Español。
- **4 つのインターフェース × ライト/ダーク** — 既定は *Studio Senja*（温かみのある紙と
  テラコッタ）。ほかに Material Design 3（壁紙色のダイナミックカラー）、Minimalist Mono、
  Classic Warm Paper。

## サンプル写真を試す

アプリには、インポートなしでそのまま編集を始められるサンプル写真が 3 枚同梱されています。

<p>
  <img src="app/src/main/res/drawable/img_sample_portrait.jpg" alt="スタジオポートレート（同梱サンプル）" width="220">
  <img src="app/src/main/res/drawable/img_sample_landscape.jpg" alt="アルペン湖（同梱サンプル）" width="220">
  <img src="app/src/main/res/drawable/img_sample_neon.jpg" alt="雨のネオン路地（同梱サンプル）" width="220">
</p>

## ローカルビルド

要件: **JDK 17+** と **Android SDK**（API 36.1 プラットフォーム）。Gradle はラッパー同梱です。

```bash
./gradlew :app:testDebugUnitTest   # ユニットテスト
./gradlew :app:assembleDebug       # デバッグ APK → app/build/outputs/apk/debug/
```

クリーンなクローンでは、まずデバッグ用キーストアを作成してください（デバッグ署名設定は
`./debug.keystore` を指します。CI では自動生成されます）。

```bash
keytool -genkeypair -keystore debug.keystore -storepass android -keypass android \
  -alias androiddebugkey -keyalg RSA -keysize 2048 -validity 10000 \
  -dname "CN=Android Debug,O=Android,C=US"
```

リリースビルドには自分のアップロード用キーストアが必要です（`KEYSTORE_PATH`、
`STORE_PASSWORD`、`KEY_PASSWORD` — `app/build.gradle.kts` の `signingConfigs` を参照）。

```bash
./gradlew :app:assembleRelease     # 署名済みリリース APK
./gradlew :app:bundleRelease       # Play Store 用 AAB
```

キーストアがない場合、リリースビルドは意図的に失敗します。署名なしや更新不能な
リリースが誤って出るのを防ぐためです。

Firebase / Google サインイン機能には、Firebase プロジェクトの `google-services.json` が
`app/google-services.json` に必要です。なくてもアプリは完全にオフラインでビルド・動作し、
サインインだけが利用不可になるだけです。

## CI/CD とリリース（GitHub Actions）

[`build.yml`](.github/workflows/build.yml) ワークフロー:

- **`main` への push、プルリクエスト、手動 dispatch** → ユニットテストを実行し、
  デバッグ APK をビルドして *workflow artifact* としてアップロードします。
- **バージョンタグ `v*` の push（例: `v1.0.0`）** → ビルド後に同じワークフローが
  そのタグの **GitHub Release** を作成し、ビルド成果物を添付します。
  - キーストアのシークレットが設定されていれば（`KEYSTORE_BASE64`、`STORE_PASSWORD`、
    `KEY_PASSWORD`）、リリースには署名済み APK + AAB が含まれます。
  - 設定されていなければ、CI ビルドの APK（デバッグ署名）が含まれ、リリースノートに
    その旨が明記されます。Play Store 対応リリースにする準備ができたら 3 つのシークレットを設定してください。
- **VirusTotal スキャンと評価** — `VIRUSTOTAL_API_KEY` シークレットが設定されると、
  GitHub Release の作成前にすべてのリリース成果物を VirusTotal にアップロードして
  スキャンし（[scripts/virustotal_scan.py](scripts/virustotal_scan.py)）、各ファイルの
  VirusTotal ページへのリンクのみをリリースボディに記載します
  （検出数はリリースページには表示されず、ワークフローログにのみ残ります）。
  検出結果は評価されます。**誤検知の可能性が高い**場合（汎用/ヒューリスティックな名前で、
  定評あるエンジンの一致がない）はリンクの横にその旨を説明してリリースを続け、
  **実際の脅威が疑われる**場合（定評あるエンジンが裏付ける具体的なマルウェア名）は
  **リリースをキャンセル**し、失敗した run にソースコード監査レポートを添付します。
  VirusTotal アカウントページで無料 API キーを取得し、リポジトリシークレットとして追加してください。
  キーがなければスキャンは警告つきでスキップされ、リリースボディに未スキャンである旨が記載されます。

リリースタグを作る前に、`app/build.gradle.kts` の `versionCode` と `versionName` を上げてから:

```bash
git tag v1.1.0 && git push origin v1.1.0
```

## プライバシーとオフライン

- 既定モードは **100% オフライン**です。アカウントなし、写真のアップロードなし、テレメトリなし。
  `INTERNET` 権限は任意機能（Hugging Face や選択した URL からのモデル取得、サインイン時の
  クラウド AI）でのみ使われます。
- Hugging Face トークンと個人の Gemini API キーは、サインイン中の Google アカウントごとに
  **このデバイス内だけ** に保存されます。
- 書き出しは通常の Pictures フォルダに入ります。勝手なアップロードはありません。

## プロジェクト構成

```
app/src/main/java/com/example/
├── ui/screens        StudioHub, EditorWorkspace, AiModelHub, FirstRunWizard
├── ui/components     canvas, curves, layer/mask, adjust/AI panels
├── ui/theme          4 つのインターフェース × ライト/ダーク（既定: Studio Senja）
├── engine/image      レイヤーコンポジター、カーブ/LUT、補正、アップスケーラー、背景除去
├── engine/ai         モデルハブ、ローカル LLM ランナー、ローカル拡散 & クラウドクライアント
├── data/local        Room（プロジェクト）+ DataStore（設定）
└── di                AppContainer（手動 DI）
```

## ライセンス

[Apache License 2.0](LICENSE) でライセンスされています。これはプロジェクト自身のコードに
適用され、サードパーティの依存関係はそれぞれのライセンスに従います。
