package com.example.engine.ai

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.util.Base64
import android.util.Log
import com.example.model.CloudGeminiPath
import com.example.model.CurvePoint
import com.example.model.EditorAiPlan
import com.example.model.FilterPreset
import com.example.model.StudioAiAction
import com.google.firebase.Firebase
import com.google.firebase.ai.GenerativeModel
import com.google.firebase.ai.ai
import com.google.firebase.ai.type.ImagePart
import com.google.firebase.ai.type.QuotaExceededException
import com.google.firebase.ai.type.RequestTimeoutException
import com.google.firebase.ai.type.ResponseModality
import com.google.firebase.ai.type.Schema
import com.google.firebase.ai.type.ServerException
import com.google.firebase.ai.type.ThinkingLevel
import com.google.firebase.ai.type.content
import com.google.firebase.ai.type.generationConfig
import com.google.firebase.ai.type.thinkingConfig
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject
import java.io.ByteArrayOutputStream
import java.util.concurrent.TimeUnit

private const val TAG = "CloudGeminiClient"
private const val PRIMARY_TIMEOUT_MS = 25_000L
private const val FALLBACK_TIMEOUT_MS = 35_000L
private const val IMAGE_TIMEOUT_MS = 60_000L

private val TRANSIENT_HTTP_REGEX = Regex("\\b(?:429|503|504)\\b")
private val NON_TRANSIENT_HTTP_REGEX = Regex("\\b(?:400|401|403)\\b")
private val TRANSIENT_PHRASES = listOf(
    "unavailable",
    "overloaded",
    "high demand",
    "resource exhausted",
    "resource_exhausted",
    "quota",
    "rate limit",
    "too many requests",
    "deadline exceeded"
)

class CloudGeminiClient {

    private val httpClient: OkHttpClient by lazy {
        OkHttpClient.Builder()
            .connectTimeout(20, TimeUnit.SECONDS)
            .readTimeout(65, TimeUnit.SECONDS)
            .writeTimeout(30, TimeUnit.SECONDS)
            .build()
    }

    private val planSchema: Schema by lazy {
        Schema.obj(
            properties = mapOf(
                "assistantReply" to Schema.string(description = "Concise helpful reply in the user's language"),
                "actionType" to Schema.enumeration(
                    values = listOf(
                        "PARAMETRIC_GRADE",
                        "REMOVE_BG",
                        "IMAGE_EDIT_PIXEL",
                        "UPSCALE_2X",
                        "UPSCALE_4X"
                    ),
                    description = "Use IMAGE_EDIT_PIXEL for retouching clothes, styling hair, changing outfits, replacing background with a scene, or drawing/removing objects"
                ),
                "editInstruction" to Schema.string(description = "Detailed visual instruction for pixel editing if actionType is IMAGE_EDIT_PIXEL"),
                "exposure" to Schema.double(description = "Range -1.0 to 1.0"),
                "contrast" to Schema.double(description = "Range -0.8 to 0.8"),
                "highlights" to Schema.double(description = "Range -0.8 to 0.8"),
                "shadows" to Schema.double(description = "Range -0.8 to 0.8"),
                "saturation" to Schema.double(description = "Range -1.0 to 0.8"),
                "vibrance" to Schema.double(description = "Range -0.8 to 0.8"),
                "temperature" to Schema.double(description = "Range -0.8 to 0.8"),
                "sharpness" to Schema.double(description = "Range 0.0 to 1.0"),
                "filterPreset" to Schema.enumeration(
                    values = FilterPreset.entries.map { it.name },
                    description = "Best matching color preset or NONE"
                ),
                "curveStyle" to Schema.enumeration(
                    values = listOf("NONE", "S_CURVE", "MATTE", "HIGH_KEY"),
                    description = "Tone curve preset"
                )
            ),
            optionalProperties = listOf("editInstruction", "curveStyle")
        )
    }

    private fun planConfig(level: ThinkingLevel) = generationConfig {
        responseMimeType = "application/json"
        responseSchema = planSchema
        maxOutputTokens = 4096
        thinkingConfig = thinkingConfig {
            thinkingLevel = level
        }
    }

