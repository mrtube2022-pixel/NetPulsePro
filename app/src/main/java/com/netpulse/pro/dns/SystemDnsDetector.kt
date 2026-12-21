package com.netpulse.pro.dns

import android.content.Context
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import java.net.Inet4Address

/**
 * Discovers the real underlying ISP/router DNS servers from Android's physical
 * Wi-Fi or Cellular LinkProperties (strictly excluding VPN/TUN virtual interfaces).
 */
object SystemDnsDetector {

    fun detectSystemIpv4Dns(context: Context): List<String> {
        val cm = context.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager
            ?: return emptyList()

        val found = linkedSetOf<String>()
        val active = cm.activeNetwork
        val allNetworks = runCatching {
            @Suppress("DEPRECATION")
            cm.allNetworks.toList()
        }.getOrDefault(emptyList())

        // Prefer active physical network first, then any other connected Wi-Fi/Cellular network
        val ordered = buildList {
            if (active != null) add(active)
            allNetworks.forEach { if (it != active) add(it) }
        }

        for (net in ordered) {
            val caps = runCatching { cm.getNetworkCapabilities(net) }.getOrNull() ?: continue
            if (caps.hasTransport(NetworkCapabilities.TRANSPORT_VPN)) continue
            if (!caps.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) &&
                !caps.hasTransport(NetworkCapabilities.TRANSPORT_CELLULAR) &&
                !caps.hasTransport(NetworkCapabilities.TRANSPORT_ETHERNET)
            ) {
                continue
            }
            val linkProps = runCatching { cm.getLinkProperties(net) }.getOrNull() ?: continue
            for (addr in linkProps.dnsServers) {
                if (addr !is Inet4Address) continue
                val ip = addr.hostAddress ?: continue
                if (ip == SmartDnsVpnService.TUN_DNS_IP ||
                    ip == SmartDnsVpnService.TUN_CLIENT_IP ||
                    addr.isLoopbackAddress ||
                    addr.isAnyLocalAddress
                ) {
                    continue
                }
                found.add(ip)
            }
        }
        return found.toList().take(4)
    }
}
