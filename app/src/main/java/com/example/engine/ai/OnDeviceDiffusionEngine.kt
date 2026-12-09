package com.example.engine.ai

import android.graphics.Bitmap
import android.graphics.Color
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import org.json.JSONObject
import org.tensorflow.lite.DataType
import org.tensorflow.lite.Interpreter
import org.tensorflow.lite.gpu.GpuDelegateFactory
import java.io.File
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.util.Random
import kotlin.coroutines.coroutineContext
import kotlin.math.exp
import kotlin.math.ln
import kotlin.math.pow
import kotlin.math.sin
import kotlin.math.cos
import kotlin.math.sqrt

enum class GenerationBackend { AUTO, GPU, CPU }

enum class GenerationPreset { FAST, BALANCED, QUALITY, CUSTOM }

/** User-tunable on-device generation settings (persisted in Settings). */
data class GenerationConfig(
    val backend: GenerationBackend = GenerationBackend.AUTO,
    val threads: Int = 0,
    val steps: Int = 16,
    val guidanceScale: Float = 7.5f,
    val allowFp16: Boolean = true,
    val preset: GenerationPreset = GenerationPreset.BALANCED
) {
    companion object {
        val DEFAULT = GenerationConfig()

        fun forPreset(preset: GenerationPreset): GenerationConfig = when (preset) {
            GenerationPreset.FAST -> GenerationConfig(
                backend = GenerationBackend.CPU,
                steps = 10,
                guidanceScale = 7.0f,
                allowFp16 = true,
                preset = GenerationPreset.FAST
            )
            GenerationPreset.BALANCED -> GenerationConfig(preset = GenerationPreset.BALANCED)
            GenerationPreset.QUALITY -> GenerationConfig(
                backend = GenerationBackend.GPU,
                steps = 25,
                guidanceScale = 9.0f,
                allowFp16 = false,
                preset = GenerationPreset.QUALITY
            )
            GenerationPreset.CUSTOM -> GenerationConfig(preset = GenerationPreset.CUSTOM)
        }
    }
}

/**
 * CLIP BPE tokenizer (vocab.json + merges.txt from openai/clip-vit-large-patch14),
 * sufficient for Stable Diffusion text encoding on-device.
 */
class ClipBpeTokenizer(vocab: Map<String, Int>, merges: Map<Pair<String, String>, Int>) {
    private val vocab: Map<String, Int> = vocab
    private val merges: Map<Pair<String, String>, Int> = merges
    private val byteEncoder: Map<Int, String> = buildByteEncoder()

    private fun buildByteEncoder(): Map<Int, String> {
        val bs = mutableListOf<Int>()
        bs.addAll(33..126)
        bs.addAll(161..172)
        bs.addAll(174..255)
        val cs = bs.toMutableList()
        var n = 0
        for (b in 0..255) {
            if (b !in bs) {
                bs.add(b)
                cs.add(256 + n)
                n++
            }
        }
        return bs.zip(cs).associate { (b, c) -> b to c.toChar().toString() }
    }

    fun encode(text: String): IntArray {
        val pattern = Regex("'s|'t|'re|'ve|'m|'ll|'d| ?\\p{L}+| ?\\p{N}+| ?[^\\s\\p{L}\\p{N}]+|\\s+(?!\\S)|\\s+")
        val tokens = mutableListOf(START_TOKEN)
        for (match in pattern.findAll(text.lowercase())) {
            val word = match.value
            var symbols: List<String> = word.toByteArray(Charsets.UTF_8).map { byteEncoder[it.toInt() and 0xFF] ?: "" }
            while (symbols.size > 1) {
                var bestIndex = -1
                var bestRank = Int.MAX_VALUE
                for (i in 0 until symbols.size - 1) {
                    val rank = merges[Pair(symbols[i], symbols[i + 1])]
                    if (rank != null && rank < bestRank) {
                        bestRank = rank
                        bestIndex = i
                    }
                }
                if (bestIndex < 0) break
                val merged = mutableListOf<String>()
                var i = 0
                while (i < symbols.size) {
                    if (i < symbols.size - 1 && i == bestIndex) {
                        merged.add(symbols[i] + symbols[i + 1])
                        i += 2
                    } else {
                        merged.add(symbols[i])
                        i += 1
                    }
                }
                symbols = merged
            }
            for (symbol in symbols) {
                tokens.add(vocab[symbol] ?: UNK_TOKEN)
            }
        }
        tokens.add(END_TOKEN)
        val truncated = tokens.take(MAX_LENGTH)
        val result = IntArray(MAX_LENGTH) { END_TOKEN }
        truncated.forEachIndexed { index, id -> result[index] = id }
        return result
    }

