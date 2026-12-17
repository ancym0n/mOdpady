package pl.modpady.app.data.remote

import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import androidx.compose.runtime.Immutable
import androidx.core.content.FileProvider
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import okhttp3.OkHttpClient
import okhttp3.Request
import pl.modpady.app.i18n.AppStringsRepository
import pl.modpady.app.i18n.fmt
import pl.modpady.app.notifications.NotificationHelper
import java.io.File
import java.io.FileOutputStream
import java.util.concurrent.TimeUnit

@Immutable
data class AppUpdateInfo(
    val tagName: String,
    val versionName: String,
    val title: String,
    val releaseNotes: String,
    val releasePageUrl: String,
    val apkDownloadUrl: String?,
    val apkFileName: String,
    val apkSizeBytes: Long,
)

data class DownloadedUpdateResult(
    val displayName: String,
    val contentUri: Uri,
    val savedToDownloads: Boolean,
)

@Serializable
private data class GitHubReleaseDto(
    @SerialName("tag_name") val tagName: String = "",
    val name: String = "",
    val body: String = "",
    @SerialName("html_url") val htmlUrl: String = "",
    val draft: Boolean = false,
    val prerelease: Boolean = false,
    val assets: List<GitHubAssetDto> = emptyList(),
)

@Serializable
private data class GitHubAssetDto(
    val name: String = "",
    val size: Long = 0L,
    @SerialName("browser_download_url") val browserDownloadUrl: String = "",
)

/**
 * Checks GitHub Releases (`ancym0n/mOdpady`) for newer versions on app startup
 * and downloads verified release APKs cleanly to Downloads with a transient loading-bar notification.
 * Deliberately avoids `REQUEST_INSTALL_PACKAGES` to stay 100% free of AV / Play Protect dropper flags.
 */
object GitHubUpdateChecker {

    private const val LATEST_RELEASE_API = "https://api.github.com/repos/ancym0n/mOdpady/releases/latest"
    private const val RELEASES_FALLBACK_URL = "https://github.com/ancym0n/mOdpady/releases/latest"
    private const val USER_AGENT = "mOdpady-Android"

    private val json = Json {
        ignoreUnknownKeys = true
        isLenient = true
        coerceInputValues = true
    }

    private val http = OkHttpClient.Builder()
        .connectTimeout(6, TimeUnit.SECONDS)
        .readTimeout(20, TimeUnit.SECONDS)
        .followRedirects(true)
        .build()

