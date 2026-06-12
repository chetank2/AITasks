package com.localskills.app.engine.runtime

import android.content.Context
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.os.StatFs
import com.localskills.app.BuildConfig
import dagger.hilt.android.qualifiers.ApplicationContext
import java.io.File
import java.io.FileOutputStream
import java.net.HttpURLConnection
import java.net.URL
import java.security.MessageDigest
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

@Singleton
class ModelRepository @Inject constructor(
    @ApplicationContext private val context: Context,
) {
    val modelFile: File
        get() = File(modelDir, BuildConfig.DEFAULT_MODEL_FILE_NAME)

    val modelUrl: String
        get() = BuildConfig.DEFAULT_MODEL_URL

    val modelSizeBytes: Long
        get() = BuildConfig.DEFAULT_MODEL_SIZE_BYTES

    val modelDisplayName: String
        get() = BuildConfig.DEFAULT_MODEL_DISPLAY_NAME

    fun status(): ModelDownloadSnapshot {
        val file = modelFile
        return if (file.exists() && file.length() >= MIN_MODEL_BYTES) {
            ModelDownloadSnapshot.Installed(file.length(), file.absolutePath)
        } else {
            ModelDownloadSnapshot.NotInstalled
        }
    }

    suspend fun download(
        onProgress: (ModelDownloadProgress) -> Unit,
    ): ModelDownloadSnapshot = withContext(Dispatchers.IO) {
        ensureNetworkAvailable()
        modelDir.mkdirs()
        val target = modelFile
        val tmp = File(modelDir, "${target.name}.download")
        var existingBytes = tmp.takeIf { it.exists() }?.length()?.takeIf { it > 0 } ?: 0L
        ensureFreeSpaceFor(expectedRemainingBytes = (modelSizeBytes - existingBytes).coerceAtLeast(0L))

        val connection = (URL(modelUrl).openConnection() as HttpURLConnection).apply {
            connectTimeout = CONNECT_TIMEOUT_MS
            readTimeout = READ_TIMEOUT_MS
            instanceFollowRedirects = true
            requestMethod = "GET"
            setRequestProperty("User-Agent", "LocalSkills/${BuildConfig.VERSION_NAME}")
            if (existingBytes > 0L) {
                setRequestProperty("Range", "bytes=$existingBytes-")
            }
        }

        try {
            val code = connection.responseCode
            if (existingBytes > 0L && code == HttpURLConnection.HTTP_OK) {
                tmp.delete()
                existingBytes = 0L
            } else if (code == HTTP_RANGE_NOT_SATISFIABLE) {
                tmp.delete()
                throw ModelDownloadException("Partial model download was invalid. Please retry the download.")
            } else if (code !in 200..299) {
                throw ModelDownloadException(downloadErrorMessage(code))
            }
            val append = existingBytes > 0L && code == HttpURLConnection.HTTP_PARTIAL
            val totalBytes = connection.contentLengthLong
                .takeIf { it > 0 }
                ?.let { if (append) it + existingBytes else it }
                ?: modelSizeBytes.takeIf { it > 0 }
            var downloaded = existingBytes
            connection.inputStream.use { input ->
                FileOutputStream(tmp, append).use { output ->
                    val buffer = ByteArray(BUFFER_SIZE)
                    while (true) {
                        val read = input.read(buffer)
                        if (read == -1) break
                        output.write(buffer, 0, read)
                        downloaded += read
                        onProgress(ModelDownloadProgress(downloaded, totalBytes))
                    }
                }
            }

            if (downloaded < MIN_MODEL_BYTES || tmp.length() < MIN_MODEL_BYTES) {
                tmp.delete()
                throw ModelDownloadException(
                    "Downloaded model file is too small. Check the public .task URL and try again.",
                )
            }
            verifyChecksum(tmp)
            if (target.exists()) target.delete()
            if (!tmp.renameTo(target)) {
                tmp.copyTo(target, overwrite = true)
                tmp.delete()
            }
            ModelDownloadSnapshot.Installed(target.length(), target.absolutePath)
        } finally {
            connection.disconnect()
        }
    }

    fun remove() {
        modelFile.delete()
        File(modelDir, "${modelFile.name}.download").delete()
    }

    private fun verifyChecksum(file: File) {
        val expected = BuildConfig.DEFAULT_MODEL_SHA256.trim().lowercase()
        if (expected.isBlank()) return

        val actual = sha256(file)
        if (actual != expected) {
            file.delete()
            throw ModelDownloadException("Model checksum mismatch")
        }
    }

    private fun downloadErrorMessage(code: Int): String = when (code) {
        HttpURLConnection.HTTP_UNAUTHORIZED,
        HttpURLConnection.HTTP_FORBIDDEN ->
            "Model download is blocked by the host (HTTP $code). Use a public direct .task URL or configure localSkillsModelUrl."
        HttpURLConnection.HTTP_NOT_FOUND ->
            "Model file was not found (HTTP 404). Check the configured model URL."
        else ->
            "Model download failed with HTTP $code"
    }

    private fun ensureNetworkAvailable() {
        val connectivity = context.getSystemService(Context.CONNECTIVITY_SERVICE) as ConnectivityManager
        val network = connectivity.activeNetwork
            ?: throw ModelDownloadException("No active internet connection. Connect to Wi-Fi and try again.")
        val capabilities = connectivity.getNetworkCapabilities(network)
            ?: throw ModelDownloadException("No active internet connection. Connect to Wi-Fi and try again.")
        if (!capabilities.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)) {
            throw ModelDownloadException("Current network has no internet access. Connect to Wi-Fi and try again.")
        }
    }

    private fun ensureFreeSpaceFor(expectedRemainingBytes: Long) {
        val requiredBytes = expectedRemainingBytes + DOWNLOAD_STORAGE_BUFFER_BYTES
        val availableBytes = StatFs(modelDir.absolutePath).availableBytes
        if (availableBytes < requiredBytes) {
            throw ModelDownloadException(
                "Not enough free storage for the model. Need about ${requiredBytes.toMb()} MB free.",
            )
        }
    }

    private fun sha256(file: File): String {
        val digest = MessageDigest.getInstance("SHA-256")
        file.inputStream().use { input ->
            val buffer = ByteArray(BUFFER_SIZE)
            while (true) {
                val read = input.read(buffer)
                if (read == -1) break
                digest.update(buffer, 0, read)
            }
        }
        return digest.digest().joinToString(separator = "") { "%02x".format(it) }
    }

    private val modelDir: File
        get() = File(context.filesDir, "models")

    companion object {
        private const val CONNECT_TIMEOUT_MS = 15_000
        private const val READ_TIMEOUT_MS = 15 * 60 * 1000
        private const val BUFFER_SIZE = 1024 * 128
        private const val MIN_MODEL_BYTES = 100L * 1024L * 1024L
        private const val DOWNLOAD_STORAGE_BUFFER_BYTES = 256L * 1024L * 1024L
        private const val HTTP_RANGE_NOT_SATISFIABLE = 416
    }
}

private fun Long.toMb(): Long = this / (1024L * 1024L)

sealed interface ModelDownloadSnapshot {
    data object NotInstalled : ModelDownloadSnapshot
    data class Installed(val sizeBytes: Long, val path: String) : ModelDownloadSnapshot
}

data class ModelDownloadProgress(
    val downloadedBytes: Long,
    val totalBytes: Long?,
)

class ModelDownloadException(message: String) : Exception(message)
