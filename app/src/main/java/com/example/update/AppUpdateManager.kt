package com.example.update

import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.core.content.FileProvider
import com.example.BuildConfig
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.net.HttpURLConnection
import java.net.URL
import kotlin.coroutines.coroutineContext

sealed interface AppUpdateCheckResult {
    data class UpdateAvailable(val update: RemoteAppUpdate) : AppUpdateCheckResult
    data class UpToDate(val currentVersionName: String) : AppUpdateCheckResult
    data class Error(val message: String) : AppUpdateCheckResult
}

sealed interface ApkDownloadResult {
    data class Success(val apkFile: File) : ApkDownloadResult
    data class Error(val message: String) : ApkDownloadResult
}

class AppUpdateManager(private val context: Context) {

    private val updatesDir: File
        get() = File(context.cacheDir, "updates").apply { mkdirs() }

    private val targetApkFile: File
        get() = File(updatesDir, "android-update.apk")

    suspend fun checkForUpdate(rawFeedUrl: String): AppUpdateCheckResult = withContext(Dispatchers.IO) {
        val normalizedUrl = AppUpdateParser.normalizeFeedUrl(rawFeedUrl)
            ?: return@withContext AppUpdateCheckResult.Error(
                "Ingresa un enlace HTTPS válido (por ejemplo: usuario/repositorio o la URL a version.json).",
            )

        var connection: HttpURLConnection? = null
        try {
            connection = openSafeHttpsConnection(
                url = normalizedUrl,
                acceptHeader = "application/vnd.github+json, application/json",
            )
            val code = connection.responseCode
            if (code !in 200..299) {
                return@withContext AppUpdateCheckResult.Error(
                    when (code) {
                        404 -> "Todavía no hay una versión publicada en GitHub (error 404). Si acabas de sincronizar, espera unos minutos o revisa que el repositorio sea público."
                        403 -> "Acceso denegado o límite de consultas alcanzado (error 403)."
                        else -> "El servidor respondió con error $code."
                    },
                )
            }
            val body = connection.inputStream.bufferedReader(Charsets.UTF_8).use { reader ->
                val buffer = StringBuilder()
                val chunk = CharArray(2048)
                while (buffer.length < MAX_MANIFEST_CHARS) {
                    val read = reader.read(chunk)
                    if (read <= 0) break
                    buffer.append(chunk, 0, read)
                }
                buffer.toString()
            }
            val remote = AppUpdateParser.parseReleaseJson(body)
                ?: return@withContext AppUpdateCheckResult.Error(
                    "El enlace no contiene una versión ni un APK HTTPS válido.",
                )

            if (AppUpdateParser.isNewerVersion(remote, BuildConfig.VERSION_CODE, BuildConfig.VERSION_NAME)) {
                AppUpdateCheckResult.UpdateAvailable(remote)
            } else {
                AppUpdateCheckResult.UpToDate(BuildConfig.VERSION_NAME)
            }
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            AppUpdateCheckResult.Error(
                "No se pudo conectar para buscar actualizaciones. Revisa tu internet y el enlace.",
            )
        } finally {
            connection?.disconnect()
        }
    }

    suspend fun downloadApk(
        apkUrl: String,
        onProgress: (percent: Int, downloadedBytes: Long, totalBytes: Long) -> Unit,
    ): ApkDownloadResult = withContext(Dispatchers.IO) {
        if (!AppUpdateParser.isSafeHttpsUrl(apkUrl)) {
            return@withContext ApkDownloadResult.Error("La descarga debe usar un enlace HTTPS seguro.")
        }

        val tempFile = File(updatesDir, "android-update.apk.part")
        if (tempFile.exists()) tempFile.delete()

        var connection: HttpURLConnection? = null
        try {
            connection = openSafeHttpsConnection(
                url = apkUrl,
                acceptHeader = "application/vnd.android.package-archive, application/octet-stream, */*",
            )
            val code = connection.responseCode
            if (code !in 200..299) {
                return@withContext ApkDownloadResult.Error("No se pudo descargar el APK (error $code).")
            }

            val totalBytes = connection.contentLengthLong.takeIf { it > 0L } ?: -1L
            var downloadedBytes = 0L
            var lastReportedPercent = -1
            var lastReportedBytes = 0L

            connection.inputStream.use { input ->
                FileOutputStream(tempFile).use { output ->
                    val buffer = ByteArray(16 * 1024)
                    while (true) {
                        coroutineContext.ensureActive()
                        val read = input.read(buffer)
                        if (read <= 0) break
                        output.write(buffer, 0, read)
                        downloadedBytes += read
                        if (downloadedBytes > MAX_APK_BYTES) {
                            throw IllegalStateException("APK exceeds safety limit")
                        }
                        val percent = if (totalBytes > 0L) {
                            ((downloadedBytes * 100L) / totalBytes).toInt().coerceIn(0, 100)
                        } else {
                            -1
                        }
                        val shouldReport = if (totalBytes > 0L) {
                            percent != lastReportedPercent
                        } else {
                            downloadedBytes - lastReportedBytes >= INDETERMINATE_PROGRESS_STEP_BYTES
                        }
                        if (shouldReport) {
                            lastReportedPercent = percent
                            lastReportedBytes = downloadedBytes
                            onProgress(percent, downloadedBytes, totalBytes)
                        }
                    }
                    output.flush()
                }
            }

            if (!isValidApkFile(tempFile)) {
                tempFile.delete()
                return@withContext ApkDownloadResult.Error(
                    "El archivo descargado no es un APK válido para android.",
                )
            }

            if (targetApkFile.exists()) targetApkFile.delete()
            if (!tempFile.renameTo(targetApkFile)) {
                tempFile.copyTo(targetApkFile, overwrite = true)
                tempFile.delete()
            }

            onProgress(100, targetApkFile.length(), targetApkFile.length())
            ApkDownloadResult.Success(targetApkFile)
        } catch (e: CancellationException) {
            tempFile.delete()
            throw e
        } catch (_: Exception) {
            tempFile.delete()
            ApkDownloadResult.Error("Falló la descarga del APK. Intenta de nuevo.")
        } finally {
            connection?.disconnect()
        }
    }

