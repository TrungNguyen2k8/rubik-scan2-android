package com.rubikscan2.updater

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.core.content.FileProvider
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOn
import java.io.File
import java.io.FileOutputStream
import java.net.HttpURLConnection
import java.net.URL

sealed interface DownloadState {
    data object Idle : DownloadState
    data class Downloading(val progress: Float, val bytesRead: Long, val totalBytes: Long) : DownloadState
    data object Verifying : DownloadState
    data class ReadyToInstall(val apkFile: File) : DownloadState
    data class NeedsInstallPermission(val apkFile: File) : DownloadState
    data class Error(val messageVi: String) : DownloadState
}

object ApkUpdateInstaller {
    private const val UPDATES_DIR = "updates"

    fun downloadAndVerify(context: Context, info: UpdateInfo): Flow<DownloadState> = flow {
        try {
            val dir = File(context.cacheDir, UPDATES_DIR).apply { mkdirs() }
            // Remove older cached APKs
            dir.listFiles()?.forEach { it.delete() }

            val targetFile = File(dir, "RubikScan2-${info.tagName}.apk")
            emit(DownloadState.Downloading(0f, 0L, info.apkSizeBytes))

            val conn = (URL(info.apkUrl).openConnection() as HttpURLConnection).apply {
                instanceFollowRedirects = true
                connectTimeout = 10_000
                readTimeout = 20_000
                setRequestProperty("User-Agent", "RubikScan2-Android")
            }

            try {
                if (conn.responseCode !in 200..299) {
                    emit(DownloadState.Error("Không thể tải APK (HTTP ${conn.responseCode})."))
                    return@flow
                }
                val total = if (conn.contentLengthLong > 0L) conn.contentLengthLong else info.apkSizeBytes
                var readTotal = 0L
                val buf = ByteArray(16_384)
                conn.inputStream.use { input ->
                    FileOutputStream(targetFile).use { output ->
                        while (true) {
                            val n = input.read(buf)
                            if (n <= 0) break
                            output.write(buf, 0, n)
                            readTotal += n
                            val progress = if (total > 0L) (readTotal.toFloat() / total).coerceIn(0f, 1f) else 0f
                            emit(DownloadState.Downloading(progress, readTotal, total))
                        }
                    }
                }
            } finally {
                conn.disconnect()
            }

            emit(DownloadState.Verifying)
            val shaUrl = info.sha256Url
            if (shaUrl != null) {
                val shaText = fetchText(shaUrl)
                val expected = Sha256Verifier.parseSha256File(shaText)
                if (expected == null || !Sha256Verifier.verify(targetFile, expected)) {
                    targetFile.delete()
                    emit(DownloadState.Error("Mã kiểm tra SHA-256 không khớp. Đã hủy cài đặt để đảm bảo an toàn."))
                    return@flow
                }
            }

            if (canInstallPackages(context)) {
                emit(DownloadState.ReadyToInstall(targetFile))
            } else {
                emit(DownloadState.NeedsInstallPermission(targetFile))
            }
        } catch (e: Exception) {
            emit(DownloadState.Error("Tải bản cập nhật thất bại: ${e.message ?: "Lỗi mạng"}"))
        }
    }.flowOn(Dispatchers.IO)

    private fun fetchText(urlStr: String): String {
        val conn = (URL(urlStr).openConnection() as HttpURLConnection).apply {
            instanceFollowRedirects = true
            connectTimeout = 8_000
            readTimeout = 8_000
        }
        return try {
            conn.inputStream.bufferedReader().use { it.readText() }
        } finally {
            conn.disconnect()
        }
    }

    fun canInstallPackages(context: Context): Boolean =
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            context.packageManager.canRequestPackageInstalls()
        } else {
            true
        }

    fun launchInstallPermissionSettings(context: Context) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val intent = Intent(
                Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,
                Uri.parse("package:${context.packageName}"),
            ).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            context.startActivity(intent)
        }
    }

    fun launchApkInstaller(context: Context, apkFile: File) {
        val uri = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", apkFile)
        val intent = Intent(Intent.ACTION_VIEW).apply {
            setDataAndType(uri, "application/vnd.android.package-archive")
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        context.startActivity(intent)
    }
}
