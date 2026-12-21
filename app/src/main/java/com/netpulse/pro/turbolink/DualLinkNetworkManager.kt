package com.netpulse.pro.turbolink

import android.content.Context
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import android.net.NetworkRequest
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import okhttp3.Dns
import okhttp3.OkHttpClient
import java.net.InetAddress
import java.util.concurrent.TimeUnit

data class DualLinkStatus(
    val wifiAvailable: Boolean = false,
    val cellularAvailable: Boolean = false
)

/**
 * Simultaneously requests TRANSPORT_WIFI and TRANSPORT_CELLULAR networks and builds
 * OkHttpClients bound directly to each link's SocketFactory & DNS resolver.
 * Releases callbacks cleanly when finished so mobile data is never held open idly.
 */
class DualLinkNetworkManager(context: Context) {

    private val cm = context.getSystemService(Context.CONNECTIVITY_SERVICE) as ConnectivityManager

    @Volatile
    private var wifiNetwork: Network? = null

    @Volatile
    private var cellularNetwork: Network? = null

    private var wifiCallback: ConnectivityManager.NetworkCallback? = null
    private var cellCallback: ConnectivityManager.NetworkCallback? = null

    private val _status = MutableStateFlow(DualLinkStatus())
    val status: StateFlow<DualLinkStatus> = _status.asStateFlow()

    fun acquireLinks() {
        releaseLinks()

        val wifiReq = NetworkRequest.Builder()
            .addTransportType(NetworkCapabilities.TRANSPORT_WIFI)
            .addCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
            .build()
        val cellReq = NetworkRequest.Builder()
            .addTransportType(NetworkCapabilities.TRANSPORT_CELLULAR)
            .addCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
            .build()

        val wCb = object : ConnectivityManager.NetworkCallback() {
            override fun onAvailable(network: Network) {
                wifiNetwork = network
                updateStatus()
            }

            override fun onLost(network: Network) {
                if (wifiNetwork == network) wifiNetwork = null
                updateStatus()
            }
        }
        val cCb = object : ConnectivityManager.NetworkCallback() {
            override fun onAvailable(network: Network) {
                cellularNetwork = network
                updateStatus()
            }

            override fun onLost(network: Network) {
                if (cellularNetwork == network) cellularNetwork = null
                updateStatus()
            }
        }

        wifiCallback = wCb
        cellCallback = cCb

        runCatching { cm.requestNetwork(wifiReq, wCb) }
        runCatching { cm.requestNetwork(cellReq, cCb) }
    }

    fun releaseLinks() {
        wifiCallback?.let { runCatching { cm.unregisterNetworkCallback(it) } }
        cellCallback?.let { runCatching { cm.unregisterNetworkCallback(it) } }
        wifiCallback = null
        cellCallback = null
        wifiNetwork = null
        cellularNetwork = null
        updateStatus()
    }

    fun buildWifiClient(): OkHttpClient? = wifiNetwork?.let { buildBoundClient(it) }

    fun buildCellularClient(): OkHttpClient? = cellularNetwork?.let { buildBoundClient(it) }

    fun buildDefaultClient(): OkHttpClient = OkHttpClient.Builder()
        .connectTimeout(6, TimeUnit.SECONDS)
        .readTimeout(15, TimeUnit.SECONDS)
        .build()

    private fun buildBoundClient(network: Network): OkHttpClient {
        return OkHttpClient.Builder()
            .socketFactory(network.socketFactory)
            .dns(object : Dns {
                override fun lookup(hostname: String): List<InetAddress> {
                    return runCatching { network.getAllByName(hostname).toList() }
                        .getOrElse { InetAddress.getAllByName(hostname).toList() }
                }
            })
            .connectTimeout(6, TimeUnit.SECONDS)
            .readTimeout(15, TimeUnit.SECONDS)
            .build()
    }

    private fun updateStatus() {
        _status.value = DualLinkStatus(
            wifiAvailable = wifiNetwork != null,
            cellularAvailable = cellularNetwork != null
        )
    }
}
