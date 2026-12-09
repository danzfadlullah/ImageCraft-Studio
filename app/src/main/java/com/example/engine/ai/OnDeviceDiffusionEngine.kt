package com.example.engine.ai

import android.content.Context
import android.graphics.Bitmap
import android.os.Build
import com.google.ai.edge.litert.Accelerator
import com.google.ai.edge.litert.BuiltinNpuAcceleratorProvider
import com.google.ai.edge.litert.CompiledModel
import com.google.ai.edge.litert.Environment
import com.google.ai.edge.litert.NpuCompatibilityChecker
import android.graphics.Color
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.io.File
import java.util.Random
import kotlin.coroutines.coroutineContext
import kotlin.math.exp
import kotlin.math.ln
import kotlin.math.pow
import kotlin.math.sin
import kotlin.math.cos
import kotlin.math.sqrt

enum class GenerationBackend { AUTO, GPU, NPU, CPU }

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
 * On-device Stable Diffusion 1.5 inference with LiteRT CompiledModel
 * (freedomtw/stable_diffusion_tflite, KerasCV conversion): CLIP text
 * encoder -> DDIM sampler -> VAE decoder, 512x512. Accelerators are
 * tried in the order requested by [GenerationConfig] with LiteRT's
 * built-in fallback to the next accelerator when one is unavailable
 * (e.g. MediaTek NeuroPilot NPU on Dimensity 7300, then GPU, then CPU).
 */