    private val primaryPlanModel: GenerativeModel by lazy {
        Firebase.ai.generativeModel(
            modelName = "gemini-4-hydrogen",
            generationConfig = planConfig(ThinkingLevel.LOW)
        )
    }

    private val fallbackPlanModel: GenerativeModel by lazy {
        Firebase.ai.generativeModel(
            modelName = "gemini-3.5-flash-lite",
            generationConfig = planConfig(ThinkingLevel.MINIMAL)
        )
    }

    private val firebaseImageEditModel: GenerativeModel by lazy {
        Firebase.ai.generativeModel(
            modelName = "gemini-nano-banana-2.1",
            generationConfig = generationConfig {
                responseModalities = listOf(ResponseModality.IMAGE)
            }
        )
    }

    suspend fun planEditorPrompt(
        prompt: String,
        canvasBitmap: Bitmap?,
        hasTargetMask: Boolean,
        path: CloudGeminiPath,
        personalApiKey: String
    ): Result<EditorAiPlan> = withContext(Dispatchers.IO) {
        val scaledInput = canvasBitmap?.let { scaleForCloudPayload(it, maxDim = 1024) }
        try {
            val maskNote = if (hasTargetMask) {
                "The user brushed a specific region of interest (Amber Gold highlight mask) to target this edit."
            } else {
                "No manual mask brush was painted; infer target subject/clothes/hair/scene from the prompt."
            }
            val systemContext = """
                You are an AI Photo Editor inside ImageCraft Studio.
                Analyze the photo and user request: "$prompt".
                $maskNote
                Choose IMAGE_EDIT_PIXEL whenever the user wants to tidy/iron clothes, change or style hair, replace background with a new scene, draw/add objects, or retouch people/objects.
                Choose PARAMETRIC_GRADE for lighting, exposure, mood, filter, or color-curve changes.
                Choose REMOVE_BG if user only wants transparent background removal.
                Choose UPSCALE_2X or UPSCALE_4X if user asks to upscale or increase resolution.
                Reply in the same language as the user prompt inside assistantReply.
            """.trimIndent()

            val jsonRaw = if (path == CloudGeminiPath.PERSONAL_API_KEY && personalApiKey.isNotBlank()) {
                callPersonalRestPlan(
                    apiKey = personalApiKey,
                    instruction = systemContext,
                    bitmap = scaledInput
                )
            } else {
                val inputContent = content {
                    if (scaledInput != null) image(scaledInput)
                    text(systemContext)
                }
                runFirebaseWithFallback { model ->
                    val sb = StringBuilder()
                    model.generateContentStream(inputContent).collect { chunk ->
                        chunk.text?.let { sb.append(it) }
                    }
                    sb.toString()
                }
            }

            if (jsonRaw.isBlank()) {
                return@withContext Result.failure(IllegalStateException("Gemini returned an empty response."))
            }

            val plan = parseJsonPlan(
                raw = jsonRaw,
                originalPrompt = prompt,
                hasTargetMask = hasTargetMask,
                engineLabel = if (path == CloudGeminiPath.PERSONAL_API_KEY) {
                    "Gemini Cloud · Personal Key"
                } else {
                    "Gemini Cloud · Firebase AI"
                }
            )
            Result.success(plan)
        } catch (e: TimeoutCancellationException) {
            Log.e(TAG, "Cloud Gemini planning timed out", e)
            Result.failure(IllegalStateException("Gemini Cloud timed out. Please try again."))
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.e(TAG, "Cloud Gemini planning failed", e)
            Result.failure(e)
        } finally {
            if (scaledInput != null && scaledInput !== canvasBitmap && !scaledInput.isRecycled) {
                scaledInput.recycle()
            }
        }
    }

