package com.example

import com.example.files.FileBridgeClient
import com.example.files.FileBridgeException
import com.example.files.FileFilterCategory
import com.example.files.FileSortField
import com.example.files.MediaCategory
import com.example.files.buildBreadcrumbs
import com.example.files.detectMediaCategory
import com.example.files.formatFileSize
import okhttp3.Interceptor
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Protocol
import okhttp3.Response
import okhttp3.ResponseBody.Companion.toResponseBody
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class FileBridgeTest {

    private fun mockClient(handler: (okhttp3.Request) -> Response): FileBridgeClient {
        val interceptor = Interceptor { chain -> handler(chain.request()) }
        val ok = OkHttpClient.Builder().addInterceptor(interceptor).build()
        return FileBridgeClient(baseUrl = "http://127.0.0.1:28904", httpClient = ok)
    }

    private fun jsonResponse(req: okhttp3.Request, code: Int, body: String): Response =
        Response.Builder()
            .request(req)
            .protocol(Protocol.HTTP_1_1)
            .code(code)
            .message(if (code in 200..299) "OK" else "ERR")
            .body(body.toResponseBody("application/json".toMediaType()))
            .build()

    @Test
    fun `detectMediaCategory classifies files correctly`() {
        assertEquals(MediaCategory.IMAGE, detectMediaCategory(".jpg", "image/jpeg"))
        assertEquals(MediaCategory.VIDEO, detectMediaCategory(".mp4", "video/mp4"))
        assertEquals(MediaCategory.AUDIO, detectMediaCategory(".flac", "audio/flac"))
        assertEquals(MediaCategory.PDF, detectMediaCategory(".pdf", "application/pdf"))
        assertEquals(MediaCategory.EPUB, detectMediaCategory(".epub", "application/epub+zip"))
        assertEquals(MediaCategory.TEXT, detectMediaCategory(".txt", "text/plain"))
        assertEquals(MediaCategory.OTHER, detectMediaCategory(".bin", "application/octet-stream"))
    }

    @Test
    fun `buildBreadcrumbs builds nested segments for POSIX and Windows paths`() {
        val posix = buildBreadcrumbs("/home/user", "الرئيسية", "/home/user/Docs/Books")
        assertEquals(3, posix.size)
        assertEquals("Docs", posix[1].label)
        assertEquals("/home/user/Docs/Books", posix[2].path)

        val win = buildBreadcrumbs("C:\\", "القرص (C:)", "C:\\Users\\Me\\Music")
        assertEquals(4, win.size)
        assertEquals("Users", win[1].label)
        assertEquals("C:\\Users\\Me\\Music", win[3].path)
    }

    @Test
    fun `formatFileSize formats human readable units`() {
        assertEquals("512 B", formatFileSize(512))
        assertEquals("2.0 KB", formatFileSize(2048))
        assertEquals("1.5 MB", formatFileSize((1.5 * 1024 * 1024).toLong()))
    }

    @Test
    fun `listDrives and listDirectory parse server JSON`() {
        val client = mockClient { req ->
            when (req.url.encodedPath) {
                "/api/v1/drives" -> jsonResponse(
                    req,
                    200,
                    """{"ok":true,"drives":[{"id":"C","label":"System (C:)","mount_path":"C:\\","total_bytes":1000,"free_bytes":400,"filesystem":"NTFS"}]}""",
                )
                "/api/v1/list" -> jsonResponse(
                    req,
                    200,
                    """{"ok":true,"path":"C:\\Docs","parent":"C:\\","items":[{"name":"book.pdf","path":"C:\\Docs\\book.pdf","is_dir":false,"size":2048,"modified":1700000000000,"mime_type":"application/pdf","extension":".pdf"}]}""",
                )
                else -> jsonResponse(req, 404, """{"ok":false,"error":"missing"}""")
            }
        }

        val drives = client.listDrives()
        assertEquals(1, drives.size)
        assertEquals("C", drives[0].id)
        assertEquals(0.6f, drives[0].usedFraction, 0.01f)

        val listing = client.listDirectory("C:\\Docs", FileSortField.NAME, true, FileFilterCategory.ALL)
        assertEquals(1, listing.items.size)
        assertEquals(MediaCategory.PDF, listing.items[0].mediaCategory)
        assertEquals("C:\\", listing.parent)
    }

    @Test
    fun `uploadStream throws Conflict on HTTP 409`() {
        val client = mockClient { req ->
            jsonResponse(req, 409, """{"ok":false,"error":"يوجد ملف بنفس الاسم مسبقاً."}""")
        }
        try {
            val bytes = "hello".toByteArray()
            client.uploadStream(
                destDir = "/home/user",
                fileName = "dup.txt",
                mimeType = "text/plain",
                contentLength = bytes.size.toLong(),
                overwrite = false,
                openStream = { ByteArrayInputStream(bytes) },
                onProgress = { _, _ -> },
            )
            fail("Expected FileBridgeException.Conflict")
        } catch (e: FileBridgeException.Conflict) {
            assertEquals(409, e.httpCode)
        }
    }

    @Test
    fun `downloadStream streams bytes and reports progress`() {
        val payload = ByteArray(1024) { (it % 251).toByte() }
        val client = mockClient { req ->
            Response.Builder()
                .request(req)
                .protocol(Protocol.HTTP_1_1)
                .code(200)
                .message("OK")
                .body(payload.toResponseBody("application/octet-stream".toMediaType()))
                .build()
        }
        val out = ByteArrayOutputStream()
        var lastDone = 0L
        val total = client.downloadStream(
            remotePath = "/home/user/data.bin",
            outputStream = out,
            onProgress = { done, _ -> lastDone = done },
        )
        assertEquals(payload.size.toLong(), total)
        assertEquals(payload.size.toLong(), lastDone)
        assertTrue(payload.contentEquals(out.toByteArray()))
    }

    @Test
    fun `FileBridgeViewModel instantiates via AndroidViewModelFactory`() {
        val app = androidx.test.core.app.ApplicationProvider.getApplicationContext<android.app.Application>()
        val vm = androidx.lifecycle.ViewModelProvider.AndroidViewModelFactory.getInstance(app)
            .create(com.example.files.FileBridgeViewModel::class.java)
        assertTrue(vm.uiState.value.drives.isEmpty())
    }
}
