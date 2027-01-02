package com.example.downloads

import java.net.URI
import java.net.UnknownHostException
import java.util.Locale

enum class DownloadTaskStatus(val labelAr: String) {
    QUEUED("في الانتظار"),
    PREPARING("جارٍ التجهيز"),
    DOWNLOADING("جارٍ التحميل"),
    MERGING("جارٍ الدمج والتحويل"),
    COMPLETED("مكتمل"),
    FAILED("فشل التحميل"),
    CANCELLED("تم الإلغاء"),
}

data class DownloadFormatOption(
    val id: String,
    val labelAr: String,
    val formatSelector: String,
    val isAudioOnly: Boolean,
    val height: Int = 0,
    val extension: String = "mp4",
    val estimatedSizeBytes: Long = 0L,
)

data class AnalyzedVideoInfo(
    val url: String,
    val title: String,
    val uploader: String,
    val thumbnailUrl: String?,
    val durationSec: Long,
    val formats: List<DownloadFormatOption>,
)

data class DownloadTaskItem(
    val id: String,
    val url: String,
    val title: String,
    val thumbnailUrl: String?,
    val formatLabel: String,
    val formatSelector: String,
    val isAudioOnly: Boolean,
    val extension: String,
    val durationSec: Long = 0L,
    val status: DownloadTaskStatus = DownloadTaskStatus.QUEUED,
    val progressPercent: Float = 0f,
    val etaSeconds: Long = -1L,
    val errorMessage: String? = null,
    val savedDisplayPath: String? = null,
    val savedUriString: String? = null,
    val fileSizeBytes: Long = 0L,
    val createdAt: Long = System.currentTimeMillis(),
) {
    val isActive: Boolean
        get() = status == DownloadTaskStatus.QUEUED ||
            status == DownloadTaskStatus.PREPARING ||
            status == DownloadTaskStatus.DOWNLOADING ||
            status == DownloadTaskStatus.MERGING
}

fun isValidHttpUrl(raw: String): Boolean {
    val trimmed = raw.trim()
    if (trimmed.isEmpty() || trimmed.any { it.isWhitespace() }) return false
    return try {
        val uri = URI(trimmed)
        val scheme = uri.scheme?.lowercase(Locale.ROOT)
        (scheme == "http" || scheme == "https") && !uri.host.isNullOrBlank()
    } catch (_: Exception) {
        false
    }
}

fun formatDuration(seconds: Long): String {
    if (seconds <= 0L) return "غير محدد"
    val h = seconds / 3600L
    val m = (seconds % 3600L) / 60L
    val s = seconds % 60L
    return if (h > 0L) {
        String.format(Locale.US, "%d:%02d:%02d", h, m, s)
    } else {
        String.format(Locale.US, "%d:%02d", m, s)
    }
}

fun formatEtaAr(etaSeconds: Long): String {
    if (etaSeconds <= 0L) return ""
    val h = etaSeconds / 3600L
    val m = (etaSeconds % 3600L) / 60L
    val s = etaSeconds % 60L
    return when {
        h > 0L -> "المتبقي ${h}س ${m}د"
        m > 0L -> "المتبقي ${m}د ${s}ث"
        else -> "المتبقي ${s}ث"
    }
}

fun formatDownloadBytes(bytes: Long): String {
    if (bytes <= 0L) return ""
    if (bytes < 1024L) return "$bytes B"
    val kb = bytes / 1024.0
    if (kb < 1024.0) return String.format(Locale.US, "%.1f KB", kb)
    val mb = kb / 1024.0
    if (mb < 1024.0) return String.format(Locale.US, "%.1f MB", mb)
    return String.format(Locale.US, "%.2f GB", mb / 1024.0)
}

fun mapDownloadErrorToArabic(throwable: Throwable?): String {
    val msg = throwable?.message.orEmpty().lowercase(Locale.ROOT)
    return when {
        throwable is UnknownHostException ||
            msg.contains("unable to resolve host") ||
            msg.contains("failed to establish a new connection") ||
            msg.contains("network is unreachable") ||
            msg.contains("connection timed out") ||
            msg.contains("no internet") -> "لا يوجد اتصال بالإنترنت. تحقق من الشبكة وحاول مرة أخرى."

        msg.contains("no space left") ||
            msg.contains("enospc") ||
            msg.contains("disk full") ||
            msg.contains("storage full") -> "المساحة التخزينية ممتلئة. أفرغ بعض المساحة ثم أعد المحاولة."

        msg.contains("unsupported url") ||
            msg.contains("is not a valid url") ||
            msg.contains("invalid url") -> "الرابط غير صحيح أو غير مدعوم."

        msg.contains("private video") ||
            msg.contains("video unavailable") ||
            msg.contains("sign in to confirm") ||
            msg.contains("age-restricted") -> "الفيديو غير متاح أو يتطلب تسجيل الدخول."

        msg.contains("permission denied") -> "صلاحية الحفظ غير متاحة. تأكد من منح الأذونات المطلوبة."

        msg.contains("canceled") || msg.contains("cancelled") || msg.contains("destroyed") -> "تم إلغاء التحميل."

        msg.contains("http error 404") -> "لم يتم العثور على الفيديو (404)."
        msg.contains("http error 403") -> "تم رفض الوصول إلى الفيديو (403)."

        else -> "تعذر إتمام العملية. تأكد من الرابط وجرّب تحديث محرك yt-dlp."
    }
}
