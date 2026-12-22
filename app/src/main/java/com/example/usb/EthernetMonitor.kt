package com.example.usb

import android.content.Context
import android.content.Intent
import android.net.TrafficStats
import android.os.Build
import android.provider.Settings
import java.net.Inet4Address
import java.net.Inet6Address
import java.net.InetAddress
import java.net.NetworkInterface
import kotlin.math.max

data class NetworkInterfaceInfo(
    val name: String,
    val ipv4: String?,
    val ipv6: String?,
    val mtu: Int,
    val isUp: Boolean,
    val isUsbLike: Boolean,
)

data class EthernetTelemetry(
    val usbInterfaces: List<NetworkInterfaceInfo> = emptyList(),
    val allActiveInterfaces: List<NetworkInterfaceInfo> = emptyList(),
    val rxKbps: Float = 0f,
    val txKbps: Float = 0f,
    val totalRxBytes: Long = 0L,
    val totalTxBytes: Long = 0L,
    val rxHistory: List<Float> = List(24) { 0f },
    val txHistory: List<Float> = List(24) { 0f },
    val lastPingMs: Long? = null,
    val lastPingHost: String = "127.0.0.1",
)

class EthernetMonitor {
    private var lastRxBytes: Long = TrafficStats.getTotalRxBytes().takeIf { it >= 0 } ?: 0L
    private var lastTxBytes: Long = TrafficStats.getTotalTxBytes().takeIf { it >= 0 } ?: 0L
    private var lastTimestampMs: Long = System.currentTimeMillis()
    private val rxHist = ArrayDeque<Float>(24).apply { repeat(24) { add(0f) } }
    private val txHist = ArrayDeque<Float>(24).apply { repeat(24) { add(0f) } }

    fun sample(): EthernetTelemetry {
        val all = mutableListOf<NetworkInterfaceInfo>()
        runCatching {
            val interfaces = NetworkInterface.getNetworkInterfaces()
            while (interfaces != null && interfaces.hasMoreElements()) {
                val iface = interfaces.nextElement()
                if (iface.isLoopback) continue
                val addrs = iface.inetAddresses.toList()
                val ipv4 = addrs.firstOrNull { it is Inet4Address }?.hostAddress
                val ipv6 = addrs.firstOrNull { it is Inet6Address }?.hostAddress?.substringBefore('%')
                val lower = iface.name.lowercase()
                val isUsbLike = lower.startsWith("rndis") ||
                    lower.startsWith("ncm") ||
                    lower.startsWith("usb") ||
                    lower.startsWith("eth") ||
                    lower.startsWith("ecm")
                if (iface.isUp || isUsbLike) {
                    all.add(
                        NetworkInterfaceInfo(
                            name = iface.name,
                            ipv4 = ipv4,
                            ipv6 = ipv6,
                            mtu = runCatching { iface.mtu }.getOrDefault(1500),
                            isUp = iface.isUp,
                            isUsbLike = isUsbLike,
                        )
                    )
                }
            }
        }

        val now = System.currentTimeMillis()
        val dtSec = max(0.2f, (now - lastTimestampMs) / 1000f)
        val curRx = TrafficStats.getTotalRxBytes().takeIf { it >= 0 } ?: lastRxBytes
        val curTx = TrafficStats.getTotalTxBytes().takeIf { it >= 0 } ?: lastTxBytes
        val rxKbps = max(0f, ((curRx - lastRxBytes) * 8f / 1000f) / dtSec)
        val txKbps = max(0f, ((curTx - lastTxBytes) * 8f / 1000f) / dtSec)

        lastRxBytes = curRx
        lastTxBytes = curTx
        lastTimestampMs = now

        if (rxHist.size >= 24) rxHist.removeFirst()
        rxHist.addLast(rxKbps)
        if (txHist.size >= 24) txHist.removeFirst()
        txHist.addLast(txKbps)

        return EthernetTelemetry(
            usbInterfaces = all.filter { it.isUsbLike },
            allActiveInterfaces = all.sortedByDescending { it.isUsbLike },
            rxKbps = rxKbps,
            txKbps = txKbps,
            totalRxBytes = curRx,
            totalTxBytes = curTx,
            rxHistory = rxHist.toList(),
            txHistory = txHist.toList(),
        )
    }

    fun measureReachableMs(host: String): Long? = runCatching {
        val start = System.nanoTime()
        val addr = InetAddress.getByName(host)
        val reachable = addr.isReachable(1200)
        if (reachable) (System.nanoTime() - start) / 1_000_000L else null
    }.getOrNull()

    companion object {
        fun openTetheringSettings(context: Context) {
            val candidates = listOf(
                Intent().setClassName("com.android.settings", "com.android.settings.TetherSettings"),
                Intent(Settings.ACTION_WIRELESS_SETTINGS),
                Intent(Settings.ACTION_SETTINGS),
            )
            for (intent in candidates) {
                intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                if (runCatching { context.startActivity(intent) }.isSuccess) return
            }
        }

        fun openDeveloperOptions(context: Context) {
            val intent = Intent(Settings.ACTION_APPLICATION_DEVELOPMENT_SETTINGS).apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            if (runCatching { context.startActivity(intent) }.isFailure) {
                runCatching {
                    context.startActivity(Intent(Settings.ACTION_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                }
            }
        }

        fun openUsbPreferences(context: Context) {
            val candidates = listOf(
                Intent().setClassName(
                    "com.android.settings",
                    "com.android.settings.Settings\$UsbDetailsActivity",
                ),
                Intent(Settings.ACTION_DEVICE_INFO_SETTINGS),
                Intent(Settings.ACTION_SETTINGS),
            )
            for (intent in candidates) {
                intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                if (runCatching { context.startActivity(intent) }.isSuccess) return
            }
        }

        fun supportsNativeUvcWebcam(): Boolean = Build.VERSION.SDK_INT >= 34
    }
}
