package com.example.engine.ai

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.util.Base64
import com.example.engine.image.LayerCompositor
import com.example.engine.image.OneTapEnhancer
import com.example.model.EditorLayer
import com.example.model.FilterPreset
import com.example.model.ProjectDocumentState
import com.example.model.ToneAdjustments
import kotlinx.coroutines.runBlocking
import org.json.JSONArray
import org.json.JSONObject
import java.io.ByteArrayOutputStream
import java.io.IOException
import java.io.InputStream
import java.io.OutputStream
import java.net.InetAddress
import java.net.ServerSocket
import java.net.Socket
import java.util.concurrent.Executors
import kotlin.math.min

/**
 * In-app Stable Diffusion–compatible server.
 *
 * Runs a tiny HTTP server on loopback inside the app process speaking the
 * A1111 API subset the app's own [LocalDiffusionClient] already uses
 * (`/sdapi/v1/txt2img`, `/sdapi/v1/img2img`, `/sdapi/v1/options`), so the
 * editor treats it exactly like an external SD WebUI installation.
 *
 * Generation backend is the on-device engine stack (procedural prompt
 * synthesis for txt2img, tone/filter grading for img2img) — neural SD
 * weights are not bundled; external WebUI/ComfyUI servers remain the path
 * for full neural diffusion. Loopback-only bind: never exposed to the LAN.
 */
