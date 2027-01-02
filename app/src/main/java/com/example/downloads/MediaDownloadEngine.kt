package com.example.downloads

import android.content.Context
import android.util.Log
import com.yausername.youtubedl_android.YoutubeDL
import com.yausername.youtubedl_android.YoutubeDLRequest
import com.yausername.youtubedl_android.mapper.VideoInfo
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.withContext
import java.io.File
import java.io.IOException
import java.util.Locale
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap

/**
 * Coordinates yt-dlp analysis, download queue state, cancellation, retry, and saving
 * to Downloads/MezuControllerX. Shared between DownloadsViewModel and MediaDownloadService.
 */
object MediaDownloadEngine {
    private const val TAG = "MediaDownloadEngine"

    private val _tasks = MutableStateFlow<List<DownloadTaskItem>>(emptyList())
    val tasks: StateFlow<List<DownloadTaskItem>> = _tasks.asStateFlow()

    private val cancelledIds = ConcurrentHashMap.newKeySet<String>()

    suspend fun analyzeUrl(context: Context, rawUrl: String): Result<AnalyzedVideoInfo> =
        withContext(Dispatchers.IO) {
            val url = rawUrl.trim()
            if (!isValidHttpUrl(url)) {
                return@withContext Result.failure(IllegalArgumentException("الرابط غير صحيح. تأكد من أنه يبدأ بـ https:// أو http://."))
            }
            if (!MediaStorageHelper.isNetworkAvailable(context)) {
                return@withContext Result.failure(IOException("لا يوجد اتصال بالإنترنت. تحقق من الشبكة وحاول مرة أخرى."))
            }
            val initRes = YtDlpInitializer.ensureInitialized(context)
            if (initRes.isFailure) {
                return@withContext Result.failure(
                    IOException("تعذر تهيئة محرك التحميل yt-dlp على الجهاز."),
                )
            }
            try {
                val request = YoutubeDLRequest(url).apply {
                    addOption("--no-playlist")
                    addOption("--no-warnings")
                }
                val info: VideoInfo = YoutubeDL.getInstance().getInfo(request)
                val title = info.title?.trim().takeUnless { it.isNullOrBlank() } ?: "فيديو بدون عنوان"
                val uploader = info.uploader?.trim().orEmpty()
                val durationSec = info.duration.toLong().coerceAtLeast(0L)
                val thumb = info.thumbnail?.takeIf { it.startsWith("http") }
                val formats = buildFormatOptions(info)

                Result.success(
                    AnalyzedVideoInfo(
                        url = url,
                        title = title,
                        uploader = uploader,
                        thumbnailUrl = thumb,
                        durationSec = durationSec,
                        formats = formats,
                    )
                )
            } catch (e: Throwable) {
                Log.w(TAG, "analyzeUrl failed", e)
                Result.failure(IOException(mapDownloadErrorToArabic(e)))
            }
        }

    fun buildFormatOptions(info: VideoInfo): List<DownloadFormatOption> {
        val heightsFound = info.formats.orEmpty()
            .filter { it.vcodec != null && it.vcodec != "none" && it.height >= 144 }
            .groupBy { it.height }
            .mapValues { (_, list) ->
                list.maxOfOrNull { f -> if (f.fileSize > 0) f.fileSize else f.fileSizeApproximate } ?: 0L
            }

        val preferredBuckets = listOf(2160, 1440, 1080, 720, 480, 360)
        val availableHeights = heightsFound.keys
            .filter { it in preferredBuckets }
            .sortedDescending()
            .ifEmpty {
                heightsFound.keys.sortedDescending().take(4)
            }

        val options = mutableListOf<DownloadFormatOption>()

        if (availableHeights.isNotEmpty()) {
            availableHeights.forEach { h ->
                val tag = if (h >= 2160) "4K (2160p)" else "${h}p"
                options.add(
                    DownloadFormatOption(
                        id = "video_$h",
                        labelAr = "فيديو $tag",
                        formatSelector = "bestvideo[height<=$h][ext=mp4]+bestaudio[ext=m4a]/bestvideo[height<=$h]+bestaudio/best[height<=$h]/best",
                        isAudioOnly = false,
                        height = h,
                        extension = "mp4",
                        estimatedSizeBytes = heightsFound[h] ?: 0L,
                    )
                )
            }
        } else {
            listOf(1080, 720, 480).forEach { h ->
                options.add(
                    DownloadFormatOption(
                        id = "video_$h",
                        labelAr = "فيديو ${h}p",
                        formatSelector = "bestvideo[height<=$h][ext=mp4]+bestaudio[ext=m4a]/bestvideo[height<=$h]+bestaudio/best[height<=$h]/best",
                        isAudioOnly = false,
                        height = h,
                        extension = "mp4",
                    )
                )
            }
        }

        // Always provide MP3 audio-only option powered by bundled FFmpeg
        options.add(
            DownloadFormatOption(
                id = "audio_mp3",
                labelAr = "صوت فقط MP3",
                formatSelector = "bestaudio/best",
                isAudioOnly = true,
                height = 0,
                extension = "mp3",
            )
        )
        return options
    }

