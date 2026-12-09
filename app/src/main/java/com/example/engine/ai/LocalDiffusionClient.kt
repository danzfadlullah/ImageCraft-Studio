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
import kotlin.random.Random

class LocalDiffusionClient {

    private val client: OkHttpClient by lazy {
        OkHttpClient.Builder()
            .connectTimeout(15, TimeUnit.SECONDS)
            .readTimeout(1800, TimeUnit.SECONDS)
            .writeTimeout(60, TimeUnit.SECONDS)
            .build()
    }

    suspend fun generateTextToImage(
        serverModel: InstalledAiModel,
        prompt: String,
        width: Int = 768,
        height: Int = 768
    ): Result<Bitmap> = withContext(Dispatchers.IO) {
        runCatching {
            val baseUrl = serverModel.localPathOrEndpoint.trimEnd('/')
            val w = alignMultipleOf8(width.coerceIn(512, 1024))
            val h = alignMultipleOf8(height.coerceIn(512, 1024))
            when (serverModel.format) {
                ModelFormat.A1111_SERVER -> callA1111Txt2Img(baseUrl, prompt, w, h)
                ModelFormat.COMFYUI_SERVER -> callComfyUiTxt2Img(baseUrl, prompt, w, h)
                else -> throw IllegalStateException("Selected server is not a Stable Diffusion / ComfyUI endpoint.")
            }
        }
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
                ModelFormat.COMFYUI_SERVER -> callComfyUiImg2Img(baseUrl, sourceBitmap, prompt)
                else -> throw IllegalStateException("Selected model is not a local diffusion server.")
            }
        }
    }

    private fun callA1111Txt2Img(
        baseUrl: String,
        prompt: String,
        width: Int,
        height: Int
    ): Bitmap {
        val payload = JSONObject().apply {
            put("prompt", "$prompt, masterpiece, sharp detail, cohesive lighting")
            put("negative_prompt", "blurry, deformed, artifacts, watermark, low quality")
            put("steps", 24)
            put("cfg_scale", 7.0)
            put("width", width)
            put("height", height)
        }
        val req = Request.Builder()
            .url("$baseUrl/sdapi/v1/txt2img")
            .post(payload.toString().toRequestBody("application/json".toMediaType()))
            .build()
        return executeA1111ImageRequest(req)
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
            put("width", alignMultipleOf8(source.width.coerceIn(512, 1024)))
            put("height", alignMultipleOf8(source.height.coerceIn(512, 1024)))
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
        return executeA1111ImageRequest(req)
    }

    private fun executeA1111ImageRequest(req: Request): Bitmap {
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

    private suspend fun callComfyUiTxt2Img(
        baseUrl: String,
        prompt: String,
        width: Int,
        height: Int
    ): Bitmap {
        val checkpoint = fetchComfyDefaultCheckpoint(baseUrl)
        val seed = Random.nextLong(1L, Long.MAX_VALUE / 2)
        val clientId = UUID.randomUUID().toString()
        val workflow = JSONObject().apply {
            put("prompt", JSONObject().apply {
                put("4", JSONObject().apply {
                    put("class_type", "CheckpointLoaderSimple")
                    put("inputs", JSONObject().apply { put("ckpt_name", checkpoint) })
                })
                put("5", JSONObject().apply {
                    put("class_type", "EmptyLatentImage")
                    put("inputs", JSONObject().apply {
                        put("width", width)
                        put("height", height)
                        put("batch_size", 1)
                    })
                })
                put("6", JSONObject().apply {
                    put("class_type", "CLIPTextEncode")
                    put("inputs", JSONObject().apply {
                        put("text", "$prompt, high detail, masterpiece")
                        put("clip", JSONArray().apply { put("4"); put(1) })
                    })
                })
                put("7", JSONObject().apply {
                    put("class_type", "CLIPTextEncode")
                    put("inputs", JSONObject().apply {
                        put("text", "blurry, deformed, watermark, low quality")
                        put("clip", JSONArray().apply { put("4"); put(1) })
                    })
                })
                put("3", JSONObject().apply {
                    put("class_type", "KSampler")
                    put("inputs", JSONObject().apply {
                        put("seed", seed)
                        put("steps", 22)
                        put("cfg", 7.0)
                        put("sampler_name", "euler")
                        put("scheduler", "normal")
                        put("denoise", 1.0)
                        put("model", JSONArray().apply { put("4"); put(0) })
                        put("positive", JSONArray().apply { put("6"); put(0) })
                        put("negative", JSONArray().apply { put("7"); put(0) })
                        put("latent_image", JSONArray().apply { put("5"); put(0) })
                    })
                })
                put("8", JSONObject().apply {
                    put("class_type", "VAEDecode")
                    put("inputs", JSONObject().apply {
                        put("samples", JSONArray().apply { put("3"); put(0) })
                        put("vae", JSONArray().apply { put("4"); put(2) })
                    })
                })
                put("9", JSONObject().apply {
                    put("class_type", "SaveImage")
                    put("inputs", JSONObject().apply {
                        put("filename_prefix", "ImageCraft")
                        put("images", JSONArray().apply { put("8"); put(0) })
                    })
                })
            })
            put("client_id", clientId)
        }
        return submitAndAwaitComfyUi(baseUrl, workflow)
    }

    private suspend fun callComfyUiImg2Img(
        baseUrl: String,
        source: Bitmap,
        prompt: String
    ): Bitmap {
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

        val checkpoint = fetchComfyDefaultCheckpoint(baseUrl)
        val seed = Random.nextLong(1L, Long.MAX_VALUE / 2)
        val clientId = UUID.randomUUID().toString()
        val workflow = JSONObject().apply {
            put("prompt", JSONObject().apply {
                put("1", JSONObject().apply {
                    put("class_type", "LoadImage")
                    put("inputs", JSONObject().apply { put("image", fileName) })
                })
                put("4", JSONObject().apply {
                    put("class_type", "CheckpointLoaderSimple")
                    put("inputs", JSONObject().apply { put("ckpt_name", checkpoint) })
                })
                put("5", JSONObject().apply {
                    put("class_type", "VAEEncode")
                    put("inputs", JSONObject().apply {
                        put("pixels", JSONArray().apply { put("1"); put(0) })
                        put("vae", JSONArray().apply { put("4"); put(2) })
                    })
                })
                put("6", JSONObject().apply {
                    put("class_type", "CLIPTextEncode")
                    put("inputs", JSONObject().apply {
                        put("text", "$prompt, photorealistic, seamless lighting")
                        put("clip", JSONArray().apply { put("4"); put(1) })
                    })
                })
                put("7", JSONObject().apply {
                    put("class_type", "CLIPTextEncode")
                    put("inputs", JSONObject().apply {
                        put("text", "blurry, deformed, watermark, artifacts")
                        put("clip", JSONArray().apply { put("4"); put(1) })
                    })
                })
                put("3", JSONObject().apply {
                    put("class_type", "KSampler")
                    put("inputs", JSONObject().apply {
                        put("seed", seed)
                        put("steps", 20)
                        put("cfg", 7.0)
                        put("sampler_name", "euler")
                        put("scheduler", "normal")
                        put("denoise", 0.55)
                        put("model", JSONArray().apply { put("4"); put(0) })
                        put("positive", JSONArray().apply { put("6"); put(0) })
                        put("negative", JSONArray().apply { put("7"); put(0) })
                        put("latent_image", JSONArray().apply { put("5"); put(0) })
                    })
                })
                put("8", JSONObject().apply {
                    put("class_type", "VAEDecode")
                    put("inputs", JSONObject().apply {
                        put("samples", JSONArray().apply { put("3"); put(0) })
                        put("vae", JSONArray().apply { put("4"); put(2) })
                    })
                })
                put("9", JSONObject().apply {
                    put("class_type", "SaveImage")
                    put("inputs", JSONObject().apply {
                        put("filename_prefix", "ImageCraftEdit")
                        put("images", JSONArray().apply { put("8"); put(0) })
                    })
                })
            })
            put("client_id", clientId)
        }
        return submitAndAwaitComfyUi(baseUrl, workflow)
    }

    private fun fetchComfyDefaultCheckpoint(baseUrl: String): String {
        return runCatching {
            val req = Request.Builder().url("$baseUrl/object_info/CheckpointLoaderSimple").get().build()
            client.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) return@use null
                val root = JSONObject(resp.body?.string().orEmpty())
                root.optJSONObject("CheckpointLoaderSimple")
                    ?.optJSONObject("input")
                    ?.optJSONObject("required")
                    ?.optJSONArray("ckpt_name")
                    ?.optJSONArray(0)
                    ?.optString(0)
                    ?.takeIf { it.isNotBlank() }
            }
        }.getOrNull() ?: "v1-5-pruned-emaonly.safetensors"
    }

    private suspend fun submitAndAwaitComfyUi(baseUrl: String, workflow: JSONObject): Bitmap {
        val promptReq = Request.Builder()
            .url("$baseUrl/prompt")
            .post(workflow.toString().toRequestBody("application/json".toMediaType()))
            .build()
        val promptId = client.newCall(promptReq).execute().use { resp ->
            if (!resp.isSuccessful) throw IllegalStateException("ComfyUI prompt HTTP ${resp.code}")
            JSONObject(resp.body?.string().orEmpty()).optString("prompt_id")
        }

        repeat(45) {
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
                                client.newCall(Request.Builder().url(viewUrl).get().build()).execute().use { imgResp ->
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
        }
        throw IllegalStateException("ComfyUI processing timed out or custom workflow nodes differed.")
    }

    private fun alignMultipleOf8(value: Int): Int = ((value + 4) / 8) * 8

    private fun bitmapToBase64(bitmap: Bitmap): String {
        val baos = ByteArrayOutputStream()
        bitmap.compress(Bitmap.CompressFormat.PNG, 100, baos)
        return Base64.encodeToString(baos.toByteArray(), Base64.NO_WRAP)
    }
}
