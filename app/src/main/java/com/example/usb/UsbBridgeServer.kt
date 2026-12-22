package com.example.usb

import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.hardware.usb.UsbManager
import android.os.BatteryManager
import android.os.Build
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager
import com.example.data.ConnectionState
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import java.io.BufferedInputStream
import java.io.DataInputStream
import java.io.OutputStream
import java.net.InetAddress
import java.net.ServerSocket
import java.net.Socket
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.atomic.AtomicLong

data class UsbHardwareSnapshot(
    val isUsbCablePlugged: Boolean = false,
    val isUsbDataConnected: Boolean = false,
    val attachedDeviceCount: Int = 0,
    val accessoryCount: Int = 0,
    val batteryLevelPct: Int = 0,
    val powerSourceLabel: String = "غير معروف",
    val configFsStatus: HidProtocol.ConfigFsStatus = HidProtocol.ConfigFsStatus(false, emptyList(), false),
)

class UsbBridgeServer(private val context: Context) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    private var hidServerSocket: ServerSocket? = null
    private var hidServerJob: Job? = null
    private val hidClients = CopyOnWriteArrayList<Socket>()
    private val outboundQueue = Channel<ByteArray>(capacity = 256)
    private var writerJob: Job? = null

    private var webcamServerSocket: ServerSocket? = null
    private var webcamJob: Job? = null
    private val webcamOutputs = CopyOnWriteArrayList<OutputStream>()

    private var displayServerSocket: ServerSocket? = null
    private var displayJob: Job? = null

    private val packetCounter = AtomicLong(0)
    private val webcamFrameCounter = AtomicLong(0)

    private val _connectionState = MutableStateFlow(ConnectionState.DISCONNECTED)
    val connectionState: StateFlow<ConnectionState> = _connectionState.asStateFlow()

    private val _packetsSent = MutableStateFlow(0L)
    val packetsSent: StateFlow<Long> = _packetsSent.asStateFlow()

    private val _lastPacketHex = MutableStateFlow("--")
    val lastPacketHex: StateFlow<String> = _lastPacketHex.asStateFlow()

    private val _activeClientAddress = MutableStateFlow<String?>(null)
    val activeClientAddress: StateFlow<String?> = _activeClientAddress.asStateFlow()

    private val _webcamServerRunning = MutableStateFlow(false)
    val webcamServerRunning: StateFlow<Boolean> = _webcamServerRunning.asStateFlow()

    private val _webcamViewerCount = MutableStateFlow(0)
    val webcamViewerCount: StateFlow<Int> = _webcamViewerCount.asStateFlow()

    private val _webcamFramesStreamed = MutableStateFlow(0L)
    val webcamFramesStreamed: StateFlow<Long> = _webcamFramesStreamed.asStateFlow()

    private val _displayServerRunning = MutableStateFlow(false)
    val displayServerRunning: StateFlow<Boolean> = _displayServerRunning.asStateFlow()

    private val _displayFrame = MutableStateFlow<Bitmap?>(null)
    val displayFrame: StateFlow<Bitmap?> = _displayFrame.asStateFlow()

    private val _displayFps = MutableStateFlow(0)
    val displayFps: StateFlow<Int> = _displayFps.asStateFlow()

    private val _displayBitrateMbps = MutableStateFlow(0f)
    val displayBitrateMbps: StateFlow<Float> = _displayBitrateMbps.asStateFlow()

    private val _displayFrameSize = MutableStateFlow("--")
    val displayFrameSize: StateFlow<String> = _displayFrameSize.asStateFlow()

    private val _hardwareSnapshot = MutableStateFlow(readHardwareSnapshot())
    val hardwareSnapshot: StateFlow<UsbHardwareSnapshot> = _hardwareSnapshot.asStateFlow()

    fun refreshHardwareSnapshot() {
        _hardwareSnapshot.value = readHardwareSnapshot()
    }

    private fun readHardwareSnapshot(): UsbHardwareSnapshot {
        val batteryIntent = runCatching {
            context.registerReceiver(null, IntentFilter(Intent.ACTION_BATTERY_CHANGED))
        }.getOrNull()
        val plugged = batteryIntent?.getIntExtra(BatteryManager.EXTRA_PLUGGED, 0) ?: 0
        val level = batteryIntent?.getIntExtra(BatteryManager.EXTRA_LEVEL, -1) ?: -1
        val scale = batteryIntent?.getIntExtra(BatteryManager.EXTRA_SCALE, 100) ?: 100
        val pct = if (level >= 0 && scale > 0) (level * 100 / scale) else 0
        val isUsbPlugged = (plugged and BatteryManager.BATTERY_PLUGGED_USB) != 0
        val source = when {
            isUsbPlugged -> "كابل USB"
            (plugged and BatteryManager.BATTERY_PLUGGED_AC) != 0 -> "شاحن حائط AC"
            (plugged and BatteryManager.BATTERY_PLUGGED_WIRELESS) != 0 -> "شحن لاسلكي"
            else -> "البطارية"
        }

        val usbManager = runCatching { context.getSystemService(Context.USB_SERVICE) as? UsbManager }.getOrNull()
        val devices = runCatching { usbManager?.deviceList?.size ?: 0 }.getOrDefault(0)
        val accessories = runCatching { usbManager?.accessoryList?.size ?: 0 }.getOrDefault(0)

        return UsbHardwareSnapshot(
            isUsbCablePlugged = isUsbPlugged || accessories > 0 || devices > 0,
            isUsbDataConnected = hidClients.isNotEmpty() || accessories > 0,
            attachedDeviceCount = devices,
            accessoryCount = accessories,
            batteryLevelPct = pct,
            powerSourceLabel = source,
            configFsStatus = HidProtocol.probeConfigFs(),
        )
    }

    fun startHidBridge(port: Int = 28900) {
        if (hidServerJob?.isActive == true) return
        _connectionState.value = ConnectionState.LISTENING
        writerJob = scope.launch {
            for (frame in outboundQueue) {
                val iterator = hidClients.iterator()
                while (iterator.hasNext()) {
                    val client = iterator.next()
                    val ok = runCatching {
                        client.getOutputStream().write(frame)
                        client.getOutputStream().flush()
                    }.isSuccess
                    if (!ok) {
                        runCatching { client.close() }
                        hidClients.remove(client)
                    }
                }
                if (hidClients.isEmpty() && _connectionState.value == ConnectionState.CONNECTED) {
                    _connectionState.value = ConnectionState.LISTENING
                    _activeClientAddress.value = null
                    refreshHardwareSnapshot()
                }
            }
        }
        hidServerJob = scope.launch {
            runCatching {
                val server = ServerSocket(port, 8, InetAddress.getByName("0.0.0.0"))
                server.reuseAddress = true
                hidServerSocket = server
                while (isActive && !server.isClosed) {
                    val client = server.accept()
                    client.tcpNoDelay = true
                    hidClients.add(client)
                    _activeClientAddress.value = client.inetAddress?.hostAddress ?: "USB-PC"
                    _connectionState.value = ConnectionState.CONNECTED
                    refreshHardwareSnapshot()
                    launch { listenForFeedback(client) }
                }
            }.onFailure {
                if (isActive) _connectionState.value = ConnectionState.ERROR
            }
        }
    }

    @Volatile
    var rumbleScale: Float = 0.85f

    private fun listenForFeedback(client: Socket) {
        val vibrator: Vibrator? = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            runCatching {
                (context.getSystemService(Context.VIBRATOR_MANAGER_SERVICE) as? VibratorManager)?.defaultVibrator
            }.getOrNull()
        } else {
            @Suppress("DEPRECATION")
            runCatching { context.getSystemService(Context.VIBRATOR_SERVICE) as? Vibrator }.getOrNull()
        }
        runCatching {
            val input = DataInputStream(BufferedInputStream(client.getInputStream()))
            while (!client.isClosed) {
                val magic = input.readUnsignedByte()
                if (magic != 0xAA) continue
                val ptype = input.readUnsignedByte()
                val large = input.readUnsignedByte()
                val small = input.readUnsignedByte()
                if (ptype == 0x01 && vibrator?.hasVibrator() == true) {
                    val peak = maxOf(large, small)
                    val amp = (peak * rumbleScale).toInt().coerceIn(0, 255)
                    if (amp > 12) {
                        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                            vibrator.vibrate(VibrationEffect.createOneShot(90L, amp))
                        } else {
                            @Suppress("DEPRECATION")
                            vibrator.vibrate(70L)
                        }
                    }
                }
            }
        }
    }

    fun stopHidBridge() {
        hidClients.forEach { runCatching { it.close() } }
        hidClients.clear()
        runCatching { hidServerSocket?.close() }
        hidServerSocket = null
        hidServerJob?.cancel()
        writerJob?.cancel()
        _activeClientAddress.value = null
        _connectionState.value = ConnectionState.DISCONNECTED
        refreshHardwareSnapshot()
    }

    fun sendHidPacket(frame: ByteArray) {
        val count = packetCounter.incrementAndGet()
        _packetsSent.value = count
        _lastPacketHex.value = HidProtocol.toHexPreview(frame)
        outboundQueue.trySend(frame)
    }

    /** Starts HTTP MJPEG server so OBS / browser / PC receiver can read phone camera over USB. */
    fun startWebcamMjpegServer(port: Int = 28901) {
        if (webcamJob?.isActive == true) return
        _webcamServerRunning.value = true
        webcamJob = scope.launch {
            runCatching {
                val server = ServerSocket(port, 6, InetAddress.getByName("0.0.0.0"))
                server.reuseAddress = true
                webcamServerSocket = server
                while (isActive && !server.isClosed) {
                    val client = server.accept()
                    client.tcpNoDelay = true
                    launch {
                        runCatching {
                            val header = (
                                "HTTP/1.1 200 OK\r\n" +
                                    "Connection: close\r\n" +
                                    "Cache-Control: no-cache\r\n" +
                                    "Pragma: no-cache\r\n" +
                                    "Content-Type: multipart/x-mixed-replace; boundary=frame\r\n\r\n"
                                ).toByteArray()
                            val out = client.getOutputStream()
                            out.write(header)
                            out.flush()
                            webcamOutputs.add(out)
                            _webcamViewerCount.value = webcamOutputs.size
                        }.onFailure {
                            runCatching { client.close() }
                        }
                    }
                }
            }.onFailure {
                _webcamServerRunning.value = false
            }
        }
    }

    fun pushWebcamJpeg(jpegBytes: ByteArray) {
        if (webcamOutputs.isEmpty()) return
        val partHeader = (
            "--frame\r\nContent-Type: image/jpeg\r\nContent-Length: ${jpegBytes.size}\r\n\r\n"
            ).toByteArray()
        val dead = mutableListOf<OutputStream>()
        for (out in webcamOutputs) {
            val ok = runCatching {
                out.write(partHeader)
                out.write(jpegBytes)
                out.write("\r\n".toByteArray())
                out.flush()
            }.isSuccess
            if (!ok) dead.add(out)
        }
        if (dead.isNotEmpty()) {
            webcamOutputs.removeAll(dead.toSet())
            _webcamViewerCount.value = webcamOutputs.size
        }
        _webcamFramesStreamed.value = webcamFrameCounter.incrementAndGet()
    }

    fun stopWebcamMjpegServer() {
        webcamOutputs.forEach { runCatching { it.close() } }
        webcamOutputs.clear()
        runCatching { webcamServerSocket?.close() }
        webcamServerSocket = null
        webcamJob?.cancel()
        _webcamServerRunning.value = false
        _webcamViewerCount.value = 0
    }

    /** Receives length-prefixed JPEG frames ([int32 BE length][jpeg bytes]) for USB external display mode. */
    fun startDisplayReceiver(port: Int = 28902) {
        if (displayJob?.isActive == true) return
        _displayServerRunning.value = true
        displayJob = scope.launch {
            runCatching {
                val server = ServerSocket(port, 2, InetAddress.getByName("0.0.0.0"))
                server.reuseAddress = true
                displayServerSocket = server
                while (isActive && !server.isClosed) {
                    val client = server.accept()
                    client.tcpNoDelay = true
                    var framesInWindow = 0
                    var bytesInWindow = 0L
                    var windowStart = System.currentTimeMillis()
                    runCatching {
                        val input = DataInputStream(BufferedInputStream(client.getInputStream()))
                        while (isActive && !client.isClosed) {
                            val len = input.readInt()
                            if (len <= 0 || len > 12_000_000) break
                            val buf = ByteArray(len)
                            input.readFully(buf)
                            val bmp = BitmapFactory.decodeByteArray(buf, 0, len)
                            if (bmp != null) {
                                _displayFrame.value = bmp
                                _displayFrameSize.value = "${bmp.width}x${bmp.height}"
                                framesInWindow++
                                bytesInWindow += len
                                val now = System.currentTimeMillis()
                                val elapsedMs = now - windowStart
                                if (elapsedMs >= 1000L) {
                                    _displayFps.value = framesInWindow
                                    _displayBitrateMbps.value = (bytesInWindow * 8f / (elapsedMs / 1000f)) / 1_000_000f
                                    framesInWindow = 0
                                    bytesInWindow = 0L
                                    windowStart = now
                                }
                            }
                        }
                    }
                    runCatching { client.close() }
                    _displayFps.value = 0
                    _displayBitrateMbps.value = 0f
                }
            }.onFailure {
                _displayServerRunning.value = false
            }
        }
    }

    fun stopDisplayReceiver() {
        runCatching { displayServerSocket?.close() }
        displayServerSocket = null
        displayJob?.cancel()
        _displayServerRunning.value = false
        _displayFps.value = 0
        _displayBitrateMbps.value = 0f
    }

    fun shutdown() {
        stopHidBridge()
        stopWebcamMjpegServer()
        stopDisplayReceiver()
    }
}