    fun enqueueDownload(
        context: Context,
        video: AnalyzedVideoInfo,
        format: DownloadFormatOption,
    ): DownloadTaskItem {
        val task = DownloadTaskItem(
            id = "dl_${UUID.randomUUID().toString().replace("-", "").take(12)}",
            url = video.url,
            title = video.title,
            thumbnailUrl = video.thumbnailUrl,
            formatLabel = format.labelAr,
            formatSelector = format.formatSelector,
            isAudioOnly = format.isAudioOnly,
            extension = format.extension,
            durationSec = video.durationSec,
            status = DownloadTaskStatus.QUEUED,
        )
        cancelledIds.remove(task.id)
        _tasks.update { listOf(task) + it }
        MediaDownloadService.startDownload(context, task.id)
        return task
    }

    fun retryTask(context: Context, taskId: String) {
        val existing = _tasks.value.firstOrNull { it.id == taskId } ?: return
        if (existing.isActive) return
        cancelledIds.remove(taskId)
        updateTask(taskId) {
            it.copy(
                status = DownloadTaskStatus.QUEUED,
                progressPercent = 0f,
                etaSeconds = -1L,
                errorMessage = null,
            )
        }
        MediaDownloadService.startDownload(context, taskId)
    }

    fun cancelTask(taskId: String) {
        cancelledIds.add(taskId)
        runCatching { YoutubeDL.getInstance().destroyProcessById(taskId) }
        updateTask(taskId) {
            if (it.status == DownloadTaskStatus.COMPLETED) it
            else it.copy(
                status = DownloadTaskStatus.CANCELLED,
                etaSeconds = -1L,
                errorMessage = "تم إلغاء التحميل.",
            )
        }
    }

    fun removeTask(taskId: String) {
        val task = _tasks.value.firstOrNull { it.id == taskId }
        if (task?.isActive == true) {
            cancelTask(taskId)
        }
        _tasks.update { list -> list.filterNot { it.id == taskId } }
    }

    fun clearFinishedTasks() {
        _tasks.update { list -> list.filter { it.isActive } }
    }

    fun getTask(taskId: String): DownloadTaskItem? =
        _tasks.value.firstOrNull { it.id == taskId }

    fun activeTasksCount(): Int = _tasks.value.count { it.isActive }