    suspend fun editOrGenerateImage(
        prompt: String,
        sourceBitmap: Bitmap?,
        targetMaskBitmap: Bitmap?,
        path: CloudGeminiPath,
        personalApiKey: String
    ): Result<Bitmap> = withContext(Dispatchers.IO) {
        val scaledSource = sourceBitmap?.let { scaleForCloudPayload(it, maxDim = 1280) }
        val scaledMask = targetMaskBitmap?.let { scaleForCloudPayload(it, maxDim = 1280) }
        try {
            val fullInstruction = buildString {
                append(prompt.trim())
                if (scaledSource != null && scaledMask != null) {
                    append(". Focus the edit ONLY inside the highlighted white region shown in the second reference mask image, keeping everything outside untouched and photorealistic.")
                } else if (scaledSource != null) {
                    append(". Preserve original facial identity, composition, and natural lighting seamlessly.")
                }
            }

            val outBitmap = if (path == CloudGeminiPath.PERSONAL_API_KEY && personalApiKey.isNotBlank()) {
                callPersonalRestImageEdit(
                    apiKey = personalApiKey,
                    instruction = fullInstruction,
                    source = scaledSource,
                    mask = scaledMask
                )
            } else {
                withTimeout(IMAGE_TIMEOUT_MS) {
                    val promptContent = content {
                        if (scaledSource != null) image(scaledSource)
                        if (scaledMask != null) image(scaledMask)
                        text(fullInstruction)
                    }
                    val response = firebaseImageEditModel.generateContent(promptContent)
                    val imagePart = response.candidates.firstOrNull()
                        ?.content?.parts?.filterIsInstance<ImagePart>()
                        ?.firstOrNull()
                    imagePart?.image
                }
            }

            if (outBitmap != null) {
                Result.success(outBitmap)
            } else {
                Result.failure(IllegalStateException("Gemini image model returned no image."))
            }
        } catch (e: TimeoutCancellationException) {
            Log.e(TAG, "Cloud Gemini image edit timed out", e)
            Result.failure(IllegalStateException("Gemini image generation timed out after 60s."))
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.e(TAG, "Cloud Gemini image edit failed", e)
            Result.failure(e)
        } finally {
            if (scaledSource != null && scaledSource !== sourceBitmap && !scaledSource.isRecycled) {
                scaledSource.recycle()
            }
            if (scaledMask != null && scaledMask !== targetMaskBitmap && !scaledMask.isRecycled) {
                scaledMask.recycle()
            }
        }
    }

    private suspend fun <T> runFirebaseWithFallback(block: suspend (GenerativeModel) -> T): T {
        try {
            return withTimeout(PRIMARY_TIMEOUT_MS) { block(primaryPlanModel) }
        } catch (e: TimeoutCancellationException) {
            currentCoroutineContext().ensureActive()
            Log.w(TAG, "Primary gemini-4-hydrogen timed out, failing over to gemini-3.5-flash-lite", e)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            if (!isTransientFailure(e)) throw e
            Log.w(TAG, "Primary gemini-4-hydrogen transient error, failing over", e)
        }
        return withTimeout(FALLBACK_TIMEOUT_MS) { block(fallbackPlanModel) }
    }

    private fun isTransientFailure(e: Exception): Boolean {
        if (e is RequestTimeoutException || e is QuotaExceededException) return true
        if (e is ServerException) {
            val msg = e.message.orEmpty().lowercase()
            if ("app check" in msg || NON_TRANSIENT_HTTP_REGEX.containsMatchIn(msg)) return false
            return TRANSIENT_HTTP_REGEX.containsMatchIn(msg) || TRANSIENT_PHRASES.any { it in msg }
        }
        return false
    }

