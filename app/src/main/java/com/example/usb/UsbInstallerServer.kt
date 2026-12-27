package com.example.usb

import android.content.Context
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import java.io.BufferedReader
import java.io.ByteArrayOutputStream
import java.io.InputStreamReader
import java.net.InetAddress
import java.net.ServerSocket
import java.net.Socket
import java.nio.charset.StandardCharsets
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

/**
 * Embedded HTTP server on port 28903 that serves the bundled PC companion installer package
 * directly from the phone over USB Tethering or ADB port forwarding.
 */
class UsbInstallerServer(private val context: Context) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private var serverSocket: ServerSocket? = null
    private var job: Job? = null

    private val _isRunning = MutableStateFlow(false)
    val isRunning: StateFlow<Boolean> = _isRunning.asStateFlow()

    private val _downloadCount = MutableStateFlow(0)
    val downloadCount: StateFlow<Int> = _downloadCount.asStateFlow()

    private val bundledFiles = listOf(
        "usb_hub_pc.py",
        "config.py",
        "cursor_rescue.py",
        "native_mouse.py",
        "background_helper.py",
        "driver_bootstrapper.py",
        "driver_manager.py",
        "pc_updater.py",
        "virtual_display.py",
        "file_bridge_server.py",
        "adb_watcher.py",
        "devices.py",
        "install_usb_hub_windows.ps1",
        "INSTALL_WINDOWS.bat",
        "UNINSTALL_WINDOWS.bat",
        "setup_linux_macos.sh",
        "start_usb_hub.bat",
        "requirements.txt",
        "app_icon.png",
        "app_icon_512.png",
        "app_icon.ico",
        "README_AR.md",
        "drivers/windows/drivers_manifest.json",
        "drivers/windows/install_drivers.ps1",
        "drivers/windows/README_AR.md",
        "drivers/linux/drivers_manifest.json",
        "drivers/linux/install_drivers.sh",
        "drivers/linux/99-usb-hub-control.rules",
        "drivers/linux/README_AR.md",
        "drivers/macos/drivers_manifest.json",
        "drivers/macos/install_drivers.sh",
        "drivers/macos/README_AR.md",
    )

    fun start(port: Int = INSTALLER_PORT) {
        if (job?.isActive == true) return
        _isRunning.value = true
        job = scope.launch {
            runCatching {
                val server = ServerSocket(port, 8, InetAddress.getByName("0.0.0.0"))
                server.reuseAddress = true
                serverSocket = server
                while (isActive && !server.isClosed) {
                    val client = server.accept()
                    launch { handleClient(client) }
                }
            }.onFailure {
                _isRunning.value = false
            }
        }
    }

    fun stop() {
        runCatching { serverSocket?.close() }
        serverSocket = null
        job?.cancel()
        _isRunning.value = false
    }

    private fun handleClient(socket: Socket) {
        runCatching {
            val reader = BufferedReader(InputStreamReader(socket.getInputStream()))
            val requestLine = reader.readLine() ?: return@runCatching
            val path = requestLine.split(" ").getOrNull(1)?.substringBefore('?') ?: "/"
            val out = socket.getOutputStream()

            when {
                path == "/" || path == "/index.html" -> {
                    val html = buildPortalHtml().toByteArray(StandardCharsets.UTF_8)
                    writeResponse(out, "200 OK", "text/html; charset=utf-8", html)
                }
                path == "/download/usb_hub_pc_installer.zip" -> {
                    val zip = buildInstallerZip()
                    _downloadCount.value++
                    writeResponse(
                        out,
                        "200 OK",
                        "application/zip",
                        zip,
                        extraHeader = "Content-Disposition: attachment; filename=\"usb_hub_pc_installer.zip\"\r\n",
                    )
                }
                path.startsWith("/files/") -> {
                    val name = path.removePrefix("/files/")
                    if (name in bundledFiles) {
                        val bytes = context.assets.open("pc_companion/$name").use { it.readBytes() }
                        _downloadCount.value++
                        writeResponse(
                            out,
                            "200 OK",
                            "application/octet-stream",
                            bytes,
                            extraHeader = "Content-Disposition: attachment; filename=\"$name\"\r\n",
                        )
                    } else {
                        writeResponse(out, "404 Not Found", "text/plain; charset=utf-8", "File not found".toByteArray())
                    }
                }
                else -> {
                    writeResponse(out, "404 Not Found", "text/plain; charset=utf-8", "Not found".toByteArray())
                }
            }
            out.flush()
        }
        runCatching { socket.close() }
    }

    private fun buildInstallerZip(): ByteArray {
        val baos = ByteArrayOutputStream()
        ZipOutputStream(baos).use { zos ->
            for (name in bundledFiles) {
                runCatching {
                    val bytes = context.assets.open("pc_companion/$name").use { it.readBytes() }
                    zos.putNextEntry(ZipEntry("usb_hub_pc/$name"))
                    zos.write(bytes)
                    zos.closeEntry()
                }
            }
        }
        return baos.toByteArray()
    }

    private fun writeResponse(
        out: java.io.OutputStream,
        status: String,
        contentType: String,
        body: ByteArray,
        extraHeader: String = "",
    ) {
        val headers = (
            "HTTP/1.1 $status\r\n" +
                "Content-Type: $contentType\r\n" +
                "Content-Length: ${body.size}\r\n" +
                "Connection: close\r\n" +
                extraHeader +
                "\r\n"
            ).toByteArray(StandardCharsets.US_ASCII)
        out.write(headers)
        out.write(body)
    }

    private fun buildPortalHtml(): String = """
<!DOCTYPE html>
<html lang="ar" dir="rtl">
<head>
<meta charset="utf-8">
<meta name="viewport" content="width=device-width,initial-scale=1">
<title>Mezu Controller X — تثبيت برنامج الكمبيوتر</title>
<style>
  body { background:#0B0E14; color:#F0F4FA; font-family:system-ui,-apple-system,Segoe UI,sans-serif; margin:0; padding:32px 16px; }
  .card { max-width:680px; margin:0 auto; background:#131822; border:1px solid #283448; border-radius:20px; padding:28px; }
  h1 { color:#00D4FF; margin:0 0 8px; font-size:26px; }
  p { color:#9AA8BF; line-height:1.7; }
  .btn { display:inline-block; background:#00D4FF; color:#001F29; text-decoration:none; font-weight:700; padding:14px 24px; border-radius:12px; margin:16px 0 8px; }
  .btn:hover { opacity:0.92; }
  ol { color:#D6E2F0; line-height:1.9; padding-right:20px; }
  .files { display:flex; flex-wrap:wrap; gap:8px; margin-top:16px; }
  .chip { background:#1A2230; border:1px solid #283448; color:#10E88A; text-decoration:none; padding:8px 12px; border-radius:10px; font-family:monospace; font-size:13px; direction:ltr; }
  code { background:#07090E; color:#00D4FF; padding:2px 6px; border-radius:6px; direction:ltr; display:inline-block; }
</style>
</head>
<body>
  <div class="card">
    <h1>Mezu Controller X — مثبّت الكمبيوتر</h1>
    <p>هذه الصفحة مقدَّمة مباشرةً من هاتفك عبر كابل USB. حمّل الحزمة وشغّل المثبّت لتثبيت برنامج الكمبيوتر والتعريفات اللازمة (Python وADB وتعريف ViGEmBus لذراعي Xbox وPlayStation).</p>
    <a class="btn" href="/download/usb_hub_pc_installer.zip">⬇ تحميل الحزمة الكاملة (ZIP)</a>
    <ol>
      <li>فك الضغط عن ملف <code>usb_hub_pc_installer.zip</code>.</li>
      <li>على <strong>Windows</strong>: اضغط مرتين على <code>INSTALL_WINDOWS.bat</code> (سيطلب صلاحية المسؤول لتثبيت التعريفات وإنشاء اختصار سطح المكتب).</li>
      <li>على <strong>Linux / macOS</strong>: شغّل <code>bash setup_linux_macos.sh</code> ثم <code>usb-hub-control</code>.</li>
    </ol>
    <p style="margin-top:20px;font-size:13px;">أو حمّل الملفات بشكل منفصل:</p>
    <div class="files">
      ${bundledFiles.joinToString("\n") { "<a class=\"chip\" href=\"/files/$it\">$it</a>" }}
    </div>
  </div>
</body>
</html>
""".trimIndent()

    companion object {
        const val INSTALLER_PORT = 28903
    }
}
