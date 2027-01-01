package com.example.data.download

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.core.content.FileProvider
import com.example.data.zip.ZipGuardrailValidator
import com.example.domain.model.DownloadProgressState
import com.example.domain.model.DownloadStatus
import com.example.domain.model.ReleaseAssetItem
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.File
import java.io.RandomAccessFile
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.TimeUnit

class ApkDownloadManager(
    private val context: Context
) {
    private val httpClient = OkHttpClient.Builder()
        .connectTimeout(20, TimeUnit.SECONDS)
        .readTimeout(60, TimeUnit.SECONDS)
        .followRedirects(true)
        .build()

    private val pauseFlags = ConcurrentHashMap<String, Boolean>()

    private val _downloads = MutableStateFlow<Map<String, DownloadProgressState>>(emptyMap())
    val downloads: StateFlow<Map<String, DownloadProgressState>> = _downloads.asStateFlow()

    fun pauseDownload(assetId: String) {
        pauseFlags[assetId] = true
    }

    suspend fun startOrResumeDownload(asset: ReleaseAssetItem) = withContext(Dispatchers.IO) {
        val url = asset.downloadUrl
        if (!url.startsWith("https://") && !url.startsWith("http://10.0.2.2") && !url.startsWith("http://localhost")) {
            _downloads.update {
                it + (asset.id to DownloadProgressState(
                    assetId = asset.id,
                    status = DownloadStatus.FAILED,
                    bytesDownloaded = 0L,
                    totalBytes = asset.sizeBytes,
                    speedBytesPerSec = 0L,
                    errorMessage = "Download URL must use HTTPS."
                ))
            }
            return@withContext
        }

        pauseFlags[asset.id] = false
        val targetDir = File(context.filesDir, "apks").apply { mkdirs() }
        val safeName = asset.apkFileName.replace(Regex("[^a-zA-Z0-9._-]"), "_")
        val partFile = File(targetDir, "$safeName.part")
        val finalFile = File(targetDir, safeName)

        if (finalFile.exists() && finalFile.length() > 0L) {
            val verified = ZipGuardrailValidator.computeSha256(finalFile).equals(asset.sha256Checksum, ignoreCase = true)
            if (verified || asset.sha256Checksum.isBlank()) {
                _downloads.update {
                    it + (asset.id to DownloadProgressState(
                        assetId = asset.id,
                        status = DownloadStatus.COMPLETED,
                        bytesDownloaded = finalFile.length(),
                        totalBytes = finalFile.length(),
                        speedBytesPerSec = 0L,
                        localFilePath = finalFile.absolutePath,
                        sha256Verified = verified
                    ))
                }
                return@withContext
            }
        }

        var existingBytes = if (partFile.exists()) partFile.length() else 0L
        _downloads.update {
            it + (asset.id to DownloadProgressState(
                assetId = asset.id,
                status = DownloadStatus.DOWNLOADING,
                bytesDownloaded = existingBytes,
                totalBytes = asset.sizeBytes,
                speedBytesPerSec = 0L
            ))
        }

        try {
            val reqBuilder = Request.Builder().url(url)
            if (existingBytes > 0L) {
                reqBuilder.header("Range", "bytes=$existingBytes-")
            }
            httpClient.newCall(reqBuilder.build()).execute().use { response ->
                if (!response.isSuccessful && response.code != 206) {
                    throw IllegalStateException("HTTP ${response.code}: ${response.message}")
                }
                val isResume = response.code == 206
                if (!isResume) {
                    existingBytes = 0L
                }

                val body = response.body ?: throw IllegalStateException("Empty download stream.")
                val totalExpected = when {
                    isResume -> existingBytes + body.contentLength().coerceAtLeast(0L)
                    body.contentLength() > 0L -> body.contentLength()
                    else -> asset.sizeBytes
                }

                RandomAccessFile(partFile, "rw").use { raf ->
                    raf.seek(existingBytes)
                    body.byteStream().use { input ->
                        val buffer = ByteArray(16 * 1024)
                        var downloaded = existingBytes
                        var lastUiTime = System.currentTimeMillis()
                        var bytesSinceTick = 0L
                        var read: Int
                        while (input.read(buffer).also { read = it } != -1) {
                            if (pauseFlags[asset.id] == true) {
                                _downloads.update {
                                    it + (asset.id to DownloadProgressState(
                                        assetId = asset.id,
                                        status = DownloadStatus.PAUSED,
                                        bytesDownloaded = downloaded,
                                        totalBytes = totalExpected,
                                        speedBytesPerSec = 0L
                                    ))
                                }
                                return@withContext
                            }
                            raf.write(buffer, 0, read)
                            downloaded += read
                            bytesSinceTick += read

                            val now = System.currentTimeMillis()
                            if (now - lastUiTime >= 200L) {
                                val speed = (bytesSinceTick * 1000L) / (now - lastUiTime).coerceAtLeast(1L)
                                bytesSinceTick = 0L
                                lastUiTime = now
                                _downloads.update {
                                    it + (asset.id to DownloadProgressState(
                                        assetId = asset.id,
                                        status = DownloadStatus.DOWNLOADING,
                                        bytesDownloaded = downloaded,
                                        totalBytes = totalExpected,
                                        speedBytesPerSec = speed
                                    ))
                                }
                            }
                        }
                    }
                }
            }

            // Verify SHA-256 before moving into place
            _downloads.update {
                it + (asset.id to DownloadProgressState(
                    assetId = asset.id,
                    status = DownloadStatus.VERIFYING,
                    bytesDownloaded = partFile.length(),
                    totalBytes = partFile.length(),
                    speedBytesPerSec = 0L
                ))
            }
            val actualHash = ZipGuardrailValidator.computeSha256(partFile)
            val hashMatches = asset.sha256Checksum.isBlank() || actualHash.equals(asset.sha256Checksum, ignoreCase = true)
            if (partFile.renameTo(finalFile).not()) {
                partFile.copyTo(finalFile, overwrite = true)
                partFile.delete()
            }

            _downloads.update {
                it + (asset.id to DownloadProgressState(
                    assetId = asset.id,
                    status = DownloadStatus.COMPLETED,
                    bytesDownloaded = finalFile.length(),
                    totalBytes = finalFile.length(),
                    speedBytesPerSec = 0L,
                    localFilePath = finalFile.absolutePath,
                    sha256Verified = hashMatches,
                    errorMessage = if (!hashMatches) "SHA-256 checksum mismatch detected. Re-download before installing." else null
                ))
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            _downloads.update {
                it + (asset.id to DownloadProgressState(
                    assetId = asset.id,
                    status = DownloadStatus.FAILED,
                    bytesDownloaded = if (partFile.exists()) partFile.length() else 0L,
                    totalBytes = asset.sizeBytes,
                    speedBytesPerSec = 0L,
                    errorMessage = e.localizedMessage ?: "Download failed."
                ))
            }
        }
    }

    fun canRequestPackageInstalls(): Boolean {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            context.packageManager.canRequestPackageInstalls()
        } else {
            true
        }
    }

    fun createUnknownSourcesSettingsIntent(): Intent {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            Intent(
                Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,
                Uri.parse("package:${context.packageName}")
            ).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        } else {
            Intent(Settings.ACTION_SECURITY_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
    }

    fun createInstallApkIntent(file: File): Intent {
        val uri = FileProvider.getUriForFile(
            context,
            "${context.packageName}.fileprovider",
            file
        )
        return Intent(Intent.ACTION_VIEW).apply {
            setDataAndType(uri, "application/vnd.android.package-archive")
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
    }

    fun createShareZipIntent(file: File): Intent {
        val uri = FileProvider.getUriForFile(
            context,
            "${context.packageName}.fileprovider",
            file
        )
        return Intent(Intent.ACTION_SEND).apply {
            type = "application/zip"
            putExtra(Intent.EXTRA_STREAM, uri)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
    }
}