    fun canInstallPackages(): Boolean {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            context.packageManager.canRequestPackageInstalls()
        } else {
            true
        }
    }

    fun buildUnknownSourcesIntent(): Intent {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            Intent(
                Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,
                Uri.parse("package:${context.packageName}"),
            )
        } else {
            Intent(Settings.ACTION_SECURITY_SETTINGS)
        }
    }

    fun launchInstaller(apkFile: File): Boolean {
        if (!apkFile.exists() || apkFile.length() <= 0L) return false
        return try {
            val contentUri = FileProvider.getUriForFile(
                context,
                "${context.packageName}.fileprovider",
                apkFile,
            )
            val intent = Intent(Intent.ACTION_VIEW).apply {
                setDataAndType(contentUri, "application/vnd.android.package-archive")
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            context.startActivity(intent)
            true
        } catch (_: Exception) {
            false
        }
    }

    private fun openSafeHttpsConnection(
        url: String,
        acceptHeader: String,
        redirectsRemaining: Int = MAX_REDIRECTS,
    ): HttpURLConnection {
        if (!AppUpdateParser.isSafeHttpsUrl(url)) {
            throw SecurityException("Only HTTPS URLs are permitted")
        }
        val conn = (URL(url).openConnection() as HttpURLConnection).apply {
            requestMethod = "GET"
            instanceFollowRedirects = false
            connectTimeout = CONNECT_TIMEOUT_MS
            readTimeout = READ_TIMEOUT_MS
            setRequestProperty("Accept", acceptHeader)
            setRequestProperty("User-Agent", "android/${BuildConfig.VERSION_NAME}")
        }
        val status = conn.responseCode
        if (status in 301..308 && status != 304) {
            val location = conn.getHeaderField("Location")
            conn.disconnect()
            if (redirectsRemaining <= 0 || location.isNullOrBlank()) {
                throw IllegalStateException("Too many redirects")
            }
            val resolved = URL(URL(url), location).toString()
            return openSafeHttpsConnection(resolved, acceptHeader, redirectsRemaining - 1)
        }
        return conn
    }

    private fun isValidApkFile(file: File): Boolean {
        if (!file.exists() || file.length() < 4L) return false
        val header = ByteArray(4)
        val read = FileInputStream(file).use { it.read(header) }
        if (read < 4) return false
        // APK is a ZIP archive starting with PK\x03\x04
        val isZip = header[0] == 0x50.toByte() &&
            header[1] == 0x4B.toByte() &&
            header[2] == 0x03.toByte() &&
            header[3] == 0x04.toByte()
        if (!isZip) return false

        val archiveInfo = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            context.packageManager.getPackageArchiveInfo(
                file.absolutePath,
                PackageManager.PackageInfoFlags.of(0L),
            )
        } else {
            @Suppress("DEPRECATION")
            context.packageManager.getPackageArchiveInfo(file.absolutePath, 0)
        }
        return archiveInfo != null && archiveInfo.packageName == context.packageName
    }

    companion object {
        private const val CONNECT_TIMEOUT_MS = 15_000
        private const val READ_TIMEOUT_MS = 25_000
        private const val MAX_REDIRECTS = 5
        private const val MAX_MANIFEST_CHARS = 256 * 1024
        private const val MAX_APK_BYTES = 200L * 1024L * 1024L
        private const val INDETERMINATE_PROGRESS_STEP_BYTES = 128L * 1024L
    }
}