    suspend fun runDownloadTask(
        context: Context,
        taskId: String,
        onProgressNotification: (DownloadTaskItem) -> Unit,
    ) = withContext(Dispatchers.IO) {
        val task = getTask(taskId) ?: return@withContext
        if (cancelledIds.contains(taskId)) return@withContext

        if (!MediaStorageHelper.isNetworkAvailable(context)) {
            updateTask(taskId) {
                it.copy(
                    status = DownloadTaskStatus.FAILED,
                    errorMessage = "لا يوجد اتصال بالإنترنت. تحقق من الشبكة وحاول مرة أخرى.",
                )
            }
            return@withContext
        }

        if (!MediaStorageHelper.hasEnoughStorageSpace(context)) {
            updateTask(taskId) {
                it.copy(
                    status = DownloadTaskStatus.FAILED,
                    errorMessage = "المساحة التخزينية ممتلئة. أفرغ بعض المساحة ثم أعد المحاولة.",
                )
            }
            return@withContext
        }

        updateTask(taskId) { it.copy(status = DownloadTaskStatus.PREPARING, errorMessage = null, progressPercent = 0f) }
        getTask(taskId)?.let(onProgressNotification)

        val initRes = YtDlpInitializer.ensureInitialized(context)
        if (initRes.isFailure) {
            updateTask(taskId) {
                it.copy(
                    status = DownloadTaskStatus.FAILED,
                    errorMessage = "تعذر تهيئة محرك التحميل yt-dlp.",
                )
            }
            return@withContext
        }

        val tmpDir = File(context.cacheDir, "ytdlp_tmp/$taskId").apply {
            deleteRecursively()
            mkdirs()
        }

        try {
            val request = YoutubeDLRequest(task.url).apply {
                addOption("--no-playlist")
                addOption("--no-mtime")
                addOption("--newline")
                addOption("-f", task.formatSelector)
                addOption("-o", File(tmpDir, "%(title).90B.%(ext)s").absolutePath)
                if (task.isAudioOnly) {
                    addOption("-x")
                    addOption("--audio-format", "mp3")
                    addOption("--audio-quality", "0")
                } else if (YtDlpInitializer.isFfmpegReady) {
                    addOption("--merge-output-format", "mp4")
                }
            }

            YoutubeDL.getInstance().execute(request, taskId) { progress, etaInSeconds, line ->
                if (cancelledIds.contains(taskId)) return@execute
                val lowerLine = line.orEmpty().lowercase(Locale.ROOT)
                val isMerging = lowerLine.contains("[merger]") ||
                    lowerLine.contains("[extractaudio]") ||
                    lowerLine.contains("merging formats")
                val clampedProgress = if (progress >= 0f) progress.coerceIn(0f, 100f) else -1f

                updateTask(taskId) { cur ->
                    val nextProgress = if (clampedProgress >= 0f) clampedProgress else cur.progressPercent
                    cur.copy(
                        status = if (isMerging) DownloadTaskStatus.MERGING else DownloadTaskStatus.DOWNLOADING,
                        progressPercent = nextProgress,
                        etaSeconds = if (isMerging) -1L else etaInSeconds,
                    )
                }
                getTask(taskId)?.let(onProgressNotification)
            }

            if (cancelledIds.contains(taskId)) {
                return@withContext
            }

            val outputFile = tmpDir.walkTopDown()
                .filter { it.isFile && !it.name.endsWith(".part") && !it.name.endsWith(".ytdl") }
                .maxByOrNull { it.length() }
                ?: throw IOException("لم يُعثر على الملف النهائي بعد انتهاء التحميل.")

            val saved = MediaStorageHelper.saveToDownloads(
                context = context,
                sourceFile = outputFile,
                desiredTitle = task.title,
            ).getOrThrow()

            // Persist in dedicated Room history DB
            DownloadsDatabase.getInstance(context).downloadRecordDao().insert(
                DownloadRecordEntity(
                    url = task.url,
                    title = task.title,
                    thumbnailUrl = task.thumbnailUrl,
                    formatLabel = task.formatLabel,
                    isAudioOnly = task.isAudioOnly,
                    extension = saved.extension,
                    savedUriString = saved.uriString,
                    savedDisplayPath = saved.displayPath,
                    fileSizeBytes = saved.sizeBytes,
                    durationSec = task.durationSec,
                )
            )

            updateTask(taskId) {
                it.copy(
                    status = DownloadTaskStatus.COMPLETED,
                    progressPercent = 100f,
                    etaSeconds = -1L,
                    savedDisplayPath = saved.displayPath,
                    savedUriString = saved.uriString,
                    fileSizeBytes = saved.sizeBytes,
                    extension = saved.extension,
                    errorMessage = null,
                )
            }
            getTask(taskId)?.let(onProgressNotification)
        } catch (e: Throwable) {
            if (cancelledIds.contains(taskId)) {
                updateTask(taskId) {
                    it.copy(
                        status = DownloadTaskStatus.CANCELLED,
                        etaSeconds = -1L,
                        errorMessage = "تم إلغاء التحميل.",
                    )
                }
            } else {
                Log.w(TAG, "Download task $taskId failed", e)
                updateTask(taskId) {
                    it.copy(
                        status = DownloadTaskStatus.FAILED,
                        etaSeconds = -1L,
                        errorMessage = mapDownloadErrorToArabic(e),
                    )
                }
            }
        } finally {
            runCatching { tmpDir.deleteRecursively() }
        }
    }

    private fun updateTask(taskId: String, transform: (DownloadTaskItem) -> DownloadTaskItem) {
        _tasks.update { list ->
            list.map { if (it.id == taskId) transform(it) else it }
        }
    }
}
