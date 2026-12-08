<p align="center">
  <img src="app/src/main/res/drawable-nodpi/ic_imagecraft_logo.png" alt="Логотип ImageCraft Studio" width="112">
</p>

<h1 align="center">ImageCraft Studio</h1>

<p align="center">
  Дружелюбная студия редактирования фото для Android — интернет не нужен для самого главного.
  <br>
  Неразрушающие слои, кривые и ИИ на устройстве, с необязательным облачным ИИ по желанию.
</p>

<p align="center">
  <a href="README.md">English</a> | <a href="README.id.md">Bahasa Indonesia</a> | <a href="README.es.md">Español</a> | <a href="README.ja.md">日本語</a> | <strong>Русский</strong> | <a href="README.zh-CN.md">简体中文</a>
</p>

<p align="center">
  <a href="https://github.com/danzfadlullah/ImageCraft-Studio/actions/workflows/build.yml">
    <img src="https://github.com/danzfadlullah/ImageCraft-Studio/actions/workflows/build.yml/badge.svg" alt="Статус сборки">
  </a>
  <img src="https://img.shields.io/badge/platform-Android%20API%2024%2B-3DDC84" alt="Android API 24+">
  <img src="https://img.shields.io/badge/Kotlin-2.4-7F52FF" alt="Kotlin 2.4">
  <img src="https://img.shields.io/badge/Jetpack%20Compose-Material%203-4285F4" alt="Jetpack Compose Material 3">
</p>

ImageCraft Studio — приложение для редактирования фото на Android, которое работает
**полностью офлайн на вашем устройстве** со встроенным **ИИ на устройстве** — и, если хотите,
необязательным облачным ИИ вдобавок. Фотографии никогда не сводятся насильно: каждая правка
живёт на слоях, которые можно включать и выключать, маскировать, переупорядочивать и пересматривать.

## Возможности

- **Неразрушающие слои** — добавляйте слои фото, сгенерированных ИИ изображений или заливки;
  меняйте порядок, прозрачность и режимы смешивания (Multiply, Screen, Overlay, Soft Light,
  Darken, Lighten).
- **Кисть маски** — скрывайте или показывайте части активного слоя с настройкой размера,
  жёсткости и прозрачности; маску можно инвертировать или очистить.
- **Кривые** — тональные кривые мастер/R/G/B с пресетами S-Curve, Matte Fade и High Key,
  а также гистограмма для чтения тонов.
- **Настройки и фильтры** — экспозиция, контраст, света, тени, насыщенность, сочность,
  теплота, оттенок, чёткость, виньетка; пресеты фильтров Cinematic Teal & Orange, Kodak Warm,
  Fuji Velvet, Matte Editorial и Monochrome Noir — включая ваши собственные.
- **Трансформация** — обрезка с соотношениями свободное/1:1/4:5/3:4/16:9, отражение по
  горизонтали/вертикали, поворот.
- **По умолчанию офлайн, ИИ на устройстве**
  - Удаление фона с помощью селфи-сегментации ML Kit.
  - Улучшение фото в одно касание, локальная ретушь и встроенный процедурный движок
    «текст в изображение».
  - **AI Model Hub** — находите и устанавливайте модели с Hugging Face, импортируйте
    локальные файлы моделей (`.litertlm`, `.task`, `.gguf`) или подключайте собственный
    локальный сервер (Ollama / llama.cpp, SD WebUI / ComfyUI). Модели проверяются на
    соответствие RAM, ABI и свободному месту устройства перед использованием.
  - Апскейл ИИ 2x/4x на устройстве со слайдером «до/после».
- **Необязательный облачный ИИ (не требуется)** — войдите через Google для Firebase AI или
  сохраните собственный ключ API Gemini для каждого аккаунта (хранится приватно на устройстве).
  Без входа все офлайн-инструменты продолжают полностью работать.
- **Экспорт в полном разрешении** в `Pictures/ImageCraft Studio` в форматах PNG или JPEG.
- **6 языков** — English, Bahasa Indonesia, 中文 (简体), Русский, 日本語, Español.
- **4 стиля интерфейса × светлая/тёмная тема** — по умолчанию *Studio Senja* (тёплая бумага
  и терракота), а также Material Design 3 (динамический цвет из обоев), Minimalist Mono и
  Classic Warm Paper.

## Попробуйте примеры фото

В приложении есть три примера фото, чтобы начать редактировать сразу, ничего не импортируя:

<p>
  <img src="app/src/main/res/drawable/img_sample_portrait.jpg" alt="Студийный портрет, встроенный пример" width="220">
  <img src="app/src/main/res/drawable/img_sample_landscape.jpg" alt="Альпийское озеро, встроенный пример" width="220">
  <img src="app/src/main/res/drawable/img_sample_neon.jpg" alt="Неоновый дождливый переулок, встроенный пример" width="220">
</p>

