package com.example.engine.ai

import android.content.Context
import android.net.Uri
import android.provider.OpenableColumns
import com.example.data.local.InstalledModelDao
import com.example.data.local.InstalledModelEntity
import com.example.model.DeviceCapabilityProfile
import com.example.model.HfModelSummary
import com.example.model.HfRepoFile
import com.example.model.ImageModelSpec
import com.example.model.InstalledAiModel
import com.example.model.ModelFormat
import com.example.model.ModelSource
import com.squareup.moshi.Moshi
import com.squareup.moshi.kotlin.reflect.KotlinJsonAdapterFactory
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.logging.HttpLoggingInterceptor
import retrofit2.Retrofit
import retrofit2.converter.moshi.MoshiConverterFactory
import java.io.File
import java.io.FileOutputStream
import java.util.UUID
import java.util.concurrent.TimeUnit
import kotlin.coroutines.coroutineContext

data class DownloadProgress(
    val bytesRead: Long,
    val totalBytes: Long
) {
    val fraction: Float
        get() = if (totalBytes > 0L) (bytesRead.toFloat() / totalBytes.toFloat()).coerceIn(0f, 1f) else 0f
}

class ModelHubRepository(
    private val context: Context,
    private val installedModelDao: InstalledModelDao
) {
    private val modelsDir: File
        get() = File(context.filesDir, "models").apply { if (!exists()) mkdirs() }

    private val moshi: Moshi = Moshi.Builder()
        .addLast(KotlinJsonAdapterFactory())
        .build()

    private val okHttpClient: OkHttpClient by lazy {
        val logging = HttpLoggingInterceptor().apply {
            level = HttpLoggingInterceptor.Level.BASIC
        }
        OkHttpClient.Builder()
            .addInterceptor(logging)
            .connectTimeout(30, TimeUnit.SECONDS)
            .readTimeout(120, TimeUnit.SECONDS)
            .writeTimeout(60, TimeUnit.SECONDS)
            .build()
    }

    private val hfApi: HuggingFaceApiService by lazy {
        Retrofit.Builder()
            .baseUrl("https://huggingface.co/")
            .client(okHttpClient)
            .addConverterFactory(MoshiConverterFactory.create(moshi))
            .build()
            .create(HuggingFaceApiService::class.java)
    }

    fun observeInstalledModels(): Flow<List<InstalledAiModel>> =
        installedModelDao.observeAllModels().map { list -> list.map { it.toDomain() } }

    fun observeActiveModel(): Flow<InstalledAiModel?> =
        installedModelDao.observeActiveModel().map { it?.toDomain() }

    suspend fun getActiveModel(): InstalledAiModel? =
        installedModelDao.getActiveModel()?.toDomain()

    suspend fun setActiveModel(modelId: String) = withContext(Dispatchers.IO) {
        installedModelDao.setActiveModel(modelId)
    }

    suspend fun deactivateAllModels() = withContext(Dispatchers.IO) {
        installedModelDao.clearActiveModel()
    }

    suspend fun deleteModel(model: InstalledAiModel) = withContext(Dispatchers.IO) {
        installedModelDao.deleteModelById(model.id)
        if (model.source != ModelSource.LOCAL_ENDPOINT) {
            runCatching { File(model.localPathOrEndpoint).delete() }
        }
    }

    suspend fun searchHuggingFaceModels(
        query: String,
        hfToken: String?
    ): Result<List<HfModelSummary>> = withContext(Dispatchers.IO) {
        runCatching {
            val auth = hfToken?.trim()?.takeIf { it.isNotEmpty() }?.let { "Bearer $it" }
            val effectiveQuery = query.trim().ifEmpty { "litertlm" }
            val resp = hfApi.searchModels(query = effectiveQuery, limit = 25, authHeader = auth)
            if (!resp.isSuccessful) {
                throw IllegalStateException("Hugging Face HTTP ${resp.code()}")
            }
            val body = resp.body().orEmpty()
            body.map { dto ->
                val tags = dto.tags.orEmpty()
                HfModelSummary(
                    id = dto.id,
                    author = dto.author ?: dto.id.substringBefore("/"),
                    downloads = dto.downloads ?: 0L,
                    likes = dto.likes ?: 0,
                    tags = tags.take(6),
                    isPrivate = dto.isPrivate ?: false,
                    isGated = tags.any { it.contains("gated", ignoreCase = true) }
                )
            }
        }
    }

    suspend fun listRepoModelFiles(
        repoId: String,
        profile: DeviceCapabilityProfile,
        hfToken: String?
    ): Result<List<HfRepoFile>> = withContext(Dispatchers.IO) {
        runCatching {
            val auth = hfToken?.trim()?.takeIf { it.isNotEmpty() }?.let { "Bearer $it" }
            val resp = hfApi.listRepoFiles(repoId = repoId, revision = "main", authHeader = auth)
            if (!resp.isSuccessful) {
                throw IllegalStateException("Hugging Face HTTP ${resp.code()}")
            }
            resp.body().orEmpty()
                .filter { it.type == "file" }
                .mapNotNull { entry ->
                    val format = inferFormatFromName(entry.path) ?: return@mapNotNull null
                    val size = entry.size ?: 0L
                    HfRepoFile(
                        path = entry.path,
                        sizeBytes = size,
                        format = format,
                        compatibility = DeviceProfiler.rateCompatibility(profile, size)
                    )
                }
                .sortedBy { it.sizeBytes }
        }
    }

    suspend fun downloadFromHuggingFace(
        repoId: String,
        filePath: String,
        displayName: String,
        minRamGb: Double,
        hfToken: String?,
        onProgress: (DownloadProgress) -> Unit
    ): Result<InstalledAiModel> = withContext(Dispatchers.IO) {
        runCatching {
            val auth = hfToken?.trim()?.takeIf { it.isNotEmpty() }?.let { "Bearer $it" }
            val resp = hfApi.downloadFile(
                repoId = repoId,
                revision = "main",
                filePath = filePath,
                authHeader = auth
            )
            if (!resp.isSuccessful) {
                if (resp.code() == 401 || resp.code() == 403) {
                    throw IllegalStateException("Auth required (HTTP ${resp.code()}): gated repo needs Hugging Face Token")
                }
                throw IllegalStateException("Download failed (HTTP ${resp.code()})")
            }

            val body = resp.body() ?: throw IllegalStateException("Empty response body")
            val totalBytes = body.contentLength()
            val cleanFileName = filePath.substringAfterLast("/")
            val targetFile = File(modelsDir, "${System.currentTimeMillis()}_$cleanFileName")
            val tempFile = File(modelsDir, "${targetFile.name}.part")

            try {
                body.byteStream().use { input ->
                    FileOutputStream(tempFile).use { output ->
                        val buffer = ByteArray(16 * 1024)
                        var bytesRead = 0L
                        var read: Int
                        while (input.read(buffer).also { read = it } != -1) {
                            coroutineContext.ensureActive()
                            output.write(buffer, 0, read)
                            bytesRead += read
                            onProgress(DownloadProgress(bytesRead, totalBytes))
                        }
                        output.flush()
                    }
                }
                if (!tempFile.renameTo(targetFile)) {
                    tempFile.copyTo(targetFile, overwrite = true)
                    tempFile.delete()
                }
            } catch (e: Exception) {
                tempFile.delete()
                throw e
            }

            val format = inferFormatFromName(cleanFileName) ?: ModelFormat.LITERTLM
            val id = UUID.randomUUID().toString()
            val entity = InstalledModelEntity(
                id = id,
                displayName = displayName,
                source = ModelSource.HUGGING_FACE.name,
                format = format.name,
                repoOrOrigin = repoId,
                localPathOrEndpoint = targetFile.absolutePath,
                sizeBytes = targetFile.length(),
                minRamGb = minRamGb,
                isActive = true,
                addedAtMillis = System.currentTimeMillis()
            )
            installedModelDao.clearActiveModel()
            installedModelDao.upsertModel(entity)
            entity.toDomain()
        }
    }

    /**
     * Imports a local model weight file outside Hugging Face using Android SAF (OpenDocument).
     */
    suspend fun importLocalModelUri(
        uri: Uri,
        onProgress: (DownloadProgress) -> Unit
    ): Result<InstalledAiModel> = withContext(Dispatchers.IO) {
        runCatching {
            val fileName = resolveFileName(uri) ?: "custom_model.litertlm"
            val format = inferFormatFromName(fileName)
                ?: throw IllegalArgumentException("Unsupported model format. Use .litertlm, .task, .gguf, .tflite, or .onnx")

            val targetFile = File(modelsDir, "${System.currentTimeMillis()}_$fileName")
            val totalBytes = resolveFileSize(uri)

            context.contentResolver.openInputStream(uri)?.use { input ->
                FileOutputStream(targetFile).use { output ->
                    val buffer = ByteArray(16 * 1024)
                    var copied = 0L
                    var read: Int
                    while (input.read(buffer).also { read = it } != -1) {
                        coroutineContext.ensureActive()
                        output.write(buffer, 0, read)
                        copied += read
                        onProgress(DownloadProgress(copied, totalBytes))
                    }
                    output.flush()
                }
            } ?: throw IllegalStateException("Unable to read selected file")

            val sizeMb = targetFile.length() / (1024.0 * 1024.0)
            val estRam = ((sizeMb / 1024.0) * 1.65 + 1.2).coerceAtLeast(1.5)
            val id = UUID.randomUUID().toString()
            val entity = InstalledModelEntity(
                id = id,
                displayName = fileName.substringBeforeLast("."),
                source = ModelSource.LOCAL_FILE.name,
                format = format.name,
                repoOrOrigin = "Local Device Import",
                localPathOrEndpoint = targetFile.absolutePath,
                sizeBytes = targetFile.length(),
                minRamGb = estRam,
                isActive = true,
                addedAtMillis = System.currentTimeMillis()
            )
            installedModelDao.clearActiveModel()
            installedModelDao.upsertModel(entity)
            entity.toDomain()
        }
    }

    /**
     * Downloads model weights directly from an external URL outside Hugging Face.
     */
    suspend fun importFromCustomUrl(
        url: String,
        displayNameInput: String,
        onProgress: (DownloadProgress) -> Unit
    ): Result<InstalledAiModel> = withContext(Dispatchers.IO) {
        runCatching {
            val trimmedUrl = url.trim()
            require(trimmedUrl.startsWith("https://") || trimmedUrl.startsWith("http://")) {
                "URL must start with http:// or https://"
            }
            val inferredName = trimmedUrl.substringAfterLast("/").substringBefore("?").ifBlank { "external_model.litertlm" }
            val format = inferFormatFromName(inferredName) ?: ModelFormat.GGUF

            val request = Request.Builder().url(trimmedUrl).build()
            val response = okHttpClient.newCall(request).execute()
            if (!response.isSuccessful) {
                throw IllegalStateException("HTTP ${response.code}")
            }
            val body = response.body ?: throw IllegalStateException("Empty body")
            val totalBytes = body.contentLength()
            val targetFile = File(modelsDir, "${System.currentTimeMillis()}_$inferredName")
            val tempFile = File(modelsDir, "${targetFile.name}.part")

            try {
                body.byteStream().use { input ->
                    FileOutputStream(tempFile).use { output ->
                        val buffer = ByteArray(16 * 1024)
                        var bytesRead = 0L
                        var read: Int
                        while (input.read(buffer).also { read = it } != -1) {
                            coroutineContext.ensureActive()
                            output.write(buffer, 0, read)
                            bytesRead += read
                            onProgress(DownloadProgress(bytesRead, totalBytes))
                        }
                        output.flush()
                    }
                }
                if (!tempFile.renameTo(targetFile)) {
                    tempFile.copyTo(targetFile, overwrite = true)
                    tempFile.delete()
                }
            } catch (e: Exception) {
                tempFile.delete()
                throw e
            }

            val sizeMb = targetFile.length() / (1024.0 * 1024.0)
            val estRam = ((sizeMb / 1024.0) * 1.65 + 1.2).coerceAtLeast(1.5)
            val id = UUID.randomUUID().toString()
            val finalName = displayNameInput.trim().ifBlank { inferredName.substringBeforeLast(".") }
            val entity = InstalledModelEntity(
                id = id,
                displayName = finalName,
                source = ModelSource.CUSTOM_URL.name,
                format = format.name,
                repoOrOrigin = trimmedUrl,
                localPathOrEndpoint = targetFile.absolutePath,
                sizeBytes = targetFile.length(),
                minRamGb = estRam,
                isActive = true,
                addedAtMillis = System.currentTimeMillis()
            )
            installedModelDao.clearActiveModel()
            installedModelDao.upsertModel(entity)
            entity.toDomain()
        }
    }

    /**
     * Downloads a complete on-device text-to-image model set (diffusion
     * weights + CLIP tokenizer files) into stable filenames the
     * [OnDeviceDiffusionEngine] expects, then registers a marker entry.
     */
    suspend fun downloadImageModelSet(
        spec: ImageModelSpec,
        hfToken: String?,
        onProgress: (DownloadProgress) -> Unit
    ): Result<InstalledAiModel> = withContext(Dispatchers.IO) {
        runCatching {
            val auth = hfToken?.trim()?.takeIf { it.isNotEmpty() }?.let { "Bearer $it" }
            val tokenizerDir = File(modelsDir, "tokenizer").apply { mkdirs() }
            val jobs = spec.files.map { file ->
                Triple(spec.repoId, file, File(modelsDir, file.substringAfterLast("/")))
            } + listOf(
                Triple(spec.tokenizerRepoId, "vocab.json", File(tokenizerDir, "vocab.json")),
                Triple(spec.tokenizerRepoId, "merges.txt", File(tokenizerDir, "merges.txt"))
            )
            var completedForProgress = 0L
            jobs.forEach { (repoId, filePath, target) ->
                if (target.exists() && target.length() > 0L) {
                    completedForProgress += target.length()
                    onProgress(DownloadProgress(completedForProgress, -1L))
                    return@forEach
                }
                val resp = hfApi.downloadFile(repoId, "main", filePath, auth)
                if (!resp.isSuccessful) {
                    throw IllegalStateException("Download failed (HTTP ${resp.code()}): $filePath")
                }
                val body = resp.body() ?: throw IllegalStateException("Empty response: $filePath")
                val tempFile = File(target.parentFile, target.name + ".part")
                body.byteStream().use { input ->
                    FileOutputStream(tempFile).use { output ->
                        val buffer = ByteArray(64 * 1024)
                        var read: Int
                        while (input.read(buffer).also { read = it } != -1) {
                            coroutineContext.ensureActive()
                            output.write(buffer, 0, read)
                        }
                        output.flush()
                    }
                }
                if (!tempFile.renameTo(target)) {
                    tempFile.copyTo(target, overwrite = true)
                    tempFile.delete()
                }
                completedForProgress += target.length()
                onProgress(DownloadProgress(completedForProgress, -1L))
                AppLogger.i("ModelHub", "downloaded $filePath (${target.length() / (1024 * 1024)} MB)")
            }
            val entity = InstalledModelEntity(
                id = spec.id,
                displayName = spec.displayName,
                source = ModelSource.HUGGING_FACE.name,
                format = ModelFormat.TFLITE.name,
                repoOrOrigin = spec.repoId,
                localPathOrEndpoint = modelsDir.absolutePath,
                sizeBytes = spec.sizeMb * 1024L * 1024L,
                minRamGb = spec.minRamGb,
                isActive = false,
                addedAtMillis = System.currentTimeMillis()
            )
            installedModelDao.upsertModel(entity)
            AppLogger.i("ModelHub", "on-device image model ready: ${spec.displayName}")
            entity.toDomain()
        }
    }

    /**
     * Registers an external OpenAI-compatible local runtime endpoint (e.g., Termux llama.cpp or Ollama).
     */
    suspend fun registerExternalEndpoint(
        displayName: String,
        endpointUrl: String,
        modelIdentifier: String,
        format: ModelFormat = ModelFormat.OPENAI_ENDPOINT
    ): Result<InstalledAiModel> = withContext(Dispatchers.IO) {
        runCatching {
            val cleanUrl = endpointUrl.trim().trimEnd('/')
            require(cleanUrl.startsWith("http://") || cleanUrl.startsWith("https://")) {
                "Endpoint must start with http:// or https://"
            }
            val cleanModel = modelIdentifier.trim().ifBlank { "local-model" }
            val id = UUID.randomUUID().toString()
            val entity = InstalledModelEntity(
                id = id,
                displayName = displayName.trim().ifBlank { cleanModel },
                source = ModelSource.LOCAL_ENDPOINT.name,
                format = format.name,
                repoOrOrigin = cleanModel,
                localPathOrEndpoint = cleanUrl,
                sizeBytes = 0L,
                minRamGb = 0.5,
                isActive = true,
                addedAtMillis = System.currentTimeMillis()
            )
            installedModelDao.clearActiveModel()
            installedModelDao.upsertModel(entity)
            entity.toDomain()
        }
    }

    /**
     * Registers the in-app loopback diffusion server once, so prompt-based
     * generation works offline without any external WebUI/ComfyUI host.
     * Idempotent; never disturbs the currently active model.
     */
    suspend fun ensureEmbeddedDiffusionServer(baseUrl: String) = withContext(Dispatchers.IO) {
        val existing = installedModelDao.observeAllModels().first()
        if (existing.any {
                it.format == ModelFormat.A1111_SERVER.name && it.localPathOrEndpoint == baseUrl
            }
        ) {
            AppLogger.i("ModelHub", "embedded SD server already registered at $baseUrl")
            return@withContext
        }
        installedModelDao.upsertModel(
            InstalledModelEntity(
                id = "embedded-sd-server",
                displayName = "Embedded SD Server (in-app)",
                source = ModelSource.LOCAL_ENDPOINT.name,
                format = ModelFormat.A1111_SERVER.name,
                repoOrOrigin = "embedded-procedural",
                localPathOrEndpoint = baseUrl,
                sizeBytes = 0L,
                minRamGb = 0.5,
                isActive = false,
                addedAtMillis = System.currentTimeMillis()
            )
        )
        AppLogger.i("ModelHub", "registered embedded SD server at $baseUrl")
    }

    private fun inferFormatFromName(name: String): ModelFormat? {
        val lower = name.lowercase()
        return when {
            lower.endsWith(".litertlm") -> ModelFormat.LITERTLM
            lower.endsWith(".task") -> ModelFormat.MEDIAPIPE_TASK
            lower.endsWith(".gguf") -> ModelFormat.GGUF
            lower.endsWith(".tflite") -> ModelFormat.TFLITE
            lower.endsWith(".onnx") -> ModelFormat.ONNX
            else -> null
        }
    }

    private fun resolveFileName(uri: Uri): String? {
        context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)
            ?.use { cursor ->
                if (cursor.moveToFirst()) {
                    val idx = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                    if (idx >= 0) return cursor.getString(idx)
                }
            }
        return uri.lastPathSegment?.substringAfterLast("/")
    }

    private fun resolveFileSize(uri: Uri): Long {
        context.contentResolver.query(uri, arrayOf(OpenableColumns.SIZE), null, null, null)
            ?.use { cursor ->
                if (cursor.moveToFirst()) {
                    val idx = cursor.getColumnIndex(OpenableColumns.SIZE)
                    if (idx >= 0) return cursor.getLong(idx)
                }
            }
        return -1L
    }

    private fun InstalledModelEntity.toDomain(): InstalledAiModel = InstalledAiModel(
        id = id,
        displayName = displayName,
        source = runCatching { ModelSource.valueOf(source) }.getOrDefault(ModelSource.LOCAL_FILE),
        format = runCatching { ModelFormat.valueOf(format) }.getOrDefault(ModelFormat.LITERTLM),
        repoOrOrigin = repoOrOrigin,
        localPathOrEndpoint = localPathOrEndpoint,
        sizeBytes = sizeBytes,
        minRamGb = minRamGb,
        isActive = isActive,
        addedAtMillis = addedAtMillis
    )
}
