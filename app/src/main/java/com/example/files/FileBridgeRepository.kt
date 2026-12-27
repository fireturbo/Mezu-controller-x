package com.example.files

import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import android.provider.OpenableColumns
import androidx.core.content.FileProvider
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.Call
import java.io.File
import java.io.FileOutputStream
import java.io.IOException

/**
 * Handles remote File & Media Bridge calls plus Android storage integration:
 *  - Zero-permission MediaStore.Downloads on API 29+
 *  - Legacy Downloads / app-specific fallback on API 24–28
 *  - Safe cache staging + FileProvider external Intent for EPUB / unsupported files
 */
class FileBridgeRepository(
    private val context: Context,
    val client: FileBridgeClient = FileBridgeClient(),
) {
    private val viewerCacheDir: File
        get() = File(context.cacheDir, "file_bridge").apply { mkdirs() }

    fun buildDownloadUrl(remotePath: String): String = client.buildDownloadUrl(remotePath)

    suspend fun checkHealth(): Result<FileBridgeHealth> = withContext(Dispatchers.IO) {
        runCatching { client.checkHealth() }
    }

    suspend fun loadDrives(): Result<List<DriveInfo>> = withContext(Dispatchers.IO) {
        runCatching { client.listDrives() }
    }

    suspend fun listDirectory(
        path: String,
        sort: FileSortField,
        ascending: Boolean,
        filter: FileFilterCategory,
    ): Result<DirectoryListing> = withContext(Dispatchers.IO) {
        runCatching { client.listDirectory(path, sort, ascending, filter) }
    }

    suspend fun createFolder(parentDir: String, folderName: String): Result<RemoteFileItem> =
        withContext(Dispatchers.IO) {
            runCatching {
                val sep = if (parentDir.contains('\\') && !parentDir.contains('/')) '\\' else '/'
                val cleanedParent = parentDir.trimEnd('/', '\\')
                val cleanName = folderName.trim().replace('/', '_').replace('\\', '_')
                client.mkdir("$cleanedParent$sep$cleanName")
            }
        }

    suspend fun saveToDownloads(
        item: RemoteFileItem,
        onProgress: (done: Long, total: Long) -> Unit,
        onCallCreated: (Call) -> Unit,
    ): Result<String> = withContext(Dispatchers.IO) {
        runCatching {
            val safeName = item.name.replace('/', '_').replace('\\', '_').ifBlank { "file" }
            val mime = item.mimeType.ifBlank { "application/octet-stream" }

            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                val resolver = context.contentResolver
                val values = ContentValues().apply {
                    put(MediaStore.Downloads.DISPLAY_NAME, safeName)
                    put(MediaStore.Downloads.MIME_TYPE, mime)
                    put(MediaStore.Downloads.RELATIVE_PATH, "${Environment.DIRECTORY_DOWNLOADS}/MezuControllerX")
                    put(MediaStore.Downloads.IS_PENDING, 1)
                }
                val uri = resolver.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, values)
                    ?: throw IOException("تعذر إنشاء الملف في مجلد التنزيلات.")
                try {
                    resolver.openOutputStream(uri)?.use { out ->
                        client.downloadStream(item.path, out, onProgress, onCallCreated)
                    } ?: throw IOException("تعذر فتح مسار الكتابة في التنزيلات.")
                    val doneValues = ContentValues().apply { put(MediaStore.Downloads.IS_PENDING, 0) }
                    resolver.update(uri, doneValues, null, null)
                } catch (e: Exception) {
                    resolver.delete(uri, null, null)
                    throw e
                }
                "Downloads/MezuControllerX/$safeName"
            } else {
                val dir = Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS)
                    .let { File(it, "MezuControllerX") }
                    .let { candidate ->
                        if (candidate.exists() || candidate.mkdirs()) candidate
                        else File(context.getExternalFilesDir(Environment.DIRECTORY_DOWNLOADS) ?: context.filesDir, "MezuControllerX").apply { mkdirs() }
                    }
                val outFile = uniqueFile(dir, safeName)
                try {
                    FileOutputStream(outFile).use { out ->
                        client.downloadStream(item.path, out, onProgress, onCallCreated)
                    }
                } catch (e: Exception) {
                    outFile.delete()
                    throw e
                }
                outFile.name
            }
        }
    }

    suspend fun downloadToViewerCache(
        item: RemoteFileItem,
        onProgress: (done: Long, total: Long) -> Unit = { _, _ -> },
        onCallCreated: (Call) -> Unit = {},
    ): Result<File> = withContext(Dispatchers.IO) {
        runCatching {
            val safeName = item.name.replace(Regex("[^a-zA-Z0-9._\\-\\u0600-\\u06FF ]"), "_").ifBlank { "file" }
            val prefix = item.path.hashCode().toUInt().toString(16)
            val target = File(viewerCacheDir, "${prefix}_$safeName")
            val tmp = File(viewerCacheDir, "${prefix}_$safeName.part")
            try {
                FileOutputStream(tmp).use { out ->
                    client.downloadStream(item.path, out, onProgress, onCallCreated)
                }
                if (target.exists()) target.delete()
                if (!tmp.renameTo(target)) {
                    tmp.copyTo(target, overwrite = true)
                    tmp.delete()
                }
                target
            } catch (e: Exception) {
                tmp.delete()
                throw e
            }
        }
    }

    suspend fun readTextFile(
        item: RemoteFileItem,
        maxBytes: Int = 2 * 1024 * 1024,
    ): Result<Pair<String, Boolean>> = withContext(Dispatchers.IO) {
        runCatching {
            val cached = downloadToViewerCache(item).getOrThrow()
            val truncated = cached.length() > maxBytes
            val bytes = cached.inputStream().use { input ->
                val toRead = minOf(cached.length(), maxBytes.toLong()).toInt()
                val arr = ByteArray(toRead)
                var offset = 0
                while (offset < toRead) {
                    val r = input.read(arr, offset, toRead - offset)
                    if (r == -1) break
                    offset += r
                }
                if (offset == toRead) arr else arr.copyOf(offset)
            }
            bytes.toString(Charsets.UTF_8) to truncated
        }
    }

    suspend fun uploadFromUri(
        uri: Uri,
        destDir: String,
        overwrite: Boolean,
        onProgress: (done: Long, total: Long) -> Unit,
        onCallCreated: (Call) -> Unit,
    ): Result<RemoteFileItem> = withContext(Dispatchers.IO) {
        runCatching {
            val resolver = context.contentResolver
            val (displayName, size) = queryDisplayNameAndSize(uri)
            val mime = resolver.getType(uri) ?: "application/octet-stream"
            client.uploadStream(
                destDir = destDir,
                fileName = displayName,
                mimeType = mime,
                contentLength = size,
                overwrite = overwrite,
                openStream = {
                    resolver.openInputStream(uri) ?: throw IOException("تعذر قراءة الملف المحدد من الهاتف.")
                },
                onProgress = onProgress,
                onCallCreated = onCallCreated,
            )
        }
    }

    fun queryDisplayNameAndSize(uri: Uri): Pair<String, Long> {
        var name = uri.lastPathSegment?.substringAfterLast('/')?.ifBlank { null } ?: "upload.bin"
        var size = -1L
        runCatching {
            context.contentResolver.query(
                uri,
                arrayOf(OpenableColumns.DISPLAY_NAME, OpenableColumns.SIZE),
                null,
                null,
                null,
            )?.use { c ->
                if (c.moveToFirst()) {
                    val nIdx = c.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                    val sIdx = c.getColumnIndex(OpenableColumns.SIZE)
                    if (nIdx >= 0 && !c.isNull(nIdx)) {
                        name = c.getString(nIdx).ifBlank { name }
                    }
                    if (sIdx >= 0 && !c.isNull(sIdx)) {
                        size = c.getLong(sIdx)
                    }
                }
            }
        }
        return name to size
    }

    fun openFileExternally(file: File, mimeType: String): Boolean {
        return runCatching {
            val authority = "${context.packageName}.fileprovider"
            val contentUri = FileProvider.getUriForFile(context, authority, file)
            val intent = Intent(Intent.ACTION_VIEW).apply {
                setDataAndType(contentUri, mimeType.ifBlank { "*/*" })
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            context.startActivity(Intent.createChooser(intent, "فتح باستخدام"))
            true
        }.getOrDefault(false)
    }

    private fun uniqueFile(dir: File, name: String): File {
        var f = File(dir, name)
        if (!f.exists()) return f
        val dot = name.lastIndexOf('.')
        val stem = if (dot > 0) name.substring(0, dot) else name
        val ext = if (dot > 0) name.substring(dot) else ""
        var i = 1
        while (f.exists() && i < 1000) {
            f = File(dir, "$stem ($i)$ext")
            i++
        }
        return f
    }
}
