package com.example.engine.ai

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.util.Base64
import com.example.model.InstalledAiModel
import com.example.model.ModelFormat
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.MultipartBody
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject
import java.io.ByteArrayOutputStream
import java.util.UUID
import java.util.concurrent.TimeUnit

class LocalDiffusionClient {

    private val client: OkHttpClient by lazy {
        OkHttpClient.Builder()
            .connectTimeout(15, TimeUnit.SECONDS)
            .readTimeout(120, TimeUnit.SECONDS)
            .writeTimeout(60, TimeUnit.SECONDS)
            .build()
    }

    suspend fun inpaint(
        serverModel: InstalledAiModel,
        sourceBitmap: Bitmap,
        maskBitmap: Bitmap?,
        prompt: String
    ): Result<Bitmap> = withContext(Dispatchers.IO) {
        runCatching {
            val baseUrl = serverModel.localPathOrEndpoint.trimEnd('/')
            when (serverModel.format) {
                ModelFormat.A1111_SERVER -> callA1111Img2Img(baseUrl, sourceBitmap, maskBitmap, prompt)
                ModelFormat.COMFYUI_SERVER -> callComfyUi(baseUrl, sourceBitmap, prompt)
                else -> throw IllegalStateException("Selected model is not a local diffusion server.")
            }
        }
    }

    private fun callA1111Img2Img(
        baseUrl: String,
        source: Bitmap,
        mask: Bitmap?,
        prompt: String
    ): Bitmap {
        val initB64 = bitmapToBase64(source)
        val payload = JSONObject().apply {
            put("prompt", "$prompt, photorealistic, sharp studio lighting, natural textures")
            put("negative_prompt", "blurry, deformed, artifacts, watermark")
            put("steps", 22)
            put("denoising_strength", 0.52)
            put("width", source.width.coerceIn(512, 1024))
            put("height", source.height.coerceIn(512, 1024))
            put("init_images", JSONArray().apply { put(initB64) })
            if (mask != null) {
                put("mask", bitmapToBase64(mask))
                put("mask_blur", 6)
                put("inpainting_fill", 1)
                put("inpaint_full_res", true)
            }
        }

        val req = Request.Builder()
            .url("$baseUrl/sdapi/v1/img2img")
            .post(payload.toString().toRequestBody("application/json".toMediaType()))
            .build()

        client.newCall(req).execute().use { resp ->
            if (!resp.isSuccessful) {
                throw IllegalStateException("SD WebUI HTTP ${resp.code}")
            }
            val root = JSONObject(resp.body?.string().orEmpty())
            val b64Out = root.optJSONArray("images")?.optString(0).orEmpty()
            if (b64Out.isBlank()) throw IllegalStateException("SD WebUI returned no image.")
            val bytes = Base64.decode(b64Out.substringAfter(","), Base64.DEFAULT)
            return BitmapFactory.decodeByteArray(bytes, 0, bytes.size)
                ?: throw IllegalStateException("Failed to decode SD WebUI output.")
        }
    }

    private suspend fun callComfyUi(
        baseUrl: String,
        source: Bitmap,
        prompt: String
    ): Bitmap {
        // 1. Upload image to ComfyUI /upload/image
        val baos = ByteArrayOutputStream()
        source.compress(Bitmap.CompressFormat.PNG, 100, baos)
        val fileName = "ic_input_${UUID.randomUUID()}.png"
        val uploadBody = MultipartBody.Builder()
            .setType(MultipartBody.FORM)
            .addFormDataPart(
                "image",
                fileName,
                baos.toByteArray().toRequestBody("image/png".toMediaType())
            )
            .build()

        val uploadReq = Request.Builder()
            .url("$baseUrl/upload/image")
            .post(uploadBody)
            .build()
        client.newCall(uploadReq).execute().use { resp ->
            if (!resp.isSuccessful) throw IllegalStateException("ComfyUI upload HTTP ${resp.code}")
        }

        // 2. Enqueue simple LoadImage -> VAE/KSampler workflow if server has default checkpoint
        val clientId = UUID.randomUUID().toString()
        val workflow = JSONObject().apply {
            put("prompt", JSONObject().apply {
                put("1", JSONObject().apply {
                    put("class_type", "LoadImage")
                    put("inputs", JSONObject().apply { put("image", fileName) })
                })
                put("2", JSONObject().apply {
                    put("class_type", "CLIPTextEncode")
                    put("inputs", JSONObject().apply { put("text", prompt) })
                })
            })
            put("client_id", clientId)
        }
        val promptReq = Request.Builder()
            .url("$baseUrl/prompt")
            .post(workflow.toString().toRequestBody("application/json".toMediaType()))
            .build()
        val promptId = client.newCall(promptReq).execute().use { resp ->
            if (!resp.isSuccessful) throw IllegalStateException("ComfyUI prompt HTTP ${resp.code}")
            JSONObject(resp.body?.string().orEmpty()).optString("prompt_id")
        }

        // 3. Poll /history/{prompt_id}
        repeat(30) {
            delay(1000L)
            val histReq = Request.Builder().url("$baseUrl/history/$promptId").get().build()
            client.newCall(histReq).execute().use { resp ->
                if (resp.isSuccessful) {
                    val obj = JSONObject(resp.body?.string().orEmpty()).optJSONObject(promptId)
                    val outputs = obj?.optJSONObject("outputs")
                    if (outputs != null) {
                        val keys = outputs.keys()
                        while (keys.hasNext()) {
                            val node = outputs.optJSONObject(keys.next())
                            val images = node?.optJSONArray("images")
                            if (images != null && images.length() > 0) {
                                val imgMeta = images.getJSONObject(0)
                                val outName = imgMeta.getString("filename")
                                val sub = imgMeta.optString("subfolder")
                                val viewUrl = "$baseUrl/view?filename=$outName&subfolder=$sub&type=output"
                                val imgResp = client.newCall(Request.Builder().url(viewUrl).get().build()).execute()
                                val bytes = imgResp.body?.bytes()
                                if (bytes != null) {
                                    return BitmapFactory.decodeByteArray(bytes, 0, bytes.size)
                                        ?: throw IllegalStateException("Invalid ComfyUI bitmap")
                                }
                            }
                        }
                    }
                }
            }
        }
        throw IllegalStateException("ComfyUI processing timed out or custom workflow nodes differed.")
    }

    private fun bitmapToBase64(bitmap: Bitmap): String {
        val baos = ByteArrayOutputStream()
        bitmap.compress(Bitmap.CompressFormat.PNG, 100, baos)
        return Base64.encodeToString(baos.toByteArray(), Base64.NO_WRAP)
    }
}