## Локальная сборка

Требования: **JDK 17+** и **Android SDK** (платформа API 36.1). Gradle поставляется через wrapper.

```bash
./gradlew :app:testDebugUnitTest   # модульные тесты
./gradlew :app:assembleDebug       # отладочный APK → app/build/outputs/apk/debug/
```

В чистом клоне сначала создайте отладочное хранилище ключей (отладочная подпись ссылается на
`./debug.keystore` — CI делает это автоматически):

```bash
keytool -genkeypair -keystore debug.keystore -storepass android -keypass android \
  -alias androiddebugkey -keyalg RSA -keysize 2048 -validity 10000 \
  -dname "CN=Android Debug,O=Android,C=US"
```

Для релизной сборки нужен ваш собственный ключ загрузки (`KEYSTORE_PATH`, `STORE_PASSWORD`,
`KEY_PASSWORD` — см. блок `signingConfigs` в `app/build.gradle.kts`):

```bash
./gradlew :app:assembleRelease     # подписанный релизный APK
./gradlew :app:bundleRelease       # AAB для Play Store
```

Без хранилища ключей релизная сборка намеренно завершается с ошибкой, чтобы случайно
не выпустить неподписанный или необновляемый релиз.

Для функций Firebase/входа через Google дополнительно нужен `google-services.json` из вашего
проекта Firebase в `app/google-services.json`. Без него приложение по-прежнему собирается и
полностью работает офлайн — просто становится недоступным вход.

## CI/CD и релизы (GitHub Actions)

Workflow [`build.yml`](.github/workflows/build.yml):

- **Push в `main`, pull request, ручной dispatch** → модульные тесты и отладочный APK,
  который загружается как *workflow artifact*.
- **Push тега версии `v*` (например, `v1.0.0`)** → после сборки тот же workflow создаёт
  **GitHub Release** для этого тега с собранными артефактами.
  - Если секреты хранилища ключей настроены (`KEYSTORE_BASE64`, `STORE_PASSWORD`,
    `KEY_PASSWORD`), релиз содержит подписанные APK + AAB.
  - Если нет — APK сборки CI (подписан отладочным ключом), и в описании релиза это прямо
    указано: включите все три секрета, когда будете готовы к релизу для Play Store.
- **Сканирование и оценка VirusTotal** — когда задан секрет `VIRUSTOTAL_API_KEY`,
  каждый релизный артефакт загружается в VirusTotal
  ([scripts/virustotal_scan.py](scripts/virustotal_scan.py)) до создания GitHub Release,
  а в тело релиза записываются только ссылки на страницу каждого файла в VirusTotal
  (числа обнаружений не показываются на странице релиза и остаются в логе workflow).
  Далее обнаружения оцениваются: вероятный **ложноположительный результат** (общие/
  эвристические имена без согласия авторитетных движков) объясняется рядом со ссылкой,
  и релиз продолжается; подозрение на **реальную угрозу** (конкретные имена вредоносного
  ПО, подтверждённые авторитетными движками) **отменяет релиз** и прикладывает к
  неудавшемуся запуску отчёт аудита исходного кода. Бесплатный ключ API можно получить
  на странице аккаунта VirusTotal и добавить как секрет репозитория. Без ключа
  сканирование пропускается с предупреждением, а тело релиза помечается как несканированное.

Перед созданием релизного тега поднимите `versionCode` и `versionName` в
`app/build.gradle.kts`, затем:

```bash
git tag v1.1.0 && git push origin v1.1.0
```

## Конфиденциальность и офлайн-режим

- Режим по умолчанию — **полностью офлайн**: без аккаунта, без загрузки фото, без телеметрии.
  Разрешение `INTERNET` используется только необязательными функциями — загрузкой моделей
  с Hugging Face или выбранных вами URL и облачным ИИ при входе.
- Токены Hugging Face и личные ключи API Gemini хранятся **только на этом устройстве**,
  для каждого вошедшего аккаунта Google.
- Экспорт попадает в обычную папку Pictures; ничего не загружается тайно.

## Структура проекта

```
app/src/main/java/com/example/
├── ui/screens        StudioHub, EditorWorkspace, AiModelHub, FirstRunWizard
├── ui/components     canvas, curves, layer/mask, adjust/AI panels
├── ui/theme          4 стиля интерфейса × светлая/тёмная тема (по умолчанию: Studio Senja)
├── engine/image      композитор слоёв, кривые/LUT, улучшайзер, апскейлер, удаление фона
├── engine/ai         центр моделей, локальный запуск LLM, клиенты локальной диффузии и облака
├── data/local        Room (проекты) + DataStore (настройки)
└── di                AppContainer (ручная сборка зависимостей)
```

## Лицензия

Лицензировано по [Apache License 2.0](LICENSE). Лицензия распространяется на собственный
код проекта; зависимости третьих сторон остаются под своими лицензиями.
