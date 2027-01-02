package com.example.downloads

import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.os.StatFs
import android.provider.MediaStore
import androidx.core.content.FileProvider
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.io.IOException
import java.util.Locale

data class SavedMediaResult(
    val uriString: String,
    val displayPath: String,
    val sizeBytes: Long,
    val extension: String,
)

/**
 * Storage, connectivity, and FileProvider helpers for saving downloaded media into
 * Downloads/MezuControllerX cleanly across Android API 24–36 without broad permissions.
 */
object MediaStorageHelper {
    private const val SUBFOLDER = "MezuControllerX"
    private const val MIN_FREE_BYTES = 50L * 1024L * 1024L // 50 MB safety floor

    fun isNetworkAvailable(context: Context): Boolean {
        val cm = context.getSystemService(ConnectivityManager::class.java) ?: return false
        val active = cm.activeNetwork ?: return false
        val caps = cm.getNetworkCapabilities(active) ?: return false
        return caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET) &&
            caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_VALIDATED)
    }

    fun hasEnoughStorageSpace(context: Context, requiredBytes: Long = MIN_FREE_BYTES): Boolean {
        return runCatching {
            val targetDir = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                context.cacheDir
            } else {
                Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS)
                    .takeIf { it.exists() || it.mkdirs() } ?: context.cacheDir
            }
            val stat = StatFs(targetDir.absolutePath)
            stat.availableBytes >= requiredBytes.coerceAtLeast(MIN_FREE_BYTES)
        }.getOrDefault(true)
    }

    fun sanitizeFileName(rawTitle: String, ext: String): String {
        val cleanExt = ext.trim().trimStart('.').lowercase(Locale.ROOT).ifBlank { "mp4" }
        val base = rawTitle
            .replace(Regex("[\\\\/:*?\"<>|\\p{Cntrl}]"), "_")
            .replace(Regex("\\s+"), " ")
            .trim()
            .trim('.')
            .take(80)
            .ifBlank { "Mezu_${System.currentTimeMillis()}" }
        return "$base.$cleanExt"
    }

    fun mimeTypeForExtension(ext: String): String = when (ext.trim().trimStart('.').lowercase(Locale.ROOT)) {
        "mp3" -> "audio/mpeg"
        "m4a", "aac" -> "audio/mp4"
        "opus" -> "audio/opus"
        "ogg" -> "audio/ogg"
        "webm" -> "video/webm"
        "mkv" -> "video/x-matroska"
        "3gp" -> "video/3gpp"
        else -> "video/mp4"
    }

    fun saveToDownloads(
        context: Context,
        sourceFile: File,
        desiredTitle: String,
    ): Result<SavedMediaResult> = runCatching {
        if (!sourceFile.exists() || sourceFile.length() <= 0L) {
            throw IOException("تعذر العثور على الملف بعد اكتمال التحميل.")
        }
        val ext = sourceFile.extension.lowercase(Locale.ROOT).ifBlank { "mp4" }
        val fileName = sanitizeFileName(desiredTitle, ext)
        val mime = mimeTypeForExtension(ext)
        val fileSize = sourceFile.length()

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            val resolver = context.contentResolver
            val values = ContentValues().apply {
                put(MediaStore.Downloads.DISPLAY_NAME, fileName)
                put(MediaStore.Downloads.MIME_TYPE, mime)
                put(MediaStore.Downloads.RELATIVE_PATH, "${Environment.DIRECTORY_DOWNLOADS}/$SUBFOLDER")
                put(MediaStore.Downloads.IS_PENDING, 1)
            }
            val uri = resolver.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, values)
                ?: throw IOException("تعذر إنشاء الملف في مجلد Downloads/$SUBFOLDER.")
            try {
                FileInputStream(sourceFile).use { input ->
                    resolver.openOutputStream(uri)?.use { output ->
                        input.copyTo(output, bufferSize = 64 * 1024)
                        output.flush()
                    } ?: throw IOException("تعذر فتح مسار الحفظ في التنزيلات.")
                }
                val finishValues = ContentValues().apply {
                    put(MediaStore.Downloads.IS_PENDING, 0)
                }
                resolver.update(uri, finishValues, null, null)
            } catch (e: Exception) {
                resolver.delete(uri, null, null)
                throw e
            }
            SavedMediaResult(
                uriString = uri.toString(),
                displayPath = "Downloads/$SUBFOLDER/$fileName",
                sizeBytes = fileSize,
                extension = ext,
            )
        } else {
            val downloadsDir = File(
                Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS),
                SUBFOLDER,
            )
            val targetDir = if (downloadsDir.exists() || downloadsDir.mkdirs()) {
                downloadsDir
            } else {
                File(context.getExternalFilesDir(Environment.DIRECTORY_DOWNLOADS) ?: context.filesDir, SUBFOLDER)
                    .apply { mkdirs() }
            }
            val targetFile = uniqueFile(targetDir, fileName)
            FileInputStream(sourceFile).use { input ->
                FileOutputStream(targetFile).use { output ->
                    input.copyTo(output, bufferSize = 64 * 1024)
                    output.flush()
                }
            }
            val uri = runCatching {
                FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", targetFile)
            }.getOrElse { Uri.fromFile(targetFile) }

            SavedMediaResult(
                uriString = uri.toString(),
                displayPath = "Downloads/$SUBFOLDER/${targetFile.name}",
                sizeBytes = fileSize,
                extension = ext,
            )
        }
    }

    fun openFile(context: Context, uriString: String, extension: String): Boolean = runCatching {
        val uri = Uri.parse(uriString)
        val mime = mimeTypeForExtension(extension)
        val intent = Intent(Intent.ACTION_VIEW).apply {
            setDataAndType(uri, mime)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        context.startActivity(Intent.createChooser(intent, "فتح الملف باستخدام"))
        true
    }.getOrDefault(false)

    fun shareFile(context: Context, uriString: String, extension: String, title: String): Boolean = runCatching {
        val uri = Uri.parse(uriString)
        val mime = mimeTypeForExtension(extension)
        val intent = Intent(Intent.ACTION_SEND).apply {
            type = mime
            putExtra(Intent.EXTRA_STREAM, uri)
            putExtra(Intent.EXTRA_SUBJECT, title)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        val chooser = Intent.createChooser(intent, "مشاركة عبر").apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        context.startActivity(chooser)
        true
    }.getOrDefault(false)

    private fun uniqueFile(dir: File, name: String): File {
        var f = File(dir, name)
        if (!f.exists()) return f
        val dot = name.lastIndexOf('.')
        val stem = if (dot > 0) name.substring(0, dot) else name
        val ext = if (dot > 0) name.substring(dot) else ""
        var idx = 1
        while (f.exists() && idx < 1000) {
            f = File(dir, "$stem ($idx)$ext")
            idx++
        }
        return f
    }
}
