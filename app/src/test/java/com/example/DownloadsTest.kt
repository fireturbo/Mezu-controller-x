package com.example

import android.app.Application
import androidx.lifecycle.ViewModelProvider
import androidx.test.core.app.ApplicationProvider
import com.example.downloads.DownloadsViewModel
import com.example.downloads.MediaStorageHelper
import com.example.downloads.formatDownloadBytes
import com.example.downloads.formatDuration
import com.example.downloads.formatEtaAr
import com.example.downloads.isValidHttpUrl
import com.example.downloads.mapDownloadErrorToArabic
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.net.UnknownHostException

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class DownloadsTest {

    @Test
    fun `isValidHttpUrl accepts valid web URLs and rejects invalid ones`() {
        assertTrue(isValidHttpUrl("https://www.youtube.com/watch?v=dQw4w9WgXcQ"))
        assertTrue(isValidHttpUrl("http://example.com/video.mp4"))
        assertFalse(isValidHttpUrl(""))
        assertFalse(isValidHttpUrl("not a url"))
        assertFalse(isValidHttpUrl("ftp://example.com/file.mp4"))
        assertFalse(isValidHttpUrl("javascript:alert(1)"))
    }

    @Test
    fun `formatDuration and formatEtaAr produce readable output`() {
        assertEquals("غير محدد", formatDuration(0))
        assertEquals("3:45", formatDuration(225))
        assertEquals("1:02:05", formatDuration(3725))
        assertEquals("", formatEtaAr(0))
        assertEquals("المتبقي 45ث", formatEtaAr(45))
        assertEquals("المتبقي 2د 10ث", formatEtaAr(130))
    }

    @Test
    fun `formatDownloadBytes formats KB MB GB`() {
        assertEquals("500 B", formatDownloadBytes(500))
        assertEquals("1.5 MB", formatDownloadBytes((1.5 * 1024 * 1024).toLong()))
    }

    @Test
    fun `mapDownloadErrorToArabic maps network storage and url errors`() {
        assertTrue(mapDownloadErrorToArabic(UnknownHostException("host")).contains("إنترنت"))
        assertTrue(mapDownloadErrorToArabic(Exception("No space left on device (ENOSPC)")).contains("المساحة"))
        assertTrue(mapDownloadErrorToArabic(Exception("Unsupported URL")).contains("الرابط"))
    }

    @Test
    fun `sanitizeFileName removes illegal characters and sets extension`() {
        val clean = MediaStorageHelper.sanitizeFileName("My/Video:*?\"<>|Test", "MP3")
        assertTrue(clean.endsWith(".mp3"))
        assertFalse(clean.contains("/"))
        assertFalse(clean.contains(":"))
        assertFalse(clean.contains("?"))
    }

    @Test
    fun `DownloadsViewModel instantiates via AndroidViewModelFactory`() {
        val app = ApplicationProvider.getApplicationContext<Application>()
        val vm = ViewModelProvider.AndroidViewModelFactory.getInstance(app)
            .create(DownloadsViewModel::class.java)
        assertTrue(vm.uiState.value.tasks.isEmpty())
    }
}