    private suspend fun callPersonalRestPlan(
        apiKey: String,
        instruction: String,
        bitmap: Bitmap?
    ): String {
        val parts = JSONArray().apply {
            if (bitmap != null) {
                put(bitmapToInlinePart(bitmap))
            }
            put(JSONObject().apply {
                put(
                    "text",
                    "$instruction\nRespond ONLY with raw JSON keys: assistantReply, actionType (PARAMETRIC_GRADE|REMOVE_BG|IMAGE_EDIT_PIXEL|UPSCALE_2X|UPSCALE_4X), editInstruction, exposure, contrast, highlights, shadows, saturation, vibrance, temperature, sharpness, filterPreset, curveStyle."
                )
            })
        }
        val body = JSONObject().apply {
            put("contents", JSONArray().apply {
                put(JSONObject().apply { put("parts", parts) })
            })
            put("generationConfig", JSONObject().apply {
                put("responseMimeType", "application/json")
                put("maxOutputTokens", 4096)
            })
        }

        val models = listOf("gemini-4-hydrogen", "gemini-3.5-flash-lite")
        var lastError: Exception? = null
        for ((index, model) in models.withIndex()) {
            val timeoutMs = if (index == 0) PRIMARY_TIMEOUT_MS else FALLBACK_TIMEOUT_MS
            try {
                return withTimeout(timeoutMs) {
                    val req = Request.Builder()
                        .url("https://generativelanguage.googleapis.com/v1beta/models/$model:generateContent")
                        .header("x-goog-api-key", apiKey)
                        .post(body.toString().toRequestBody("application/json".toMediaType()))
                        .build()
                    httpClient.newCall(req).execute().use { resp ->
                        val text = resp.body?.string().orEmpty()
                        if (!resp.isSuccessful) {
                            val errMsg = extractApiError(text, resp.code)
                            if (resp.code in listOf(429, 503, 504)) {
                                throw QuotaOrTransientHttpException(errMsg)
                            }
                            throw NonRetryableHttpException(errMsg)
                        }
                        val root = JSONObject(text)
                        root.optJSONArray("candidates")
                            ?.optJSONObject(0)
                            ?.optJSONObject("content")
                            ?.optJSONArray("parts")
                            ?.optJSONObject(0)
                            ?.optString("text")
                            .orEmpty()
                    }
                }
            } catch (e: NonRetryableHttpException) {
                throw e
            } catch (e: CancellationException) {
                if (e is TimeoutCancellationException && index == 0) {
                    currentCoroutineContext().ensureActive()
                    lastError = e
                    continue
                }
                throw e
            } catch (e: Exception) {
                lastError = e
                if (index == models.lastIndex) throw e
            }
        }
        throw lastError ?: IllegalStateException("Personal Gemini API call failed")
    }

    private suspend fun callPersonalRestImageEdit(
        apiKey: String,
        instruction: String,
        source: Bitmap?,
        mask: Bitmap?
    ): Bitmap? {
        val parts = JSONArray().apply {
            if (source != null) put(bitmapToInlinePart(source))
            if (mask != null) put(bitmapToInlinePart(mask))
            put(JSONObject().apply { put("text", instruction) })
        }
        val body = JSONObject().apply {
            put("contents", JSONArray().apply {
                put(JSONObject().apply { put("parts", parts) })
            })
            put("generationConfig", JSONObject().apply {
                put("responseModalities", JSONArray().apply { put("IMAGE") })
            })
        }

        return withTimeout(IMAGE_TIMEOUT_MS) {
            val req = Request.Builder()
                .url("https://generativelanguage.googleapis.com/v1beta/models/gemini-nano-banana-2.1:generateContent")
                .header("x-goog-api-key", apiKey)
                .post(body.toString().toRequestBody("application/json".toMediaType()))
                .build()
            httpClient.newCall(req).execute().use { resp ->
                val text = resp.body?.string().orEmpty()
                if (!resp.isSuccessful) {
                    throw IllegalStateException(extractApiError(text, resp.code))
                }
                val root = JSONObject(text)
                val outParts = root.optJSONArray("candidates")
                    ?.optJSONObject(0)
                    ?.optJSONObject("content")
                    ?.optJSONArray("parts") ?: return@use null
                for (i in 0 until outParts.length()) {
                    val part = outParts.optJSONObject(i) ?: continue
                    val inlineData = part.optJSONObject("inlineData") ?: part.optJSONObject("inline_data")
                    val b64 = inlineData?.optString("data").orEmpty()
                    if (b64.isNotBlank()) {
                        val bytes = Base64.decode(b64, Base64.DEFAULT)
                        return@use BitmapFactory.decodeByteArray(bytes, 0, bytes.size)
                    }
                }
                null
            }
        }
    }