class OnDeviceDiffusionEngine(
    private val context: Context,
    private val modelsDir: File
) {

    private var tokenizer: ClipBpeTokenizer? = null

    fun isModelSetAvailable(): Boolean =
        File(modelsDir, TEXT_ENCODER_FILE).exists() &&
            File(modelsDir, DIFFUSION_FILE).exists() &&
            File(modelsDir, DECODER_FILE).exists() &&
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

    private fun acceleratorsFor(config: GenerationConfig): Set<Accelerator> {
        val npuAllowed = Build.VERSION.SDK_INT >= Build.VERSION_CODES.S
        return when (config.backend) {
            GenerationBackend.CPU -> setOf(Accelerator.CPU)
            GenerationBackend.GPU -> setOf(Accelerator.GPU, Accelerator.CPU)
            GenerationBackend.NPU ->
                if (npuAllowed) setOf(Accelerator.NPU, Accelerator.GPU, Accelerator.CPU)
                else setOf(Accelerator.GPU, Accelerator.CPU)
            GenerationBackend.AUTO ->
                if (npuAllowed) setOf(Accelerator.NPU, Accelerator.GPU, Accelerator.CPU)
                else setOf(Accelerator.GPU, Accelerator.CPU)
        }
    }

    /**
     * Compiles [file] with progressively weaker accelerator sets until one
     * works (NPU -> GPU -> CPU). JIT NPU compilation of the dynamic SD
     * models can fail on some drivers; LiteRT's internal fallback only
     * covers unavailable accelerators, not compile-time failures.
     */
    private fun createCompiledWithFallback(
        file: File,
        accelerators: Set<Accelerator>,
        env: Environment
    ): CompiledModel {
        val attempts = mutableListOf(accelerators)
        if (Accelerator.NPU in accelerators) {
            attempts += setOf(Accelerator.GPU, Accelerator.CPU)
        }
        if (Accelerator.GPU in accelerators) {
            attempts += setOf(Accelerator.CPU)
        }
        var lastError: Throwable? = null
        for (attempt in attempts.distinct()) {
            try {
                val model = CompiledModel.create(
                    file.absolutePath,
                    CompiledModel.Options(*attempt.toTypedArray()),
                    env
                )
                AppLogger.i(TAG, "compiled ${file.name} with $attempt")
                return model
            } catch (e: Exception) {
                lastError = e
                AppLogger.w(TAG, "compile failed with $attempt for ${file.name}: ${e.message}")
            }
        }
        throw lastError ?: IllegalStateException("Failed to compile ${file.name}")
    }

    private class CompiledRunner(
        private val model: CompiledModel
    ) : AutoCloseable {
        private val inputBuffers = model.createInputBuffers()
        private val outputBuffers = model.createOutputBuffers()

        fun run(inputs: List<Any>): FloatArray {
            inputs.forEachIndexed { index, input ->
                when (input) {
                    is IntArray -> inputBuffers[index].writeInt(input)
                    is FloatArray -> inputBuffers[index].writeFloat(input)
                    else -> throw IllegalArgumentException("Unsupported input type")
                }
            }
            model.run(inputBuffers, outputBuffers)
            return outputBuffers[0].readFloat()
        }

        override fun close() {
            inputBuffers.forEach { runCatching { it.close() } }
            outputBuffers.forEach { runCatching { it.close() } }
            runCatching { model.close() }
        }
    }

    suspend fun generate(
        prompt: String,
        config: GenerationConfig = GenerationConfig.DEFAULT
    ): Result<Bitmap> = withContext(Dispatchers.Default) {
        runCatching {
            require(isModelSetAvailable()) { "On-device SD model set not downloaded" }
            TelemetryMonitor.onGenerationStarted(prompt, totalSteps = config.steps)
            val tok = getTokenizer()
            val checker = object : NpuCompatibilityChecker {
                override fun isDeviceSupported(): Boolean =
                    NpuCompatibilityChecker.Default.isDeviceSupported() ||
                        (Build.SOC_MANUFACTURER.trim().equals("Intel", ignoreCase = true) &&
                            Build.SUPPORTED_ABIS.any { it.equals("x86_64", ignoreCase = true) })
            }
            val env = Environment.create(
                BuiltinNpuAcceleratorProvider(context, checker)
            )
            try {
                val accelerators = acceleratorsFor(config)
                AppLogger.i(TAG, "generating on-device SD image (${prompt.take(60)}) accelerators=$accelerators")
                val textRunner = CompiledRunner(
                    createCompiledWithFallback(
                        File(modelsDir, TEXT_ENCODER_FILE),
                        setOf(Accelerator.CPU),
                        env
                    )
                )
                val diffusionRunner = CompiledRunner(
                    createCompiledWithFallback(
                        File(modelsDir, DIFFUSION_FILE),
                        accelerators,
                        env
                    )
                )
                val decoderRunner = CompiledRunner(
                    createCompiledWithFallback(
                        File(modelsDir, DECODER_FILE),
                        setOf(Accelerator.CPU),
                        env
                    )
                )
                try {
                    val contextEmbedding = encodeText(textRunner, tok, prompt)
                    val unconditionalEmbedding = encodeText(textRunner, tok, "")
                    val rng = Random(prompt.hashCode().toLong())
                    var latent = FloatArray(LATENT_COUNT) { rng.nextGaussian().toFloat() }

                    val alphasCumprod = computeAlphasCumprod()
                    val timesteps = (1 until 1000 step (1000 / config.steps)).toList()
                    val alphas = timesteps.map { alphasCumprod[it] }
                    val guidanceScale = config.guidanceScale

                    for (index in timesteps.indices.reversed()) {
                        coroutineContext.ensureActive()
                        val tEmb = timestepEmbedding(timesteps[index].toFloat())
                        val uncondOut = runDiffusion(diffusionRunner, latent, tEmb, unconditionalEmbedding)
                        val condOut = runDiffusion(diffusionRunner, latent, tEmb, contextEmbedding)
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

                    val decoded = decoderRunner.run(listOf(latent))
                    val bitmap = decodedToBitmap(decoded)
                    TelemetryMonitor.onGenerationFinished()
                    AppLogger.i(TAG, "on-device SD generation done ${bitmap.width}x${bitmap.height}")
                    bitmap
                } finally {
                    textRunner.close()
                    diffusionRunner.close()
                    decoderRunner.close()
                }
            } finally {
                runCatching { env.close() }
            }
        }
    }

    private fun encodeText(
        runner: CompiledRunner,
        tokenizer: ClipBpeTokenizer,
        prompt: String
    ): FloatArray {
        val tokens = tokenizer.encode(prompt)
        val positions = IntArray(ClipBpeTokenizer.MAX_LENGTH) { it }
        return runner.run(listOf(tokens, positions))
    }

    private fun runDiffusion(
        runner: CompiledRunner,
        latent: FloatArray,
        tEmb: FloatArray,
        context: FloatArray
    ): FloatArray = runner.run(listOf(latent, tEmb, context))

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
