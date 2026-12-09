<p align="center">
  <img src="app/src/main/res/drawable-nodpi/ic_imagecraft_logo.png" alt="Logotipo de ImageCraft Studio" width="112">
</p>

<h1 align="center">ImageCraft Studio</h1>

<p align="center">
  Un estudio de edición de fotos para Android, cálido y amable, sin necesidad de internet para lo esencial.
  <br>
  Capas no destructivas, curvas e IA en el dispositivo, con IA en la nube opcional cuando quieras más.
</p>

<p align="center">
  <a href="README.md">English</a> | <a href="README.id.md">Bahasa Indonesia</a> | <strong>Español</strong> | <a href="README.ja.md">日本語</a> | <a href="README.ru.md">Русский</a> | <a href="README.zh-CN.md">简体中文</a>
</p>

<p align="center">
  </a>
  <img src="https://img.shields.io/badge/platform-Android%20API%2024%2B-3DDC84" alt="Android API 24+">
  <img src="https://img.shields.io/badge/Kotlin-2.4-7F52FF" alt="Kotlin 2.4">
  <img src="https://img.shields.io/badge/Jetpack%20Compose-Material%203-4285F4" alt="Jetpack Compose Material 3">
</p>

ImageCraft Studio es una aplicación de edición de fotos para Android que funciona
**completamente sin conexión en tu dispositivo**, con **IA integrada en el dispositivo** —
y, si quieres, IA en la nube opcional como complemento. Tus fotos nunca se aplanan a tus
espaldas: cada edición vive en capas que puedes mostrar u ocultar, enmascarar,
reordenar y revisar.

## Características

- **Capas no destructivas** — añade capas de foto, imagen generada por IA o color sólido;
  reordénalas y controla la opacidad y los modos de fusión (Multiply, Screen, Overlay,
  Soft Light, Darken, Lighten).
- **Pincel de máscara** — oculta o revela partes de la capa activa con tamaño, dureza y
  opacidad ajustables; invierte o borra la máscara cuando quieras.
- **Curvas** — curvas de tono maestro/R/G/B con preajustes S-Curve, Matte Fade y High Key,
  más un histograma para leer tus tonos.
- **Ajustes y filtros** — exposición, contraste, luces, sombras, saturación, vibración,
  calidez, tinte, claridad y viñeta; preajustes como Cinematic Teal & Orange, Kodak Warm,
  Fuji Velvet, Matte Editorial y Monochrome Noir, incluidos los tuyos propios.
- **Transformación** — recorte con proporciones libre/1:1/4:5/3:4/16:9, volteo horizontal/
  vertical y rotación.
- **IA híbrida sin conexión/con nube**
  - Elimina fondos con segmentación selfie de ML Kit (para máscaras).
  - Mejora con 1 toque y retoque local (ropa/pelo) instantáneos en el dispositivo.
  - **Stable Diffusion en el dispositivo** — descarga el conjunto SD 1.5 TFLite curado (~1 GB)
    desde la pestaña Imagen del Centro de modelos y genera imágenes localmente con LiteRT
    (NPU MediaTek/Qualcomm, GPU o CPU, elegido automáticamente por dispositivo).
  - **Servidor SD integrado** — un servidor compatible con SD solo-loopback corre dentro de la
    app, así que la generación por prompt funciona sin host externo.
  - **Servidores SD externos** — conecta tu SD WebUI / ComfyUI (LAN o USB) para inpainting neural.
  - **Centro de modelos (solo difusión)** — modelos de imagen curados según tu dispositivo, más
    navegación libre en Hugging Face, comprobados contra RAM, ABI y espacio antes de usarse.
  - Escalado por IA en el dispositivo 2x/4x.
- **Reserva en la nube híbrida** — si el dispositivo o el modelo descargado no pueden generar
  localmente, una sesión iniciada lo dirige automáticamente a Cloud Gemini. Iniciar sesión es
  siempre opcional; sin sesión, las herramientas sin conexión siguen funcionando.
- **HUD de telemetría en vivo + registros** — pasos/s, CPU, RAM y GPU/térmico durante la
  generación (presets, métricas y posición personalizables), más un panel de registros.
