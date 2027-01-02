package com.example.downloads

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.yausername.youtubedl_android.YoutubeDL
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

data class DownloadsUiState(
    val urlInput: String = "",
    val isAnalyzing: Boolean = false,
    val analyzeError: String? = null,
    val analyzedVideo: AnalyzedVideoInfo? = null,
    val selectedFormatId: String? = null,
    val isUpdatingYtDlp: Boolean = false,
    val statusMessage: String? = null,
    val tasks: List<DownloadTaskItem> = emptyList(),
    val history: List<DownloadRecordEntity> = emptyList(),
) {
    val selectedFormat: DownloadFormatOption?
        get() = analyzedVideo?.formats?.firstOrNull { it.id == selectedFormatId }
            ?: analyzedVideo?.formats?.firstOrNull()

    val activeCount: Int
        get() = tasks.count { it.isActive }
}

class DownloadsViewModel(application: Application) : AndroidViewModel(application) {

    private val historyDao = DownloadsDatabase.getInstance(application).downloadRecordDao()

    private data class LocalState(
        val urlInput: String = "",
        val isAnalyzing: Boolean = false,
        val analyzeError: String? = null,
        val analyzedVideo: AnalyzedVideoInfo? = null,
        val selectedFormatId: String? = null,
        val isUpdatingYtDlp: Boolean = false,
        val statusMessage: String? = null,
    )

    private val local = MutableStateFlow(LocalState())

    val uiState: StateFlow<DownloadsUiState> = combine(
        local,
        MediaDownloadEngine.tasks,
        historyDao.observeAll(),
    ) { loc, tasks, history ->
        DownloadsUiState(
            urlInput = loc.urlInput,
            isAnalyzing = loc.isAnalyzing,
            analyzeError = loc.analyzeError,
            analyzedVideo = loc.analyzedVideo,
            selectedFormatId = loc.selectedFormatId,
            isUpdatingYtDlp = loc.isUpdatingYtDlp,
            statusMessage = loc.statusMessage,
            tasks = tasks,
            history = history,
        )
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5000),
        initialValue = DownloadsUiState(),
    )

    init {
        // Warm up yt-dlp and FFmpeg quietly in the background off the main thread
        viewModelScope.launch {
            YtDlpInitializer.ensureInitialized(getApplication())
        }
    }

    fun onUrlChanged(next: String) {
        local.update { it.copy(urlInput = next, analyzeError = null) }
    }

    fun analyzeUrl(overrideUrl: String? = null) {
        val target = (overrideUrl ?: local.value.urlInput).trim()
        if (target.isEmpty()) {
            local.update { it.copy(analyzeError = "ألصق رابط الفيديو أولاً.") }
            return
        }
        if (!isValidHttpUrl(target)) {
            local.update { it.copy(analyzeError = "الرابط غير صحيح. تأكد من أنه يبدأ بـ https:// أو http://.") }
            return
        }
        local.update {
            it.copy(
                urlInput = target,
                isAnalyzing = true,
                analyzeError = null,
                analyzedVideo = null,
            )
        }
        viewModelScope.launch {
            val res = MediaDownloadEngine.analyzeUrl(getApplication(), target)
            res.onSuccess { info ->
                local.update {
                    it.copy(
                        isAnalyzing = false,
                        analyzedVideo = info,
                        selectedFormatId = info.formats.firstOrNull()?.id,
                        analyzeError = null,
                    )
                }
            }.onFailure { err ->
                local.update {
                    it.copy(
                        isAnalyzing = false,
                        analyzeError = err.message ?: "تعذر تحليل الرابط.",
                    )
                }
            }
        }
    }

    fun selectFormat(formatId: String) {
        local.update { it.copy(selectedFormatId = formatId) }
    }

    fun startSelectedDownload() {
        val video = local.value.analyzedVideo ?: return
        val format = uiState.value.selectedFormat ?: return
        MediaDownloadEngine.enqueueDownload(getApplication(), video, format)
        local.update {
            it.copy(
                statusMessage = "بدأ تحميل «${video.title}» (${format.labelAr}) في الخلفية",
            )
        }
    }

    fun cancelTask(taskId: String) {
        MediaDownloadEngine.cancelTask(taskId)
        local.update { it.copy(statusMessage = "تم إلغاء التحميل.") }
    }

    fun retryTask(taskId: String) {
        MediaDownloadEngine.retryTask(getApplication(), taskId)
        local.update { it.copy(statusMessage = "إعادة محاولة التحميل...") }
    }

    fun removeTask(taskId: String) {
        MediaDownloadEngine.removeTask(taskId)
    }

    fun clearFinishedTasks() {
        MediaDownloadEngine.clearFinishedTasks()
    }

    fun updateYtDlp() {
        if (local.value.isUpdatingYtDlp) return
        local.update { it.copy(isUpdatingYtDlp = true) }
        viewModelScope.launch {
            val res = YtDlpInitializer.updateYtDlp(getApplication())
            res.onSuccess { status ->
                val msg = when (status) {
                    YoutubeDL.UpdateStatus.DONE -> "تم تحديث محرك yt-dlp إلى أحدث إصدار ✓"
                    YoutubeDL.UpdateStatus.ALREADY_UP_TO_DATE -> "محرك yt-dlp محدّث بالفعل ✓"
                    else -> "انتهى التحقق من تحديث yt-dlp."
                }
                local.update { it.copy(isUpdatingYtDlp = false, statusMessage = msg) }
            }.onFailure { err ->
                local.update {
                    it.copy(
                        isUpdatingYtDlp = false,
                        statusMessage = mapDownloadErrorToArabic(err),
                    )
                }
            }
        }
    }

    fun openMedia(uriString: String, extension: String) {
        if (!MediaStorageHelper.openFile(getApplication(), uriString, extension)) {
            local.update { it.copy(statusMessage = "تعذر فتح الملف. تأكد من وجود مشغل مناسب أو أن الملف لا يزال موجوداً.") }
        }
    }

    fun shareMedia(uriString: String, extension: String, title: String) {
        if (!MediaStorageHelper.shareFile(getApplication(), uriString, extension, title)) {
            local.update { it.copy(statusMessage = "تعذر مشاركة الملف.") }
        }
    }

    fun deleteHistoryRecord(id: Int) {
        viewModelScope.launch {
            historyDao.deleteById(id)
            local.update { it.copy(statusMessage = "تم حذف العنصر من السجل.") }
        }
    }

    fun clearHistory() {
        viewModelScope.launch {
            historyDao.clearAll()
            local.update { it.copy(statusMessage = "تم مسح سجل التحميلات.") }
        }
    }

    fun consumeStatusMessage() {
        local.update { it.copy(statusMessage = null) }
    }
}
