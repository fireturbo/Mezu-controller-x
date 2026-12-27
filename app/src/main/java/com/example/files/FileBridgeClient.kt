package com.example.files

import okhttp3.Call
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.MediaType.Companion.toMediaTypeOrNull
import okhttp3.MultipartBody
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody
import okio.BufferedSink
import org.json.JSONObject
import java.io.IOException
import java.io.InputStream
import java.io.OutputStream
import java.util.concurrent.TimeUnit

/**
 * OkHttp client for the localhost File & Media Bridge server (127.0.0.1:28904).
 * Streams uploads and downloads directly without loading entire files into RAM.
 */
class FileBridgeClient(
    val baseUrl: String = DEFAULT_BASE_URL,
    private val httpClient: OkHttpClient = defaultOkHttpClient(),
) {
    private val parsedBase = baseUrl.trimEnd('/').toHttpUrl()

    fun buildDownloadUrl(remotePath: String): String =
        parsedBase.newBuilder()
            .addPathSegments("api/v1/download")
            .addQueryParameter("path", remotePath)
            .build()
            .toString()

    fun checkHealth(): FileBridgeHealth {
        val url = parsedBase.newBuilder().addPathSegments("api/v1/health").build()
        val req = Request.Builder().url(url).get().build()
        return executeJson(req) { json ->
            FileBridgeHealth(
                ok = json.optBoolean("ok", false),
                service = json.optString("service", ""),
                version = json.optString("version", ""),
                platform = json.optString("platform", ""),
                maxUploadBytes = json.optLong("max_upload_bytes", 0L),
                drivesCount = json.optInt("drives_count", 0),
            )
        }
    }

    fun listDrives(): List<DriveInfo> {
        val url = parsedBase.newBuilder().addPathSegments("api/v1/drives").build()
        val req = Request.Builder().url(url).get().build()
        return executeJson(req) { json ->
            val arr = json.optJSONArray("drives") ?: return@executeJson emptyList()
            buildList(arr.length()) {
                for (i in 0 until arr.length()) {
                    val o = arr.optJSONObject(i) ?: continue
                    add(
                        DriveInfo(
                            id = o.optString("id"),
                            label = o.optString("label"),
                            mountPath = o.optString("mount_path"),
                            totalBytes = o.optLong("total_bytes"),
                            freeBytes = o.optLong("free_bytes"),
                            filesystem = o.optString("filesystem"),
                        )
                    )
                }
            }
        }
    }

    fun listDirectory(
        path: String,
        sort: FileSortField = FileSortField.NAME,
        ascending: Boolean = true,
        filter: FileFilterCategory = FileFilterCategory.ALL,
    ): DirectoryListing {
        val url = parsedBase.newBuilder()
            .addPathSegments("api/v1/list")
            .addQueryParameter("path", path)
            .addQueryParameter("sort", sort.apiValue)
            .addQueryParameter("order", if (ascending) "asc" else "desc")
            .addQueryParameter("filter", filter.apiValue)
            .build()
        val req = Request.Builder().url(url).get().build()
        return executeJson(req) { json ->
            val arr = json.optJSONArray("items")
            val items = if (arr == null) emptyList() else buildList(arr.length()) {
                for (i in 0 until arr.length()) {
                    val o = arr.optJSONObject(i) ?: continue
                    add(parseItem(o))
                }
            }
            DirectoryListing(
                path = json.optString("path", path),
                parent = if (json.isNull("parent")) null else json.optString("parent").takeIf { it.isNotBlank() },
                items = items,
            )
        }
    }

    fun stat(path: String): RemoteFileItem {
        val url = parsedBase.newBuilder()
            .addPathSegments("api/v1/stat")
            .addQueryParameter("path", path)
            .build()
        val req = Request.Builder().url(url).get().build()
        return executeJson(req) { json ->
            val itemObj = json.optJSONObject("item") ?: throw FileBridgeException.NotFound("العنصر غير متاح.")
            parseItem(itemObj)
        }
    }

    fun mkdir(path: String): RemoteFileItem {
        val url = parsedBase.newBuilder()
            .addPathSegments("api/v1/mkdir")
            .addQueryParameter("path", path)
            .build()
        val emptyBody = RequestBody.create(null, ByteArray(0))
        val req = Request.Builder().url(url).post(emptyBody).build()
        return executeJson(req) { json ->
            val itemObj = json.optJSONObject("item") ?: throw FileBridgeException.Network("استجابة غير مكتملة.")
            parseItem(itemObj)
        }
    }

    fun downloadStream(
        remotePath: String,
        outputStream: OutputStream,
        onProgress: (done: Long, total: Long) -> Unit,
        onCallCreated: (Call) -> Unit = {},
    ): Long {
        val req = Request.Builder().url(buildDownloadUrl(remotePath)).get().build()
        val call = httpClient.newCall(req)
        onCallCreated(call)
        call.execute().use { resp ->
            if (!resp.isSuccessful) {
                throw mapHttpError(resp.code, resp.body?.string().orEmpty())
            }
            val body = resp.body ?: throw FileBridgeException.Network("استجابة فارغة من الكمبيوتر.")
            val total = body.contentLength()
            var copied = 0L
            val buf = ByteArray(64 * 1024)
            body.byteStream().use { input ->
                while (true) {
                    val read = input.read(buf)
                    if (read == -1) break
                    outputStream.write(buf, 0, read)
                    copied += read
                    onProgress(copied, total)
                }
                outputStream.flush()
            }
            return copied
        }
    }

    fun uploadStream(
        destDir: String,
        fileName: String,
        mimeType: String?,
        contentLength: Long,
        overwrite: Boolean,
        openStream: () -> InputStream,
        onProgress: (done: Long, total: Long) -> Unit,
        onCallCreated: (Call) -> Unit = {},
    ): RemoteFileItem {
        val url = parsedBase.newBuilder()
            .addPathSegments("api/v1/upload")
            .addQueryParameter("path", destDir)
            .addQueryParameter("overwrite", overwrite.toString())
            .build()

        val mediaType = (mimeType ?: "application/octet-stream").toMediaTypeOrNull()
        val streamingBody = object : RequestBody() {
            override fun contentType() = mediaType
            override fun contentLength(): Long = if (contentLength >= 0L) contentLength else -1L
            override fun writeTo(sink: BufferedSink) {
                var sent = 0L
                val buf = ByteArray(64 * 1024)
                openStream().use { input ->
                    while (true) {
                        val read = input.read(buf)
                        if (read == -1) break
                        sink.write(buf, 0, read)
                        sent += read
                        onProgress(sent, contentLength)
                    }
                }
            }
        }

        val multipart = MultipartBody.Builder()
            .setType(MultipartBody.FORM)
            .addFormDataPart("file", fileName, streamingBody)
            .build()

        val req = Request.Builder().url(url).post(multipart).build()
        val call = httpClient.newCall(req)
        onCallCreated(call)
        call.execute().use { resp ->
            val raw = resp.body?.string().orEmpty()
            if (!resp.isSuccessful) {
                throw mapHttpError(resp.code, raw)
            }
            val json = JSONObject(raw)
            val obj = json.optJSONObject("item") ?: throw FileBridgeException.Network("تم الرفع لكن تعذر قراءة معلومات الملف.")
            return parseItem(obj)
        }
    }

    private fun <T> executeJson(req: Request, parser: (JSONObject) -> T): T {
        try {
            httpClient.newCall(req).execute().use { resp ->
                val raw = resp.body?.string().orEmpty()
                if (!resp.isSuccessful) {
                    throw mapHttpError(resp.code, raw)
                }
                return parser(JSONObject(raw))
            }
        } catch (e: FileBridgeException) {
            throw e
        } catch (e: IOException) {
            throw FileBridgeException.Network("تعذر الاتصال بالكمبيوتر عبر كابل USB.")
        } catch (e: Exception) {
            throw FileBridgeException.Network("استجابة غير متوقعة من خادم الملفات.")
        }
    }

    private fun parseItem(o: JSONObject): RemoteFileItem = RemoteFileItem(
        name = o.optString("name"),
        path = o.optString("path"),
        isDir = o.optBoolean("is_dir", false),
        size = o.optLong("size", 0L),
        modifiedMillis = o.optLong("modified", 0L),
        mimeType = o.optString("mime_type", "application/octet-stream"),
        extension = o.optString("extension", ""),
    )

    private fun mapHttpError(code: Int, rawBody: String): FileBridgeException {
        val serverMsg = runCatching { JSONObject(rawBody).optString("error") }.getOrNull().orEmpty()
        return when (code) {
            403 -> FileBridgeException.Forbidden(serverMsg.ifBlank { "الوصول إلى هذا المسار غير مسموح." })
            404 -> FileBridgeException.NotFound(serverMsg.ifBlank { "الملف أو المجلد غير موجود." })
            409 -> FileBridgeException.Conflict(serverMsg.ifBlank { "يوجد ملف بنفس الاسم مسبقاً." })
            413 -> FileBridgeException.TooLarge(serverMsg.ifBlank { "حجم الملف أكبر من الحد المسموح." })
            507 -> FileBridgeException.InsufficientStorage(serverMsg.ifBlank { "لا توجد مساحة كافية على القرص." })
            else -> FileBridgeException.Network(serverMsg.ifBlank { "فشل الطلب (رمز $code)." })
        }
    }

    companion object {
        const val DEFAULT_PORT = 28904
        const val DEFAULT_BASE_URL = "http://127.0.0.1:$DEFAULT_PORT"

        fun defaultOkHttpClient(): OkHttpClient = OkHttpClient.Builder()
            .connectTimeout(4, TimeUnit.SECONDS)
            .readTimeout(45, TimeUnit.SECONDS)
            .writeTimeout(60, TimeUnit.SECONDS)
            .retryOnConnectionFailure(true)
            .build()
    }
}
