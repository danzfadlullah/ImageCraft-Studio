package com.example.engine.ai

import android.app.ActivityManager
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
    val preset: GenerationPreset = GenerationPreset.BALANCED,
    val experimentalFixedBatch: Boolean = false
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
            // Auto intentionally skips NPU: JIT-compiling the large dynamic
            // UNet on the NPU spikes memory (compiler workspace) and OOMs on
            // 7-8 GB devices. Explicit NPU backend remains available.
            GenerationBackend.AUTO -> setOf(Accelerator.GPU, Accelerator.CPU)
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
        val freeBytes = freeRamBytes()
        val usableAttempts = if (freeBytes < 3_000_000_000L) {
            AppLogger.w(
                TAG,
                "low free RAM (${freeBytes / 1_000_000} MB); skipping NPU compilation attempts"
            )
            attempts.filterNot { Accelerator.NPU in it }
        } else {
            attempts
        }
        val effectiveAttempts =
            if (usableAttempts.isEmpty()) listOf(setOf(Accelerator.CPU)) else usableAttempts
        var lastError: Throwable? = null
        for (attempt in effectiveAttempts.distinct()) {
            try {
                val model = CompiledModel.create(
                    file.absolutePath,
                    CompiledModel.Options(*attempt.toTypedArray()),
                    env
                )
                AppLogger.i(TAG, "compiled ${file.name} with $attempt")
                return model
            } catch (e: Throwable) {
                lastError = e
                AppLogger.w(TAG, "compile failed with $attempt for ${file.name}: ${e.message}")
            }
        }
        throw lastError ?: IllegalStateException("Failed to compile ${file.name}")
    }

    private fun freeRamBytes(): Long = runCatching {
        val am = context.getSystemService(Context.ACTIVITY_SERVICE) as? ActivityManager
        val info = ActivityManager.MemoryInfo()
        am?.getMemoryInfo(info)
        info.availMem
    }.getOrDefault(Long.MAX_VALUE)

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
    ): Result<Bitmap> {
        if (config.experimentalFixedBatch && isFixedSetAvailable()) {
            val fixed = generateFixed(prompt, config)
            if (fixed.isSuccess) return fixed
            AppLogger.w(
                TAG,
                "fixed-batch pipeline failed, falling back to dynamic: ${fixed.exceptionOrNull()?.message}"
            )
        }
        return generateDynamic(prompt, config)
    }

    private suspend fun generateDynamic(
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
                try {
                    val contextEmbedding = encodeText(textRunner, tok, prompt)
                    val unconditionalEmbedding = encodeText(textRunner, tok, "")
                    textRunner.close()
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

                    val decoded = CompiledRunner(
                        createCompiledWithFallback(
                            File(modelsDir, DECODER_FILE),
                            setOf(Accelerator.CPU),
                            env
                        )
                    ).use { runner -> runner.run(listOf(latent)) }
                    val bitmap = decodedToBitmap(decoded)
                    TelemetryMonitor.onGenerationFinished()
                    AppLogger.i(TAG, "on-device SD generation done ${bitmap.width}x${bitmap.height}")
                    bitmap
                } finally {
                    diffusionRunner.close()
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


    private fun isFixedSetAvailable(): Boolean =
        File(modelsDir, TEXT_ENCODER_FIXED_FILE).exists() &&
            File(modelsDir, DIFFUSION_FIRST_FIXED_FILE).exists() &&
            File(modelsDir, DIFFUSION_SECOND_FIXED_FILE).exists() &&
            File(modelsDir, DECODER_FIXED_FILE).exists() &&
            tokenizerVocabFile() != null && tokenizerMergesFile() != null

    /**
     * Experimental static-shape pipeline: split UNet (first/second) from the
     * fixed-batch export, run as one batched cond+uncond call per step.
     * Static shapes are what GPU/NPU backends can JIT-compile, unlike the
     * dynamic models. Any failure falls back to [generateDynamic].
     */
    private suspend fun generateFixed(
        prompt: String,
        config: GenerationConfig
    ): Result<Bitmap> = withContext(Dispatchers.Default) {
        runCatching {
            TelemetryMonitor.onGenerationStarted(prompt, totalSteps = config.steps)
            val tok = getTokenizer()
            val checker = object : NpuCompatibilityChecker {
                override fun isDeviceSupported(): Boolean =
                    NpuCompatibilityChecker.Default.isDeviceSupported() ||
                        (Build.SOC_MANUFACTURER.trim().equals("Intel", ignoreCase = true) &&
                            Build.SUPPORTED_ABIS.any { it.equals("x86_64", ignoreCase = true) })
            }
            val env = Environment.create(BuiltinNpuAcceleratorProvider(context, checker))
            try {
                val accelerators = acceleratorsFor(config)
                AppLogger.i(TAG, "fixed-batch generation accelerators=$accelerators")
                val textRunner = CompiledRunner(
                    createCompiledWithFallback(
                        File(modelsDir, TEXT_ENCODER_FIXED_FILE), setOf(Accelerator.CPU), env
                    )
                )
                val firstModel = createCompiledWithFallback(
                    File(modelsDir, DIFFUSION_FIRST_FIXED_FILE), accelerators, env
                )
                val secondModel = createCompiledWithFallback(
                    File(modelsDir, DIFFUSION_SECOND_FIXED_FILE), accelerators, env
                )
                val firstInContext = firstModel.createInputBuffer(FIRST_INPUT_CONTEXT)
                val firstInLatent = firstModel.createInputBuffer(FIRST_INPUT_LATENT)
                val firstInTemb = firstModel.createInputBuffer(FIRST_INPUT_TEMB)
                val firstOutBuffers = DIFFUSION_OUTPUT_NAMES.map { firstModel.createOutputBuffer(it) }
                val secondInBuffers = DIFFUSION_INPUT_NAMES.map { secondModel.createInputBuffer(it) }
                val secondOutBuffers = secondModel.createOutputBuffers()
                try {
                    val condTokens = tok.encode(prompt)
                    val uncondTokens = tok.encode("")
                    val batchTokens = condTokens + uncondTokens
                    val positions = IntArray(2 * ClipBpeTokenizer.MAX_LENGTH) { it % ClipBpeTokenizer.MAX_LENGTH }
                    val ctxBatch = textRunner.run(listOf(batchTokens, positions))
                    textRunner.close()

                    val rng = Random(prompt.hashCode().toLong())
                    var latent = FloatArray(LATENT_COUNT) { rng.nextGaussian().toFloat() }
                    val alphasCumprod = computeAlphasCumprod()
                    val timesteps = (1 until 1000 step (1000 / config.steps)).toList()
                    val alphas = timesteps.map { alphasCumprod[it] }
                    val guidanceScale = config.guidanceScale

                    for (index in timesteps.indices.reversed()) {
                        coroutineContext.ensureActive()
                        val tEmbSingle = timestepEmbedding(timesteps[index].toFloat())
                        val latentBatch = FloatArray(2 * LATENT_COUNT).also {
                            latent.copyInto(it, 0)
                            latent.copyInto(it, LATENT_COUNT)
                        }
                        val tEmbBatch = FloatArray(2 * tEmbSingle.size).also {
                            tEmbSingle.copyInto(it, 0)
                            tEmbSingle.copyInto(it, tEmbSingle.size)
                        }
                        firstInContext.writeFloat(ctxBatch)
                        firstInLatent.writeFloat(latentBatch)
                        firstInTemb.writeFloat(tEmbBatch)
                        firstModel.run(
                            mapOf(
                                FIRST_INPUT_CONTEXT to firstInContext,
                                FIRST_INPUT_LATENT to firstInLatent,
                                FIRST_INPUT_TEMB to firstInTemb
                            ),
                            DIFFUSION_OUTPUT_NAMES.zip(firstOutBuffers).toMap()
                        )
                        secondInBuffers.forEachIndexed { i, buffer ->
                            buffer.writeFloat(firstOutBuffers[i].readFloat())
                        }
                        secondModel.run(secondInBuffers, secondOutBuffers)
                        val out = secondOutBuffers[0].readFloat()
                        val condOut = out.copyOfRange(0, LATENT_COUNT)
                        val uncondOut = out.copyOfRange(LATENT_COUNT, 2 * LATENT_COUNT)
                        val guided = FloatArray(LATENT_COUNT) { i ->
                            uncondOut[i] + guidanceScale * (condOut[i] - uncondOut[i])
                        }
                        val aT = alphas[index]
                        val aPrev = if (index == 0) 1.0 else alphas[index - 1]
                        val sqrtAT = sqrt(aT)
                        val sqrtOneMinusAT = sqrt(1.0 - aT)
                        val sqrtAPrev = sqrt(aPrev)
                        val sqrtOneMinusAPrev = sqrt(1.0 - aPrev)
                        latent = FloatArray(LATENT_COUNT) { i ->
                            val predX0 = (latent[i] - sqrtOneMinusAT * guided[i]) / sqrtAT
                            (guided[i] * sqrtOneMinusAPrev + sqrtAPrev * predX0).toFloat()
                        }
                        TelemetryMonitor.onGenerationStep(timesteps.size - index)
                    }

                    val finalBatch = FloatArray(2 * LATENT_COUNT).also {
                        latent.copyInto(it, 0)
                        latent.copyInto(it, LATENT_COUNT)
                    }
                    val decoded = CompiledRunner(
                        createCompiledWithFallback(
                            File(modelsDir, DECODER_FIXED_FILE), setOf(Accelerator.CPU), env
                        )
                    ).use { runner -> runner.run(listOf(finalBatch)) }
                    val firstImage = decoded.copyOfRange(0, IMAGE_SIZE * IMAGE_SIZE * 3)
                    val bitmap = decodedToBitmap(firstImage)
                    TelemetryMonitor.onGenerationFinished()
                    AppLogger.i(TAG, "fixed-batch generation done ${bitmap.width}x${bitmap.height}")
                    bitmap
                } finally {
                    runCatching { firstInContext.close() }
                    runCatching { firstInLatent.close() }
                    runCatching { firstInTemb.close() }
                    firstOutBuffers.forEach { runCatching { it.close() } }
                    secondInBuffers.forEach { runCatching { it.close() } }
                    secondOutBuffers.forEach { runCatching { it.close() } }
                    runCatching { firstModel.close() }
                    runCatching { secondModel.close() }
                    // text/decoder runners are closed at their use sites above
                }
            } finally {
                runCatching { env.close() }
            }
        }
    }

    companion object {
        private const val TAG = "OnDeviceSD"
        const val TEXT_ENCODER_FILE = "sd_text_encoder_dynamic.tflite"
        const val DIFFUSION_FILE = "sd_diffusion_model_dynamic.tflite"
        const val DECODER_FILE = "sd_decoder_dynamic.tflite"
        const val TEXT_ENCODER_FIXED_FILE = "sd_text_encoder_fixed_batch.tflite"
        const val DIFFUSION_FIRST_FIXED_FILE = "sd_diffusion_model_first_fixed_batch.tflite"
        const val DIFFUSION_SECOND_FIXED_FILE = "sd_diffusion_model_second_fixed_batch.tflite"
        const val DECODER_FIXED_FILE = "sd_decoder_fixed_batch.tflite"
        private const val FIRST_INPUT_CONTEXT = "serving_default_args_0:0"
        private const val FIRST_INPUT_LATENT = "serving_default_args_0_1:0"
        private const val FIRST_INPUT_TEMB = "serving_default_args_0_2:0"
        private val DIFFUSION_INPUT_NAMES = listOf(
            "serving_default_args_0:0",
            "serving_default_args_0_1:0",
            "serving_default_args_0_2:0",
            "serving_default_args_0_3:0",
            "serving_default_args_0_4:0",
            "serving_default_args_0_5:0",
            "serving_default_args_0_6:0",
            "serving_default_args_0_7:0",
            "serving_default_args_0_8:0",
            "serving_default_args_0_9:0",
            "serving_default_args_0_10:0",
            "serving_default_args_0_11:0",
            "serving_default_args_0_12:0"
        )
        private val DIFFUSION_OUTPUT_NAMES = listOf(
            "StatefulPartitionedCall:6",
            "StatefulPartitionedCall:4",
            "StatefulPartitionedCall:0",
            "StatefulPartitionedCall:12",
            "serving_default_input_1:0",
            "StatefulPartitionedCall:11",
            "StatefulPartitionedCall:3",
            "StatefulPartitionedCall:10",
            "StatefulPartitionedCall:9",
            "StatefulPartitionedCall:5",
            "StatefulPartitionedCall:8",
            "StatefulPartitionedCall:7",
            "StatefulPartitionedCall:2"
        )
        private const val IMAGE_SIZE = 512
        private const val LATENT_SIZE = 64
        private const val LATENT_CHANNELS = 4
        private const val TEXT_EMBED_DIM = 768
        private val LATENT_COUNT = LATENT_SIZE * LATENT_SIZE * LATENT_CHANNELS
    }
}
