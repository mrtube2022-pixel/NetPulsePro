package com.netpulse.pro.diagnostics

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.net.NetworkInterface

data class PathMtuResult(
    val interfaceMtu: Int?,
    val discoveredMtu: Int?,
    val icmpBlocked: Boolean,
    val noteFa: String,
    val noteEn: String
)

object PathMtuProber {

    private const val IPV4_ICMP_OVERHEAD = 28 // 20 bytes IPv4 + 8 bytes ICMP

    fun payloadToMtu(icmpPayloadSize: Int): Int = icmpPayloadSize + IPV4_ICMP_OVERHEAD

    fun readActiveInterfaceMtu(): Int? {
        return runCatching {
            val ifaces = NetworkInterface.getNetworkInterfaces() ?: return null
            val list = ifaces.toList()
            list.firstOrNull { it.isUp && !it.isLoopback && !it.name.startsWith("tun") }?.mtu
                ?: list.firstOrNull { it.isUp && !it.isLoopback }?.mtu
        }.getOrNull()
    }

    /**
     * Performs binary-search Path MTU discovery over payload range [1252, 1472]
     * (MTU 1280..1500) using Android's /system/bin/ping with Don't Fragment flag.
     * Honestly reports if the carrier blocks ICMP instead of fabricating a value.
     */
    suspend fun discover(
        pingRunner: (host: String, payloadSize: Int) -> Boolean = ::execSystemPing
    ): PathMtuResult = withContext(Dispatchers.IO) {
        val ifaceMtu = readActiveInterfaceMtu()
        val host = listOf("1.1.1.1", "8.8.8.8").firstOrNull { pingRunner(it, 64) }
            ?: return@withContext PathMtuResult(
                interfaceMtu = ifaceMtu,
                discoveredMtu = null,
                icmpBlocked = true,
                noteFa = "اپراتور یا فایروال شبکه پاسخ ICMP Ping را مسدود کرده است، بنابراین MTU واقعی مسیر قابل اندازه‌گیری نیست.",
                noteEn = "ICMP ping probes appear blocked by this carrier/network, so Path MTU cannot be measured directly."
            )

        var low = 1252 // MTU 1280
        var high = 1472 // MTU 1500
        var bestPayload: Int? = null

        while (low <= high) {
            val mid = (low + high) / 2
            if (pingRunner(host, mid)) {
                bestPayload = mid
                low = mid + 1
            } else {
                high = mid - 1
            }
        }

        val discovered = bestPayload?.let { payloadToMtu(it) }
        val (noteFa, noteEn) = when {
            discovered == null -> Pair(
                "امکان عبور بسته‌های با پرچم DF تا ۱۲۸۰ بایت وجود نداشت.",
                "No DF probe succeeded even at minimum MTU 1280."
            )
            discovered == 1500 -> Pair(
                "MTU کامل استاندارد (1500) بدون تکه‌تکه شدن (Fragmentation) برقرار است.",
                "Optimal standard 1500-byte MTU with zero fragmentation."
            )
            discovered in 1400..1499 -> Pair(
                "MTU مسیر $discovered است (رایج در PPPoE یا شبکه‌های موبایل/VPN).",
                "Path MTU is $discovered bytes (common on PPPoE, cellular, or tunnels)."
            )
            else -> Pair(
                "MTU مسیر نسبتاً پایین ($discovered) است که می‌تواند سربار TCP را کمی افزایش دهد.",
                "Lower Path MTU ($discovered bytes) detected, which slightly raises packet overhead."
            )
        }

        PathMtuResult(
            interfaceMtu = ifaceMtu,
            discoveredMtu = discovered,
            icmpBlocked = false,
            noteFa = noteFa,
            noteEn = noteEn
        )
    }

    private fun execSystemPing(host: String, payloadSize: Int): Boolean {
        return runCatching {
            val proc = ProcessBuilder(
                "/system/bin/ping", "-M", "do", "-s", payloadSize.toString(), "-c", "1", "-W", "1", host
            ).redirectErrorStream(true).start()
            val exitCode = proc.waitFor()
            exitCode == 0
        }.getOrDefault(false)
    }
}
