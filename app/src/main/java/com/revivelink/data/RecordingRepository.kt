package com.revivelink.data

import android.content.Context
import android.content.Intent
import android.os.Environment
import android.webkit.MimeTypeMap
import androidx.core.content.FileProvider
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

data class RecordedFileItem(
    val file: File,
    val name: String,
    val sizeBytes: Long,
    val lastModified: Long,
    val isVideo: Boolean
) {
    val formattedSize: String
        get() = when {
            sizeBytes >= 1024L * 1024L -> String.format(Locale.getDefault(), "%.2f MB", sizeBytes / (1024f * 1024f))
            sizeBytes >= 1024L -> String.format(Locale.getDefault(), "%.1f KB", sizeBytes / 1024f)
            else -> "$sizeBytes B"
        }

    val formattedDate: String
        get() = SimpleDateFormat("dd MMM, HH:mm", Locale.getDefault()).format(Date(lastModified))
}

class RecordingRepository(private val context: Context) {

    fun getRecordingsDir(): File {
        val ext = context.getExternalFilesDir(Environment.DIRECTORY_MOVIES)
        val dir = if (ext != null) File(ext, "AdbStraker") else File(context.filesDir, "recordings")
        if (!dir.exists()) {
            dir.mkdirs()
        }
        return dir
    }

    fun createVideoFile(deviceLabel: String = "dispositivo"): File {
        val safeName = deviceLabel.replace(Regex("[^a-zA-Z0-9_-]"), "_").take(24).ifBlank { "dispositivo" }
        val stamp = SimpleDateFormat("yyyyMMdd_HHmmss", Locale.getDefault()).format(Date())
        return File(getRecordingsDir(), "adbstraker_${safeName}_${stamp}.mp4")
    }

    fun createScreenshotFile(deviceLabel: String = "dispositivo"): File {
        val safeName = deviceLabel.replace(Regex("[^a-zA-Z0-9_-]"), "_").take(24).ifBlank { "dispositivo" }
        val stamp = SimpleDateFormat("yyyyMMdd_HHmmss", Locale.getDefault()).format(Date())
        return File(getRecordingsDir(), "adbstraker_captura_${safeName}_${stamp}.png")
    }

    fun listFiles(): List<RecordedFileItem> {
        val dirs = listOfNotNull(
            getRecordingsDir(),
            File(context.filesDir, "recordings").takeIf { it.exists() }
        ).distinctBy { it.absolutePath }

        return dirs
            .flatMap { dir -> dir.listFiles()?.toList().orEmpty() }
            .filter { it.isFile && (it.extension.equals("mp4", true) || it.extension.equals("png", true) || it.extension.equals("jpg", true)) }
            .sortedByDescending { it.lastModified() }
            .map { file ->
                RecordedFileItem(
                    file = file,
                    name = file.name,
                    sizeBytes = file.length(),
                    lastModified = file.lastModified(),
                    isVideo = file.extension.equals("mp4", true)
                )
            }
    }

    fun deleteFile(file: File): Boolean {
        return try {
            file.exists() && file.delete()
        } catch (_: Exception) {
            false
        }
    }

    fun openFile(file: File): Boolean {
        return try {
            val uri = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", file)
            val mime = MimeTypeMap.getSingleton().getMimeTypeFromExtension(file.extension.lowercase())
                ?: if (file.extension.equals("mp4", true)) "video/mp4" else "image/png"
            val intent = Intent(Intent.ACTION_VIEW).apply {
                setDataAndType(uri, mime)
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            context.startActivity(intent)
            true
        } catch (_: Exception) {
            false
        }
    }

    fun shareFile(file: File): Boolean {
        return try {
            val uri = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", file)
            val mime = if (file.extension.equals("mp4", true)) "video/mp4" else "image/png"
            val intent = Intent(Intent.ACTION_SEND).apply {
                type = mime
                putExtra(Intent.EXTRA_STREAM, uri)
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }
            val chooser = Intent.createChooser(intent, "Compartilhar captura").apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            context.startActivity(chooser)
            true
        } catch (_: Exception) {
            false
        }
    }
}