    companion object {
        const val START_TOKEN = 49406
        const val END_TOKEN = 49407
        const val UNK_TOKEN = 0
        const val MAX_LENGTH = 77

        fun load(vocabFile: File, mergesFile: File): ClipBpeTokenizer {
            val vocabJson = JSONObject(vocabFile.readText())
            val vocab = mutableMapOf<String, Int>()
            val keys = vocabJson.keys()
            while (keys.hasNext()) {
                val key = keys.next()
                vocab[key] = vocabJson.optInt(key, 0)
            }
            val merges = mutableMapOf<Pair<String, String>, Int>()
            mergesFile.readLines().drop(1).forEachIndexed { index, line ->
                val parts = line.trim().split(" ")
                if (parts.size == 2) {
                    merges[Pair(parts[0], parts[1])] = index
                }
            }
            return ClipBpeTokenizer(vocab, merges)
        }
    }
}

/**
 * On-device Stable Diffusion 1.5 inference with TFLite dynamic models
 * (freedomtw/stable_diffusion_tflite, KerasCV conversion): CLIP text
 * encoder -> DDIM sampler (20 steps, CFG 7.5) -> VAE decoder, 512x512.
 * Falls back to the procedural engine at call sites when the model set
 * is absent or inference fails.
 */
class OnDeviceDiffusionEngine(private val modelsDir: File) {

    private var tokenizer: ClipBpeTokenizer? = null

    fun isModelSetAvailable(): Boolean =
        TEXT_ENCODER_FILE.let { File(modelsDir, it).exists() } &&
            DIFFUSION_FILE.let { File(modelsDir, it).exists() } &&
            DECODER_FILE.let { File(modelsDir, it).exists() } &&
            tokenizerVocabFile() != null && tokenizerMergesFile() != null

    private fun tokenizerVocabFile(): File? =
        listOf(File(modelsDir, "tokenizer/vocab.json"), File(modelsDir, "vocab.json"))
            .firstOrNull { it.exists() }

    private fun tokenizerMergesFile(): File? =
        listOf(File(modelsDir, "tokenizer/merges.txt"), File(modelsDir, "merges.txt"))
            .firstOrNull { it.exists() }

    private fun getTokenizer(): ClipBpeTokenizer {
        tokenizer?.let { return it }
        val loaded = ClipBpeTokenizer.load(
            tokenizerVocabFile() ?: throw IllegalStateException("Tokenizer vocab.json missing"),
            tokenizerMergesFile() ?: throw IllegalStateException("Tokenizer merges.txt missing")
        )
        tokenizer = loaded
        return loaded
    }