- **Actualizaciones dentro de la app** — busca releases en GitHub al iniciar (máx. una vez al
  día) y al volver a la app, muestra el changelog y descarga el APK por ABI correcto.
- **Exportación a resolución completa** en `Pictures/ImageCraft Studio` como PNG o JPEG.
- **6 idiomas** — English, Bahasa Indonesia, 中文 (简体), Русский, 日本語, Español.
- **4 estilos de interfaz × claro/oscuro** — el predeterminado es *Senja Studio* (papel
  cálido y terracota), junto con Material Design 3 (color dinámico desde tu fondo de
  pantalla), Minimalist Mono y Classic Warm Paper.

## Prueba las fotos de ejemplo

La app incluye tres fotos de ejemplo para empezar a editar sin importar nada:

<p>
  <img src="app/src/main/res/drawable/img_sample_portrait.jpg" alt="Retrato de estudio, foto de ejemplo incluida" width="220">
  <img src="app/src/main/res/drawable/img_sample_landscape.jpg" alt="Lago alpino, foto de ejemplo incluida" width="220">
  <img src="app/src/main/res/drawable/img_sample_neon.jpg" alt="Callejón neón bajo la lluvia, foto de ejemplo incluida" width="220">
</p>

## Compilación local

Requisitos: **JDK 17+** y el **Android SDK** (plataforma API 36.1). Gradle viene incluido
mediante el wrapper.

```bash
./gradlew :app:testDebugUnitTest   # pruebas unitarias
./gradlew :app:assembleDebug       # APK de depuración → app/build/outputs/apk/debug/
```

En un clon limpio, genera primero el almacén de claves de depuración (la configuración de
firma de depuración apunta a `./debug.keystore`):

```bash
keytool -genkeypair -keystore debug.keystore -storepass android -keypass android \
  -alias androiddebugkey -keyalg RSA -keysize 2048 -validity 10000 \
  -dname "CN=Android Debug,O=Android,C=US"
```

Una compilación de release necesita tu propio almacén de claves de subida (`KEYSTORE_PATH`,
`STORE_PASSWORD`, `KEY_PASSWORD` — consulta el bloque `signingConfigs` en
`app/build.gradle.kts`):

```bash
./gradlew :app:assembleRelease     # APK de release firmado
```

Sin almacén de claves, la compilación de release falla a propósito, para que ninguna
release sin firmar ni actualizable se escape por accidente.

Las funciones de Firebase/inicio de sesión con Google necesitan además un
`google-services.json` de tu proyecto de Firebase en `app/google-services.json`. Sin él, la
app compila y funciona por completo sin conexión; el inicio de sesión queda simplemente
no disponible.

## Privacidad y modo sin conexión

- El modo predeterminado es **100% sin conexión**: sin cuenta, sin subidas de fotos, sin telemetría.
  El permiso `INTERNET` solo lo usan funciones opcionales: descargar modelos de Hugging
  Face o de las URL que elijas, e IA en la nube si inicias sesión.
- Los tokens de Hugging Face y las claves API personales de Gemini se guardan **solo en
  este dispositivo**, por cuenta de Google iniciada.
- Las exportaciones van a una carpeta Pictures normal; nada se sube en silencio.

## Estructura del proyecto

```
app/src/main/java/com/example/
├── ui/screens        StudioHub, EditorWorkspace, AiModelHub, FirstRunWizard
├── ui/components     canvas, curves, layer/mask, adjust/AI panels
├── ui/theme          4 estilos de interfaz × claro/oscuro (predeterminado: Senja Studio)
├── engine/image      compositor de capas, curvas/LUT, mejora, escalado, quitar fondo
├── engine/ai         centro de modelos de difusión, servidor SD integrado, motor LiteRT, clientes en la nube
├── engine/update     comprobación de actualizaciones (GitHub Releases)
├── data/local        Room (proyectos) + DataStore (preferencias)
└── di                AppContainer (ensamblaje manual de dependencias)
```

## Licencia

Licenciado bajo la [Apache License 2.0](LICENSE). Cubre el código propio del proyecto;
las dependencias de terceros siguen bajo sus propias licencias.