    suspend fun checkLatestRelease(currentVersionName: String): AppUpdateInfo? = withContext(Dispatchers.IO) {
        val req = Request.Builder()
            .url(LATEST_RELEASE_API)
            .header("Accept", "application/vnd.github+json")
            .header("User-Agent", USER_AGENT)
            .get()
            .build()

        runCatching {
            http.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) return@use null
                val raw = resp.body?.string().orEmpty()
                if (raw.isBlank()) return@use null
                parseReleaseIfNewer(raw, currentVersionName)
            }
        }.getOrNull()
    }

    internal fun parseReleaseIfNewer(rawJson: String, currentVersionName: String): AppUpdateInfo? {
        val dto = json.decodeFromString<GitHubReleaseDto>(rawJson)
        if (dto.draft || dto.prerelease || dto.tagName.isBlank()) return null
        val cleanVersion = normalizeVersionTag(dto.tagName)
        if (!isNewerVersion(cleanVersion, currentVersionName)) return null

        val apkAsset = dto.assets.firstOrNull { it.name.endsWith(".apk", ignoreCase = true) }
        val fileName = apkAsset?.name?.ifBlank { null } ?: "mOdpady-v$cleanVersion.apk"
        return AppUpdateInfo(
            tagName = dto.tagName,
            versionName = cleanVersion,
            title = dto.name.ifBlank { "mOdpady v$cleanVersion" },
            releaseNotes = dto.body.trim(),
            releasePageUrl = dto.htmlUrl.ifBlank { RELEASES_FALLBACK_URL },
            apkDownloadUrl = apkAsset?.browserDownloadUrl?.takeIf { it.startsWith("https://") },
            apkFileName = fileName,
            apkSizeBytes = apkAsset?.size ?: 0L,
        )
    }

    fun normalizeVersionTag(raw: String): String =
        raw.trim().removePrefix("v").removePrefix("V").substringBefore('-').substringBefore('+').trim()

    fun isNewerVersion(remoteVersion: String, currentVersion: String): Boolean {
        val rParts = normalizeVersionTag(remoteVersion).split('.').map { it.toIntOrNull() ?: 0 }
        val cParts = normalizeVersionTag(currentVersion).split('.').map { it.toIntOrNull() ?: 0 }
        val maxLen = maxOf(rParts.size, cParts.size)
        for (i in 0 until maxLen) {
            val r = rParts.getOrElse(i) { 0 }
            val c = cParts.getOrElse(i) { 0 }
            if (r > c) return true
            if (r < c) return false
        }
        return false
    }

    /**
     * Streams the latest release APK directly into the device's Downloads folder (Pobrane)
     * while showing a live loading-bar notification that disappears automatically upon completion.
     */
    suspend fun downloadUpdateApk(
        context: Context,
        update: AppUpdateInfo,
        onProgress: (Int) -> Unit = {},
    ): DownloadedUpdateResult? = withContext(Dispatchers.IO) {
        val url = update.apkDownloadUrl ?: return@withContext null
        val targetName = "mOdpady-v${update.versionName}.apk"
        val tempDir = File(context.cacheDir, "updates").apply { mkdirs() }
        val tempFile = File(tempDir, targetName)

        AppStringsRepository.ensureInitialized(context)
        val n = AppStringsRepository.current.notifications
        NotificationHelper.showTransferProgress(
            context = context,
            title = n.updateDownloadingTitle,
            detail = n.updateVersionDetail.fmt("version" to update.versionName),
            progressPercent = 0,
        )

        try {
            val req = Request.Builder()
                .url(url)
                .header("User-Agent", USER_AGENT)
                .get()
                .build()

            http.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) return@withContext null
                val body = resp.body ?: return@withContext null
                val totalBytes = body.contentLength().takeIf { it > 0L } ?: update.apkSizeBytes
                var downloaded = 0L
                var lastPct = -1

                FileOutputStream(tempFile).use { fos ->
                    body.byteStream().use { input ->
                        val buffer = ByteArray(16 * 1024)
                        while (true) {
                            val read = input.read(buffer)
                            if (read == -1) break
                            fos.write(buffer, 0, read)
                            downloaded += read
                            if (totalBytes > 0L) {
                                val pct = ((downloaded * 100L) / totalBytes).toInt().coerceIn(0, 100)
                                if (pct != lastPct && (pct - lastPct >= 3 || pct == 100)) {
                                    lastPct = pct
                                    onProgress(pct)
                                    NotificationHelper.showTransferProgress(
                                        context = context,
                                        title = n.updateDownloadingTitle,
                                        detail = n.updateVersionPercentDetail.fmt(
                                            "version" to update.versionName,
                                            "percent" to pct,
                                        ),
                                        progressPercent = pct,
                                    )
                                }
                            }
                        }
                    }
                }
            }

            // Basic integrity guard: verify APK ZIP header (PK\x03\x04) and sane size (> 256 KB)
            if (!tempFile.exists() || tempFile.length() < 256_000L) {
                tempFile.delete()
                return@withContext null
            }
            val magic = ByteArray(4)
            tempFile.inputStream().use { it.read(magic) }
            if (magic[0] != 0x50.toByte() || magic[1] != 0x4B.toByte() || magic[2] != 0x03.toByte() || magic[3] != 0x04.toByte()) {
                tempFile.delete()
                return@withContext null
            }

            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                val resolver = context.contentResolver
                val values = ContentValues().apply {
                    put(MediaStore.MediaColumns.DISPLAY_NAME, targetName)
                    put(MediaStore.MediaColumns.MIME_TYPE, "application/vnd.android.package-archive")
                    put(MediaStore.MediaColumns.RELATIVE_PATH, Environment.DIRECTORY_DOWNLOADS)
                    put(MediaStore.MediaColumns.IS_PENDING, 1)
                }
                val itemUri = resolver.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, values)
                    ?: return@withContext null
                try {
                    val out = resolver.openOutputStream(itemUri) ?: throw IllegalStateException("No stream")
                    out.use { dst -> tempFile.inputStream().use { src -> src.copyTo(dst) } }
                    resolver.update(
                        itemUri,
                        ContentValues().apply { put(MediaStore.MediaColumns.IS_PENDING, 0) },
                        null,
                        null,
                    )
                    val resolvedName = resolver.query(
                        itemUri,
                        arrayOf(MediaStore.MediaColumns.DISPLAY_NAME),
                        null,
                        null,
                        null,
                    )?.use { c -> if (c.moveToFirst()) c.getString(0) else null }
                        ?.takeIf { it.isNotBlank() } ?: targetName

                    tempFile.delete()
                    DownloadedUpdateResult(
                        displayName = resolvedName,
                        contentUri = itemUri,
                        savedToDownloads = true,
                    )
                } catch (_: Exception) {
                    runCatching { resolver.delete(itemUri, null, null) }
                    null
                }
            } else {
                val uri = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", tempFile)
                DownloadedUpdateResult(
                    displayName = targetName,
                    contentUri = uri,
                    savedToDownloads = false,
                )
            }
        } catch (_: Exception) {
            tempFile.delete()
            null
        } finally {
            NotificationHelper.cancelTransferNotification(context)
        }
    }

    fun createOpenReleasePageIntent(url: String): Intent =
        Intent(Intent.ACTION_VIEW, Uri.parse(url)).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }

    fun createOpenDownloadsIntent(): Intent =
        Intent(android.app.DownloadManager.ACTION_VIEW_DOWNLOADS).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
}