    suspend fun generate(
        prompt: String,
        config: GenerationConfig = GenerationConfig.DEFAULT
    ): Result<Bitmap> =
        withContext(Dispatchers.Default) {
            runCatching {
                require(isModelSetAvailable()) { "On-device SD model set not downloaded" }
                TelemetryMonitor.onGenerationStarted(prompt, totalSteps = config.steps)
                val tok = getTokenizer()
                val threadCount = if (config.threads > 0) config.threads
                else Runtime.getRuntime().availableProcessors()
                val options = Interpreter.Options().setNumThreads(threadCount)
                val textInterpreter = Interpreter(File(modelsDir, TEXT_ENCODER_FILE), options)
                val diffusionFile = File(modelsDir, DIFFUSION_FILE)
                val diffusionInterpreter = when (config.backend) {
                    GenerationBackend.CPU -> Interpreter(diffusionFile, options)
                    GenerationBackend.GPU, GenerationBackend.AUTO -> runCatching {
                        val gpuOptions = Interpreter.Options()
                            .addDelegate(
                                GpuDelegateFactory().createDelegate(
                                    GpuDelegateFactory.Options()
                                        .setIsPrecisionLossAllowed(config.allowFp16)
                                )
                            )
                        Interpreter(diffusionFile, gpuOptions)
                    }.onFailure {
                        AppLogger.w(TAG, "GPU delegate unavailable, using CPU diffusion: ${it.message}")
                    }.getOrElse { Interpreter(diffusionFile, options) }
                }
                val decoderInterpreter = Interpreter(File(modelsDir, DECODER_FILE), options)
                try {
                    AppLogger.i(TAG, "generating on-device SD image (${prompt.take(60)})")
                    val context = encodeText(textInterpreter, tok, prompt)
                    val unconditional = encodeText(textInterpreter, tok, "")
                    val rng = Random(prompt.hashCode().toLong())
                    var latent = FloatArray(LATENT_COUNT) { rng.nextGaussian().toFloat() }

                    val alphasCumprod = computeAlphasCumprod()
                    val timesteps = (1 until 1000 step (1000 / config.steps)).toList()
                    val alphas = timesteps.map { alphasCumprod[it] }
                    val guidanceScale = config.guidanceScale

                    for (index in timesteps.indices.reversed()) {
                        coroutineContext.ensureActive()
                        val tEmb = timestepEmbedding(timesteps[index].toFloat())
                        val uncondOut = runDiffusion(diffusionInterpreter, latent, tEmb, unconditional)
                        val condOut = runDiffusion(diffusionInterpreter, latent, tEmb, context)
                        val guided = FloatArray(latent.size) { i ->
                            uncondOut[i] + guidanceScale * (condOut[i] - uncondOut[i])
                        }
                        val aT = alphas[index]
                        val aPrev = if (index == 0) 1.0 else alphas[index - 1]
                        val sqrtAT = sqrt(aT)
                        val sqrtOneMinusAT = sqrt(1.0 - aT)
                        val sqrtAPrev = sqrt(aPrev)
                        val sqrtOneMinusAPrev = sqrt(1.0 - aPrev)
                        val next = FloatArray(latent.size) { i ->
                            val predX0 = (latent[i] - sqrtOneMinusAT * guided[i]) / sqrtAT
                            (guided[i] * sqrtOneMinusAPrev + sqrtAPrev * predX0).toFloat()
                        }
                        latent = next
                        TelemetryMonitor.onGenerationStep(timesteps.size - index)
                        if ((timesteps.size - index) % 5 == 0) {
                            AppLogger.i(TAG, "diffusion step ${timesteps.size - index}/${timesteps.size}")
                        }
                    }

                    val decoded = runDecoder(decoderInterpreter, latent)
                    val bitmap = decodedToBitmap(decoded)
                    TelemetryMonitor.onGenerationFinished()
                    AppLogger.i(TAG, "on-device SD generation done ${bitmap.width}x${bitmap.height}")
                    bitmap
                } finally {
                    textInterpreter.close()
                    diffusionInterpreter.close()
                    decoderInterpreter.close()
                }
            }
        }

    private fun encodeText(
        interpreter: Interpreter,
        tokenizer: ClipBpeTokenizer,
        prompt: String
    ): FloatArray {
        val tokens = tokenizer.encode(prompt)
        val positions = IntArray(ClipBpeTokenizer.MAX_LENGTH) { it }
        interpreter.resizeInput(0, intArrayOf(1, ClipBpeTokenizer.MAX_LENGTH))
        interpreter.resizeInput(1, intArrayOf(1, ClipBpeTokenizer.MAX_LENGTH))
        interpreter.allocateTensors()
        val output = runFloatModel(
            interpreter,
            listOf(tokens, positions),
            listOf(intArrayOf(1, ClipBpeTokenizer.MAX_LENGTH), intArrayOf(1, ClipBpeTokenizer.MAX_LENGTH))
        )
        return output
    }

    private fun runDiffusion(
        interpreter: Interpreter,
        latent: FloatArray,
        tEmb: FloatArray,
        context: FloatArray
    ): FloatArray {
        val shapes = listOf(
            intArrayOf(1, LATENT_SIZE, LATENT_SIZE, LATENT_CHANNELS),
            intArrayOf(1, tEmb.size),
            intArrayOf(1, ClipBpeTokenizer.MAX_LENGTH, TEXT_EMBED_DIM)
        )
        return runFloatModel(interpreter, listOf(latent, tEmb, context), shapes)
    }