    private fun parseJsonPlan(
        raw: String,
        originalPrompt: String,
        hasTargetMask: Boolean,
        engineLabel: String
    ): EditorAiPlan {
        val obj = JSONObject(raw)
        val reply = obj.optString("assistantReply").ifBlank { originalPrompt }
        val actionType = obj.optString("actionType", "PARAMETRIC_GRADE")
        val actions = mutableListOf<StudioAiAction>()

        when (actionType) {
            "REMOVE_BG" -> actions += StudioAiAction.RemoveBackground
            "UPSCALE_2X" -> actions += StudioAiAction.Upscale(2)
            "UPSCALE_4X" -> actions += StudioAiAction.Upscale(4)
            "IMAGE_EDIT_PIXEL" -> {
                val editText = obj.optString("editInstruction").ifBlank { originalPrompt }
                actions += StudioAiAction.CloudGeminiImageEdit(
                    prompt = editText,
                    targetAreaOnly = hasTargetMask
                )
            }
            else -> {
                val filter = runCatching {
                    FilterPreset.valueOf(obj.optString("filterPreset", "NONE"))
                }.getOrDefault(FilterPreset.NONE)
                actions += StudioAiAction.AdjustTone(
                    summary = reply,
                    exposure = obj.optDouble("exposure", 0.0).toFloat(),
                    contrast = obj.optDouble("contrast", 0.0).toFloat(),
                    highlights = obj.optDouble("highlights", 0.0).toFloat(),
                    shadows = obj.optDouble("shadows", 0.0).toFloat(),
                    saturation = obj.optDouble("saturation", 0.0).toFloat(),
                    vibrance = obj.optDouble("vibrance", 0.0).toFloat(),
                    temperature = obj.optDouble("temperature", 0.0).toFloat(),
                    sharpness = obj.optDouble("sharpness", 0.0).toFloat()
                )
                if (filter != FilterPreset.NONE) {
                    actions += StudioAiAction.ApplyFilter(filter, 0.85f)
                }
                when (obj.optString("curveStyle", "NONE")) {
                    "S_CURVE" -> actions += StudioAiAction.AdjustCurves(
                        "S-Curve",
                        listOf(
                            CurvePoint(0f, 0f),
                            CurvePoint(0.25f, 0.19f),
                            CurvePoint(0.75f, 0.82f),
                            CurvePoint(1f, 1f)
                        )
                    )
                    "MATTE" -> actions += StudioAiAction.AdjustCurves(
                        "Matte",
                        listOf(
                            CurvePoint(0f, 0.10f),
                            CurvePoint(0.28f, 0.27f),
                            CurvePoint(0.75f, 0.78f),
                            CurvePoint(1f, 0.94f)
                        )
                    )
                    "HIGH_KEY" -> actions += StudioAiAction.AdjustCurves(
                        "High Key",
                        listOf(
                            CurvePoint(0f, 0.04f),
                            CurvePoint(0.42f, 0.56f),
                            CurvePoint(1f, 1f)
                        )
                    )
                }
            }
        }
        return EditorAiPlan(
            assistantReply = reply,
            actions = actions,
            engineLabel = engineLabel
        )
    }

    private fun bitmapToInlinePart(bitmap: Bitmap): JSONObject {
        val baos = ByteArrayOutputStream()
        bitmap.compress(Bitmap.CompressFormat.JPEG, 88, baos)
        val b64 = Base64.encodeToString(baos.toByteArray(), Base64.NO_WRAP)
        return JSONObject().apply {
            put("inlineData", JSONObject().apply {
                put("mimeType", "image/jpeg")
                put("data", b64)
            })
        }
    }

    private fun scaleForCloudPayload(bitmap: Bitmap, maxDim: Int): Bitmap {
        val longest = maxOf(bitmap.width, bitmap.height)
        if (longest <= maxDim) return bitmap
        val ratio = maxDim.toFloat() / longest.toFloat()
        val w = (bitmap.width * ratio).toInt().coerceAtLeast(1)
        val h = (bitmap.height * ratio).toInt().coerceAtLeast(1)
        return Bitmap.createScaledBitmap(bitmap, w, h, true)
    }

    private fun extractApiError(body: String, code: Int): String {
        return runCatching {
            val msg = JSONObject(body).optJSONObject("error")?.optString("message").orEmpty()
            if (msg.isNotBlank()) "Gemini API ($code): $msg" else "Gemini API HTTP $code"
        }.getOrDefault("Gemini API HTTP $code")
    }

    private class QuotaOrTransientHttpException(msg: String) : Exception(msg)
    private class NonRetryableHttpException(msg: String) : Exception(msg)
}