class EmbeddedDiffusionServer(
    private val modelsDir: java.io.File? = null,
    private val appContext: Context? = null,
    private val preferredPort: Int = 7860
) {

    private companion object {
        const val TAG = "EmbeddedSD"
    }

    private val onDeviceEngine: OnDeviceDiffusionEngine? by lazy {
        val dir = modelsDir
        val ctx = appContext
        if (dir != null && ctx != null) OnDeviceDiffusionEngine(ctx, dir) else null
    }

    @Volatile
    var generationConfig: GenerationConfig = GenerationConfig.DEFAULT
        private set

    fun applyGenerationConfig(config: GenerationConfig) {
        generationConfig = config
        AppLogger.i(
            TAG,
            "generation config: backend=${config.backend} threads=${config.threads} " +
                "steps=${config.steps} guidance=${config.guidanceScale} fp16=${config.allowFp16}"
        )
    }

    @Volatile
    var baseUrl: String? = null
        private set

    private var serverSocket: ServerSocket? = null
    private val executor = Executors.newCachedThreadPool()

    @Synchronized
    fun start() {
        if (serverSocket != null) return
        for (port in preferredPort until preferredPort + 5) {
            try {
                val socket = ServerSocket(port, 50, InetAddress.getByName("127.0.0.1"))
                serverSocket = socket
                baseUrl = "http://127.0.0.1:$port"
                Thread({ acceptLoop(socket) }, "embedded-sd-server").apply {
                    isDaemon = true
                    start()
                }
                AppLogger.i(TAG, "listening on $baseUrl")
                return
            } catch (_: IOException) {
                // Port busy; try the next one.
            }
        }
        AppLogger.e(TAG, "failed to bind any port in $preferredPort..${preferredPort + 4}")
    }

    private fun acceptLoop(socket: ServerSocket) {
        while (!socket.isClosed) {
            try {
                val client = socket.accept()
                executor.execute { handle(client) }
            } catch (_: IOException) {
                if (socket.isClosed) break
            }
        }
    }

    private fun handle(client: Socket) {
        client.use { socket ->
            try {
                val input = socket.getInputStream()
                val requestLine = readLine(input) ?: return
                val parts = requestLine.split(' ')
                if (parts.size < 2) return
                val method = parts[0]
                val path = parts[1].substringBefore('?')

                var contentLength = 0
                while (true) {
                    val headerLine = readLine(input) ?: break
                    if (headerLine.isEmpty()) break
                    val idx = headerLine.indexOf(':')
                    if (idx > 0 && headerLine.substring(0, idx).equals("Content-Length", ignoreCase = true)) {
                        contentLength = headerLine.substring(idx + 1).trim().toIntOrNull() ?: 0
                    }
                }
                val bodyBytes = ByteArray(contentLength)
                var readTotal = 0
                while (readTotal < contentLength) {
                    val read = input.read(bodyBytes, readTotal, contentLength - readTotal)
                    if (read < 0) break
                    readTotal += read
                }
                val body = String(bodyBytes, 0, readTotal, Charsets.UTF_8)
                AppLogger.i(TAG, "$method $path (${contentLength} bytes)")

                val (status, payload) = route(method, path, body)
                AppLogger.i(TAG, "-> $status for $method $path")
                writeResponse(socket.getOutputStream(), status, payload)
            } catch (e: Exception) {
                AppLogger.e(TAG, "request failed: ${e.message}")
                runCatching {
                    writeResponse(
                        socket.getOutputStream(),
                        500,
                        JSONObject().put("detail", "embedded server error").toString()
                    )
                }
            }
        }
    }

    private fun route(method: String, path: String, body: String): Pair<Int, String> = when {
        method == "GET" && path == "/sdapi/v1/options" -> 200 to JSONObject()
            .put("sd_model_checkpoint", "embedded-procedural")
            .put("embedded", true)
            .toString()

        method == "POST" && path == "/sdapi/v1/txt2img" -> 200 to txt2Img(JSONObject(body))
        method == "POST" && path == "/sdapi/v1/img2img" -> 200 to img2Img(JSONObject(body))
        else -> 404 to JSONObject().put("detail", "not found: $method $path").toString()
    }

    /**
     * Direct (non-HTTP) neural text-to-image entry point used by the hub.
     * Throws when no on-device SD model set is downloaded — no procedural
     * stand-ins are generated.
     */
    suspend fun generateTextToImage(prompt: String): Bitmap {
        val engine = onDeviceEngine?.takeIf { it.isModelSetAvailable() }
            ?: throw IllegalStateException(
                "On-device SD model not downloaded. Download it from Model Hub > Image."
            )
        return engine.generate(prompt, generationConfig).getOrThrow()
    }

    private fun txt2Img(request: JSONObject): String {
        val prompt = request.optString("prompt").ifBlank { "scenic artwork" }
        val bitmap = runBlocking { generateTextToImage(prompt) }
        AppLogger.i(TAG, "txt2img done ${bitmap.width}x${bitmap.height} prompt=\"${prompt.take(60)}\"")
        return imagesJson(bitmap)
    }

    private fun img2Img(request: JSONObject): String {
        val prompt = request.optString("prompt")
        val initImages = request.optJSONArray("init_images") ?: JSONArray()
        val first = if (initImages.length() > 0) initImages.optString(0) else ""
        require(first.isNotBlank()) { "img2img requires init_images[0]" }
        val source = decodeBase64Bitmap(first) ?: throw IllegalStateException("Could not decode init image")
        AppLogger.i(TAG, "img2img ${source.width}x${source.height} prompt=\"${prompt.take(60)}\"")
        val graded = gradeImage(source, prompt)
        source.recycle()
        return imagesJson(graded)
    }

    private fun gradeImage(source: Bitmap, prompt: String): Bitmap {
        val analysis = OneTapEnhancer.analyzeAndEnhance(source, ToneAdjustments())
        val tone = analysis.tone.copy(
            activeFilter = presetForPrompt(prompt),
            filterIntensity = 0.85f
        )
        val document = ProjectDocumentState(
            projectId = "embedded-diffusion",
            title = "Embedded Diffusion",
            canvasWidth = source.width,
            canvasHeight = source.height,
            layers = listOf(EditorLayer(id = "src", name = "Source")),
            activeLayerId = "src",
            tone = tone,
            curves = analysis.curves
        )
        return LayerCompositor.compose(
            document = document,
            layerBitmaps = mapOf("src" to source),
            maskBitmaps = emptyMap(),
            maxOutputDimension = null
        )
    }

    private fun presetForPrompt(prompt: String): FilterPreset {
        val p = prompt.lowercase()
        return when {
            listOf("senja", "sunset", "warm", "hangat", "golden", "kodak").any { it in p } ->
                FilterPreset.KODAK_WARM
            listOf("sinematik", "cinematic", "teal").any { it in p } ->
                FilterPreset.CINEMATIC_TEAL_ORANGE
            listOf("hitam", "monochrome", "noir", "grayscale", "monokrom").any { it in p } ->
                FilterPreset.MONOCHROME_NOIR
            listOf("neon", "cyber").any { it in p } -> FilterPreset.CYBER_NEON
            listOf("matte").any { it in p } -> FilterPreset.MATTE_EDITORIAL
            listOf("fuji", "velvia").any { it in p } -> FilterPreset.FUJI_VELVET
            listOf("bleach", "bypass").any { it in p } -> FilterPreset.BLEACH_BYPASS
            else -> FilterPreset.NONE
        }
    }

    private fun imagesJson(bitmap: Bitmap): String {
        val out = ByteArrayOutputStream()
        bitmap.compress(Bitmap.CompressFormat.PNG, 100, out)
        bitmap.recycle()
        val encoded = Base64.encodeToString(out.toByteArray(), Base64.NO_WRAP)
        return JSONObject()
            .put("images", JSONArray().put(encoded))
            .toString()
    }

    private fun decodeBase64Bitmap(value: String): Bitmap? {
        val clean = value.substringAfter(',', value).trim()
        val bytes = Base64.decode(clean, Base64.DEFAULT)
        return BitmapFactory.decodeByteArray(bytes, 0, bytes.size)
    }

    private fun readLine(input: InputStream): String? {
        val out = ByteArrayOutputStream()
        while (true) {
            val b = input.read()
            if (b < 0) return if (out.size() == 0) null else String(out.toByteArray(), Charsets.ISO_8859_1)
            if (b == '\n'.code) break
            if (b != '\r'.code) out.write(b)
        }
        return String(out.toByteArray(), Charsets.ISO_8859_1)
    }

    private fun writeResponse(output: OutputStream, status: Int, payload: String) {
        val body = payload.toByteArray(Charsets.UTF_8)
        val head = "HTTP/1.1 $status\r\n" +
            "Content-Type: application/json\r\n" +
            "Content-Length: ${body.size}\r\n" +
            "Connection: close\r\n\r\n"
        output.write(head.toByteArray(Charsets.ISO_8859_1))
        output.write(body)
        output.flush()
    }
}
