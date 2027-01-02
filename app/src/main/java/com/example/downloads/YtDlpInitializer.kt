package com.example.downloads

import android.content.Context
import android.util.Log
import com.yausername.ffmpeg.FFmpeg
import com.yausername.youtubedl_android.YoutubeDL
import com.yausername.youtubedl_android.YoutubeDLException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

/**
 * Thread-safe, off-main-thread initializer and updater for youtubedl-android (yt-dlp + FFmpeg).
 * Stage 1 foundation — safe to call multiple times from ViewModel or Foreground Service.
 */
object YtDlpInitializer {
    private const val TAG = "YtDlpInitializer"
    private val initMutex = Mutex()

    @Volatile
    var isInitialized: Boolean = false
        private set

    @Volatile
    var isFfmpegReady: Boolean = false
        private set

    suspend fun ensureInitialized(context: Context): Result<Unit> = withContext(Dispatchers.IO) {
        if (isInitialized && isFfmpegReady) return@withContext Result.success(Unit)
        initMutex.withLock {
            if (isInitialized && isFfmpegReady) return@withContext Result.success(Unit)
            val appContext = context.applicationContext
            try {
                if (!isInitialized) {
                    YoutubeDL.getInstance().init(appContext)
                    isInitialized = true
                }
                if (!isFfmpegReady) {
                    runCatching {
                        FFmpeg.getInstance().init(appContext)
                        isFfmpegReady = true
                    }.onFailure { err ->
                        Log.w(TAG, "FFmpeg initialization failed", err)
                    }
                }
                Result.success(Unit)
            } catch (e: YoutubeDLException) {
                Log.e(TAG, "Failed to initialize YoutubeDL", e)
                Result.failure(e)
            } catch (e: Throwable) {
                Log.e(TAG, "Unexpected error initializing YoutubeDL", e)
                Result.failure(e)
            }
        }
    }

    suspend fun updateYtDlp(context: Context): Result<YoutubeDL.UpdateStatus?> =
        withContext(Dispatchers.IO) {
            val initResult = ensureInitialized(context)
            if (initResult.isFailure) {
                return@withContext Result.failure(
                    initResult.exceptionOrNull() ?: YoutubeDLException("تعذر تهيئة محرك التحميل."),
                )
            }
            try {
                val status = YoutubeDL.getInstance().updateYoutubeDL(
                    context.applicationContext,
                    YoutubeDL.UpdateChannel._STABLE,
                )
                Result.success(status)
            } catch (e: YoutubeDLException) {
                Log.e(TAG, "Failed to update yt-dlp", e)
                Result.failure(e)
            } catch (e: Throwable) {
                Log.e(TAG, "Unexpected error updating yt-dlp", e)
                Result.failure(e)
            }
        }
}
