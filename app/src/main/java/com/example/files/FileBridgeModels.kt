package com.example.files

import java.util.Locale

enum class FileBridgeConnectionState(val labelAr: String) {
    DISCONNECTED("غير متصل"),
    CHECKING("جارٍ التحقق"),
    CONNECTED("متصل"),
}

enum class FileSortField(val apiValue: String, val labelAr: String) {
    NAME("name", "الاسم"),
    SIZE("size", "الحجم"),
    MODIFIED("modified", "التاريخ"),
}

enum class FileFilterCategory(val apiValue: String, val labelAr: String) {
    ALL("all", "الكل"),
    MEDIA("media", "وسائط"),
    IMAGES("images", "صور"),
    VIDEO("video", "فيديو"),
    AUDIO("audio", "صوت"),
    DOCS("docs", "مستندات"),
}

enum class MediaCategory {
    IMAGE,
    VIDEO,
    AUDIO,
    PDF,
    EPUB,
    TEXT,
    OTHER,
}

data class FileBridgeHealth(
    val ok: Boolean,
    val service: String,
    val version: String,
    val platform: String,
    val maxUploadBytes: Long,
    val drivesCount: Int,
)

data class DriveInfo(
    val id: String,
    val label: String,
    val mountPath: String,
    val totalBytes: Long,
    val freeBytes: Long,
    val filesystem: String,
) {
    val usedFraction: Float
        get() = if (totalBytes <= 0L) 0f else ((totalBytes - freeBytes).coerceAtLeast(0L).toFloat() / totalBytes.toFloat()).coerceIn(0f, 1f)
}

data class RemoteFileItem(
    val name: String,
    val path: String,
    val isDir: Boolean,
    val size: Long,
    val modifiedMillis: Long,
    val mimeType: String,
    val extension: String,
) {
    val mediaCategory: MediaCategory
        get() = if (isDir) MediaCategory.OTHER else detectMediaCategory(extension, mimeType)
}

data class DirectoryListing(
    val path: String,
    val parent: String?,
    val items: List<RemoteFileItem>,
)

data class BreadcrumbSegment(
    val label: String,
    val path: String,
)

sealed interface TransferStatus {
    data object Idle : TransferStatus
    data class Running(
        val isUpload: Boolean,
        val fileName: String,
        val bytesDone: Long,
        val totalBytes: Long,
        val queueIndex: Int = 1,
        val queueTotal: Int = 1,
    ) : TransferStatus {
        val progress: Float
            get() = if (totalBytes <= 0L) -1f else (bytesDone.toFloat() / totalBytes.toFloat()).coerceIn(0f, 1f)
    }
}

sealed class FileBridgeException(message: String, val httpCode: Int = 0) : Exception(message) {
    class Conflict(message: String) : FileBridgeException(message, 409)
    class Forbidden(message: String) : FileBridgeException(message, 403)
    class NotFound(message: String) : FileBridgeException(message, 404)
    class TooLarge(message: String) : FileBridgeException(message, 413)
    class InsufficientStorage(message: String) : FileBridgeException(message, 507)
    class Network(message: String) : FileBridgeException(message, 0)
}

data class UploadConflict(
    val fileName: String,
    val destDir: String,
    val uriString: String,
)

fun detectMediaCategory(extension: String, mimeType: String): MediaCategory {
    val ext = extension.lowercase(Locale.ROOT).let { if (it.startsWith(".")) it else ".$it" }
    val mime = mimeType.lowercase(Locale.ROOT)
    return when {
        ext in setOf(".jpg", ".jpeg", ".png", ".gif", ".webp", ".bmp", ".heic", ".heif") || mime.startsWith("image/") -> MediaCategory.IMAGE
        ext in setOf(".mp4", ".mkv", ".webm", ".mov", ".avi", ".m4v", ".3gp") || mime.startsWith("video/") -> MediaCategory.VIDEO
        ext in setOf(".mp3", ".m4a", ".wav", ".flac", ".ogg", ".opus", ".aac") || mime.startsWith("audio/") -> MediaCategory.AUDIO
        ext == ".pdf" || mime == "application/pdf" -> MediaCategory.PDF
        ext == ".epub" || mime == "application/epub+zip" -> MediaCategory.EPUB
        ext in setOf(".txt", ".md", ".log", ".csv", ".json", ".xml", ".yml", ".yaml", ".ini") || mime.startsWith("text/") -> MediaCategory.TEXT
        else -> MediaCategory.OTHER
    }
}

fun formatFileSize(bytes: Long): String {
    if (bytes < 1024L) return "$bytes B"
    val kb = bytes / 1024.0
    if (kb < 1024.0) return String.format(Locale.US, "%.1f KB", kb)
    val mb = kb / 1024.0
    if (mb < 1024.0) return String.format(Locale.US, "%.1f MB", mb)
    val gb = mb / 1024.0
    if (gb < 1024.0) return String.format(Locale.US, "%.1f GB", gb)
    return String.format(Locale.US, "%.2f TB", gb / 1024.0)
}

fun buildBreadcrumbs(rootPath: String, rootLabel: String, currentPath: String): List<BreadcrumbSegment> {
    val normRoot = rootPath.replace('\\', '/').trimEnd('/')
    val normCurr = currentPath.replace('\\', '/').trimEnd('/')
    val sep = if (rootPath.contains('\\') && !rootPath.contains('/')) '\\' else '/'
    val result = mutableListOf(BreadcrumbSegment(rootLabel, rootPath))
    if (normCurr.equals(normRoot, ignoreCase = true) || normCurr.isEmpty()) return result

    val relative = if (normCurr.startsWith("$normRoot/", ignoreCase = true)) {
        normCurr.substring(normRoot.length + 1)
    } else {
        return result
    }
    var acc = normRoot
    relative.split('/').filter { it.isNotBlank() }.forEach { part ->
        acc = "$acc$sep$part"
        result.add(BreadcrumbSegment(part, acc))
    }
    return result
}
