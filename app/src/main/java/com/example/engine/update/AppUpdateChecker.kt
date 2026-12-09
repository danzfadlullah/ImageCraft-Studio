package com.example.engine.update

import android.content.Context
import android.os.Build
import com.squareup.moshi.KotlinJsonAdapterFactory
import com.squareup.moshi.Moshi
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.Request
import java.io.File
import java.io.IOException
import java.util.concurrent.TimeUnit
import okhttp3.OkHttpClient

data class AvailableUpdate(
    val versionName: String,
    val tagName: String,
    val releaseName: String,
    val apkUrl: String,
    val apkSizeBytes: Long,
    val releaseNotes: String = ""
)

// Sentinels for manual-check feedback; UI maps them to localized strings.
const val UPDATE_UP_TO_DATE = "UPDATE_UP_TO_DATE"
const val UPDATE_CHECK_FAILED = "UPDATE_CHECK_FAILED"

sealed interface AppUpdateState {
    data object Idle : AppUpdateState
    data class Available(val update: AvailableUpdate) : AppUpdateState
    data class Downloading(val update: AvailableUpdate, val fraction: Float) : AppUpdateState
    data class ReadyToInstall(val update: AvailableUpdate, val file: File) : AppUpdateState
    data class Failed(val update: AvailableUpdate) : AppUpdateState
}

/** Compares dotted numeric versions ("v1.0.3" vs "1.0.2"); missing parts count as 0. */
fun compareVersions(a: String, b: String): Int {
    fun parts(v: String): List<Int> = v.trim().removePrefix("v").removePrefix("V")
        .split('.')
        .map { seg -> seg.takeWhile { it.isDigit() }.toIntOrNull() ?: 0 }
    val pa = parts(a)
    val pb = parts(b)
    for (i in 0 until maxOf(pa.size, pb.size)) {
        val diff = (pa.getOrElse(i) { 0 } - pb.getOrElse(i) { 0 })
        if (diff != 0) return diff
    }
    return 0
}

fun isNewerVersion(remote: String, current: String): Boolean = compareVersions(remote, current) > 0

/**
 * Checks GitHub Releases for a newer APK and downloads it for installation.
 * Distribution is sideload-style (no Play Store), so updates come from the
 * repository's latest release assets. All failures are silent at check time;
 * only download failures surface to the user.
 */
class AppUpdateChecker(private val appContext: Context) {

    private val httpClient: OkHttpClient by lazy {
        OkHttpClient.Builder()
            .connectTimeout(15, TimeUnit.SECONDS)
            .readTimeout(30, TimeUnit.SECONDS)
            .writeTimeout(15, TimeUnit.SECONDS)
            .build()
    }

    suspend fun checkLatest(): Result<AvailableUpdate?> = withContext(Dispatchers.IO) {
        runCatching {
            val request = Request.Builder()
                .url("https://api.github.com/repos/danzfadlullah/ImageCraft-Studio/releases/latest")
                .header("Accept", "application/vnd.github+json")
                .header("User-Agent", "ImageCraft-Studio")
                .build()
            httpClient.newCall(request).execute().use { response ->
                if (!response.isSuccessful) throw IOException("HTTP ${response.code}")
                val body = response.body?.string() ?: throw IOException("Empty response")
                parseLatestRelease(body, preferredAbi = Build.SUPPORTED_ABIS.firstOrNull())
            }
        }
    }

    suspend fun download(
        update: AvailableUpdate,
        onProgress: (Float) -> Unit
    ): Result<File> = withContext(Dispatchers.IO) {
        runCatching {
            val dir = File(appContext.cacheDir, "updates").apply { mkdirs() }
            val target = File(dir, "ImageCraft-Studio-${update.versionName}.apk")
            val partial = File(dir, target.name + ".part")
            val request = Request.Builder()
                .url(update.apkUrl)
                .header("User-Agent", "ImageCraft-Studio")
                .build()
            httpClient.newCall(request).execute().use { response ->
                if (!response.isSuccessful) throw IOException("HTTP ${response.code}")
                val body = response.body ?: throw IOException("Empty body")
                val source = body.byteStream()
                val total = body.contentLength()
                    .takeIf { it > 0 } ?: update.apkSizeBytes.takeIf { it > 0 } ?: -1L
                var downloaded = 0L
                var lastPercent = -1
                partial.outputStream().use { out ->
                    val buffer = ByteArray(64 * 1024)
                    while (true) {
                        val read = source.read(buffer)
                        if (read < 0) break
                        out.write(buffer, 0, read)
                        downloaded += read
                        if (total > 0) {
                            val percent = (downloaded * 100 / total).toInt()
                            if (percent != lastPercent) {
                                lastPercent = percent
                                onProgress(downloaded.toFloat() / total)
                            }
                        }
                    }
                }
            }
            if (partial.renameTo(target)) target else throw IOException("Could not finalize download")
        }
    }

    companion object {
        fun extractChangelog(body: String): String {
            if (body.isBlank()) return ""
            val headingIndex = body.indexOf("## Changelog")
            if (headingIndex >= 0) {
                return body.substring(headingIndex).trim().take(4000)
            }
            return body.lineSequence()
                .filter { !it.contains("virustotal.com") && !it.startsWith("VirusTotal:") }
                .joinToString("\n")
                .trim()
                .take(1500)
        }

        private data class GithubReleaseDto(
            val tag_name: String = "",
            val name: String = "",
            val body: String = "",
            val assets: List<GithubAssetDto> = emptyList()
        )

        private data class GithubAssetDto(
            val name: String = "",
            val size: Long = 0L,
            val browser_download_url: String = ""
        )

        private val releaseAdapter by lazy {
            Moshi.Builder().add(KotlinJsonAdapterFactory()).build()
                .adapter(GithubReleaseDto::class.java)
        }

        fun parseLatestRelease(json: String, preferredAbi: String? = null): AvailableUpdate? {
            val root = runCatching { releaseAdapter.fromJson(json) }.getOrNull() ?: return null
            val tagName = root.tag_name.ifBlank { return null }
            val versionName = tagName.removePrefix("v").removePrefix("V")
            val apkAssets = root.assets.filter { asset ->
                asset.name.endsWith(".apk", ignoreCase = true) && asset.browser_download_url.isNotBlank()
            }
            val chosen = apkAssets.firstOrNull { asset ->
                preferredAbi != null && asset.name.contains(preferredAbi, ignoreCase = true)
            } ?: apkAssets.firstOrNull() ?: return null
            return AvailableUpdate(
                versionName = versionName,
                tagName = tagName,
                releaseName = root.name.ifBlank { tagName },
                apkUrl = chosen.browser_download_url,
                apkSizeBytes = chosen.size,
                releaseNotes = extractChangelog(root.body)
            )
        }
    }
}
