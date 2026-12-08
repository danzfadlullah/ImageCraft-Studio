package com.example.data.local

import android.content.ContentValues
import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.ImageDecoder
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import com.example.model.CurveAdjustments
import com.example.model.EditorLayer
import com.example.model.LayerBlendMode
import com.example.model.LayerType
import com.example.model.ProjectDocumentState
import com.example.model.ToneAdjustments
import com.squareup.moshi.Moshi
import com.squareup.moshi.kotlin.reflect.KotlinJsonAdapterFactory
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileOutputStream
import java.util.UUID

enum class ExportFormat(val mimeType: String, val extension: String) {
    PNG("image/png", "png"),
    JPEG("image/jpeg", "jpg")
}

class ProjectRepository(
    private val context: Context,
    private val projectDao: ProjectDao,
    private val presetDao: PresetDao
) {
    private val moshi: Moshi = Moshi.Builder()
        .addLast(KotlinJsonAdapterFactory())
        .build()
    private val documentAdapter = moshi.adapter(ProjectDocumentState::class.java)
    private val toneAdapter = moshi.adapter(ToneAdjustments::class.java)
    private val curvesAdapter = moshi.adapter(CurveAdjustments::class.java)

    private val projectsRootDir: File
        get() = File(context.filesDir, "projects").apply { if (!exists()) mkdirs() }

    fun observeAllProjects(): Flow<List<ProjectEntity>> = projectDao.observeAllProjects()

    fun observePresets(): Flow<List<PresetEntity>> = presetDao.observePresets()

    fun projectDir(projectId: String): File =
        File(projectsRootDir, projectId).apply { if (!exists()) mkdirs() }

    fun layerImageFile(projectId: String, fileName: String): File =
        File(projectDir(projectId), fileName)

    suspend fun loadDocument(projectId: String): ProjectDocumentState? = withContext(Dispatchers.IO) {
        val entity = projectDao.getProjectById(projectId) ?: return@withContext null
        runCatching { documentAdapter.fromJson(entity.documentJson) }.getOrNull()
    }

    suspend fun createProjectFromUri(uri: Uri, title: String): ProjectDocumentState? =
        withContext(Dispatchers.IO) {
            val bitmap = decodeUriSafely(uri, maxDimension = 2048) ?: return@withContext null
            createProjectFromBitmap(bitmap, title)
        }

    suspend fun createProjectFromDrawable(drawableResId: Int, title: String): ProjectDocumentState? =
        withContext(Dispatchers.IO) {
            val opts = BitmapFactory.Options().apply { inPreferredConfig = Bitmap.Config.ARGB_8888 }
            val raw = BitmapFactory.decodeResource(context.resources, drawableResId, opts)
                ?: return@withContext null
            val scaled = scaleDownIfNeeded(raw, 2048)
            if (scaled !== raw) raw.recycle()
            createProjectFromBitmap(scaled, title)
        }

    suspend fun createBlankProject(
        title: String,
        width: Int = 1080,
        height: Int = 1350,
        backgroundColorArgb: Int = 0xFF161920.toInt()
    ): ProjectDocumentState = withContext(Dispatchers.IO) {
        val projectId = UUID.randomUUID().toString()
        val layerId = UUID.randomUUID().toString()
        val bitmap = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888).apply {
            eraseColor(backgroundColorArgb)
        }
        val fileName = "layer_${layerId}.png"
        saveBitmapPng(layerImageFile(projectId, fileName), bitmap)
        val doc = ProjectDocumentState(
            projectId = projectId,
            title = title,
            canvasWidth = width,
            canvasHeight = height,
            layers = listOf(
                EditorLayer(
                    id = layerId,
                    name = "Background",
                    type = LayerType.SOLID_COLOR,
                    imageFileName = fileName,
                    solidColorArgb = backgroundColorArgb,
                    visible = true,
                    opacity = 1f,
                    blendMode = LayerBlendMode.NORMAL
                )
            ),
            activeLayerId = layerId
        )
        saveProject(doc, bitmap)
        bitmap.recycle()
        doc
    }

    suspend fun createProjectFromBitmap(bitmap: Bitmap, title: String): ProjectDocumentState =
        withContext(Dispatchers.IO) {
            val projectId = UUID.randomUUID().toString()
            val layerId = UUID.randomUUID().toString()
            val fileName = "layer_${layerId}.png"
            val working = if (bitmap.config != Bitmap.Config.ARGB_8888) {
                bitmap.copy(Bitmap.Config.ARGB_8888, false)
            } else {
                bitmap
            }
            saveBitmapPng(layerImageFile(projectId, fileName), working)
            val doc = ProjectDocumentState(
                projectId = projectId,
                title = title,
                canvasWidth = working.width,
                canvasHeight = working.height,
                layers = listOf(
                    EditorLayer(
                        id = layerId,
                        name = "Base Photo",
                        type = LayerType.IMAGE,
                        imageFileName = fileName,
                        visible = true,
                        opacity = 1f,
                        blendMode = LayerBlendMode.NORMAL
                    )
                ),
                activeLayerId = layerId
            )
            saveProject(doc, working)
            if (working !== bitmap) working.recycle()
            doc
        }

    suspend fun saveLayerBitmap(projectId: String, fileName: String, bitmap: Bitmap) =
        withContext(Dispatchers.IO) {
            saveBitmapPng(layerImageFile(projectId, fileName), bitmap)
        }

    suspend fun loadLayerBitmap(projectId: String, fileName: String, maxDimension: Int? = null): Bitmap? =
        withContext(Dispatchers.IO) {
            val file = layerImageFile(projectId, fileName)
            if (!file.exists()) return@withContext null
            val bitmap = BitmapFactory.decodeFile(
                file.absolutePath,
                BitmapFactory.Options().apply { inPreferredConfig = Bitmap.Config.ARGB_8888 }
            ) ?: return@withContext null
            if (maxDimension != null) {
                val scaled = scaleDownIfNeeded(bitmap, maxDimension)
                if (scaled !== bitmap) bitmap.recycle()
                scaled
            } else {
                bitmap
            }
        }

    suspend fun decodeUriToLayerBitmap(uri: Uri, maxDimension: Int = 2048): Bitmap? =
        withContext(Dispatchers.IO) {
            decodeUriSafely(uri, maxDimension)
        }

    suspend fun saveProject(document: ProjectDocumentState, previewThumbnail: Bitmap?) =
        withContext(Dispatchers.IO) {
            val thumbFile = File(projectDir(document.projectId), "thumb.jpg")
            if (previewThumbnail != null && !previewThumbnail.isRecycled) {
                val thumb = scaleDownIfNeeded(previewThumbnail, 360)
                FileOutputStream(thumbFile).use { out ->
                    thumb.compress(Bitmap.CompressFormat.JPEG, 86, out)
                }
                if (thumb !== previewThumbnail) thumb.recycle()
            }
            val entity = ProjectEntity(
                projectId = document.projectId,
                title = document.title,
                canvasWidth = document.canvasWidth,
                canvasHeight = document.canvasHeight,
                layerCount = document.layers.size,
                thumbnailPath = if (thumbFile.exists()) thumbFile.absolutePath else null,
                documentJson = documentAdapter.toJson(document),
                updatedAtMillis = System.currentTimeMillis()
            )
            projectDao.upsertProject(entity)
        }

    suspend fun deleteProject(projectId: String) = withContext(Dispatchers.IO) {
        projectDao.deleteProjectById(projectId)
        projectDir(projectId).deleteRecursively()
    }

    suspend fun saveUserPreset(name: String, tone: ToneAdjustments, curves: CurveAdjustments) =
        withContext(Dispatchers.IO) {
            presetDao.upsertPreset(
                PresetEntity(
                    presetId = UUID.randomUUID().toString(),
                    name = name,
                    toneJson = toneAdapter.toJson(tone),
                    curvesJson = curvesAdapter.toJson(curves),
                    createdAtMillis = System.currentTimeMillis()
                )
            )
        }

    fun decodePreset(entity: PresetEntity): Pair<ToneAdjustments, CurveAdjustments>? {
        val tone = runCatching { toneAdapter.fromJson(entity.toneJson) }.getOrNull() ?: return null
        val curves = runCatching { curvesAdapter.fromJson(entity.curvesJson) }.getOrNull() ?: return null
        return tone to curves
    }

    suspend fun exportToGallery(
        bitmap: Bitmap,
        baseName: String,
        format: ExportFormat
    ): Uri? = withContext(Dispatchers.IO) {
        val cleanName = baseName.replace(Regex("[^A-Za-z0-9_\\-]"), "_").ifBlank { "ImageCraft" }
        val fileName = "${cleanName}_${System.currentTimeMillis()}.${format.extension}"
        val values = ContentValues().apply {
            put(MediaStore.Images.Media.DISPLAY_NAME, fileName)
            put(MediaStore.Images.Media.MIME_TYPE, format.mimeType)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                put(MediaStore.Images.Media.RELATIVE_PATH, "${Environment.DIRECTORY_PICTURES}/ImageCraft Studio")
                put(MediaStore.Images.Media.IS_PENDING, 1)
            }
        }
        val resolver = context.contentResolver
        val uri = resolver.insert(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, values)
            ?: return@withContext null
        try {
            resolver.openOutputStream(uri)?.use { out ->
                val compressFormat = when (format) {
                    ExportFormat.PNG -> Bitmap.CompressFormat.PNG
                    ExportFormat.JPEG -> Bitmap.CompressFormat.JPEG
                }
                val quality = if (format == ExportFormat.PNG) 100 else 95
                if (!bitmap.compress(compressFormat, quality, out)) {
                    throw IllegalStateException("Compression failed")
                }
            } ?: throw IllegalStateException("Unable to open MediaStore stream")

            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                val doneValues = ContentValues().apply {
                    put(MediaStore.Images.Media.IS_PENDING, 0)
                }
                resolver.update(uri, doneValues, null, null)
            }
            uri
        } catch (e: Exception) {
            resolver.delete(uri, null, null)
            null
        }
    }

    private fun saveBitmapPng(file: File, bitmap: Bitmap) {
        FileOutputStream(file).use { out ->
            bitmap.compress(Bitmap.CompressFormat.PNG, 100, out)
        }
    }

    private fun decodeUriSafely(uri: Uri, maxDimension: Int): Bitmap? {
        return try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                val source = ImageDecoder.createSource(context.contentResolver, uri)
                ImageDecoder.decodeBitmap(source) { decoder, info, _ ->
                    decoder.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
                    decoder.isMutableRequired = true
                    val maxSide = maxOf(info.size.width, info.size.height)
                    if (maxSide > maxDimension) {
                        val ratio = maxDimension.toFloat() / maxSide.toFloat()
                        decoder.setTargetSize(
                            (info.size.width * ratio).toInt().coerceAtLeast(1),
                            (info.size.height * ratio).toInt().coerceAtLeast(1)
                        )
                    }
                }
            } else {
                val boundsOpts = BitmapFactory.Options().apply { inJustDecodeBounds = true }
                context.contentResolver.openInputStream(uri)?.use { stream ->
                    BitmapFactory.decodeStream(stream, null, boundsOpts)
                }
                var sample = 1
                var maxSide = maxOf(boundsOpts.outWidth, boundsOpts.outHeight)
                while (maxSide / sample > maxDimension) {
                    sample *= 2
                }
                val decodeOpts = BitmapFactory.Options().apply {
                    inSampleSize = sample
                    inPreferredConfig = Bitmap.Config.ARGB_8888
                }
                val decoded = context.contentResolver.openInputStream(uri)?.use { stream ->
                    BitmapFactory.decodeStream(stream, null, decodeOpts)
                } ?: return null
                val scaled = scaleDownIfNeeded(decoded, maxDimension)
                if (scaled !== decoded) decoded.recycle()
                scaled
            }
        } catch (_: Exception) {
            null
        }
    }

    companion object {
        fun scaleDownIfNeeded(bitmap: Bitmap, maxSide: Int): Bitmap {
            val w = bitmap.width
            val h = bitmap.height
            val currentMax = maxOf(w, h)
            if (currentMax <= maxSide) return bitmap
            val scale = maxSide.toFloat() / currentMax.toFloat()
            val nw = (w * scale).toInt().coerceAtLeast(1)
            val nh = (h * scale).toInt().coerceAtLeast(1)
            return Bitmap.createScaledBitmap(bitmap, nw, nh, true)
        }
    }
}