    private fun runDecoder(interpreter: Interpreter, latent: FloatArray): FloatArray {
        val shapes = listOf(intArrayOf(1, LATENT_SIZE, LATENT_SIZE, LATENT_CHANNELS))
        return runFloatModel(interpreter, listOf(latent), shapes)
    }

    private fun runFloatModel(
        interpreter: Interpreter,
        inputs: List<Any>,
        inputShapes: List<IntArray>
    ): FloatArray {
        inputs.forEachIndexed { index, _ ->
            interpreter.resizeInput(index, inputShapes[index])
        }
        interpreter.allocateTensors()
        val outputTensor = interpreter.getOutputTensor(0)
        require(outputTensor.dataType() == DataType.FLOAT32) {
            "Expected FLOAT32 output, got ${outputTensor.dataType()}"
        }
        val outputCount = outputTensor.shape().fold(1) { acc, dim -> acc * dim }
        val outputBuffer = ByteBuffer.allocateDirect(outputCount * 4)
            .order(ByteOrder.nativeOrder())
        val inputBuffers = inputs.map { input ->
            when (input) {
                is IntArray -> ByteBuffer.allocateDirect(input.size * 4)
                    .order(ByteOrder.nativeOrder())
                    .apply { asIntBuffer().put(input); rewind() }
                is FloatArray -> ByteBuffer.allocateDirect(input.size * 4)
                    .order(ByteOrder.nativeOrder())
                    .apply { asFloatBuffer().put(input); rewind() }
                else -> throw IllegalArgumentException("Unsupported input type")
            }
        }
        val outputs = mutableMapOf<Int, Any>(0 to outputBuffer)
        interpreter.runForMultipleInputsOutputs(
            inputBuffers.map { it as Any }.toTypedArray(),
            outputs
        )
        outputBuffer.rewind()
        val result = FloatArray(outputCount)
        outputBuffer.asFloatBuffer().get(result)
        return result
    }

    private fun timestepEmbedding(timestep: Float): FloatArray {
        val dim = 320
        val half = dim / 2
        val result = FloatArray(dim)
        for (i in 0 until half) {
            val freq = exp(-ln(10000f) * i / half.toDouble())
            val arg = (timestep * freq).toDouble()
            result[i] = cos(arg).toFloat()
            result[half + i] = sin(arg).toFloat()
        }
        return result
    }

    private fun computeAlphasCumprod(): DoubleArray {
        val steps = 1000
        val result = DoubleArray(steps)
        var accumulated = 1.0
        val sqrtBetas = DoubleArray(steps) { i ->
            val t = i.toDouble() / (steps - 1)
            sqrt(0.00085) + t * (sqrt(0.012) - sqrt(0.00085))
        }
        for (i in 0 until steps) {
            val beta = sqrtBetas[i].pow(2.0)
            accumulated *= (1.0 - beta)
            result[i] = accumulated
        }
        return result
    }

    private fun decodedToBitmap(decoded: FloatArray): Bitmap {
        val bitmap = Bitmap.createBitmap(IMAGE_SIZE, IMAGE_SIZE, Bitmap.Config.ARGB_8888)
        var pixel = 0
        for (i in decoded.indices step 3) {
            if (pixel >= IMAGE_SIZE * IMAGE_SIZE) break
            val r = (((decoded[i] + 1f) / 2f) * 255f).toInt().coerceIn(0, 255)
            val g = (((decoded[i + 1] + 1f) / 2f) * 255f).toInt().coerceIn(0, 255)
            val b = (((decoded[i + 2] + 1f) / 2f) * 255f).toInt().coerceIn(0, 255)
            bitmap.setPixel(pixel % IMAGE_SIZE, pixel / IMAGE_SIZE, Color.rgb(r, g, b))
            pixel++
        }
        return bitmap
    }

    companion object {
        private const val TAG = "OnDeviceSD"
        const val TEXT_ENCODER_FILE = "sd_text_encoder_dynamic.tflite"
        const val DIFFUSION_FILE = "sd_diffusion_model_dynamic.tflite"
        const val DECODER_FILE = "sd_decoder_dynamic.tflite"
        private const val IMAGE_SIZE = 512
        private const val LATENT_SIZE = 64
        private const val LATENT_CHANNELS = 4
        private const val TEXT_EMBED_DIM = 768
        private val LATENT_COUNT = LATENT_SIZE * LATENT_SIZE * LATENT_CHANNELS
    }
}
