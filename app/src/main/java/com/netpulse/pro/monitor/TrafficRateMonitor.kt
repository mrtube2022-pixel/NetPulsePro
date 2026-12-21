package com.netpulse.pro.monitor

import android.net.TrafficStats
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

data class TrafficRateSnapshot(
    val rxMbps: Double = 0.0,
    val txMbps: Double = 0.0,
    val rxHistory: List<Float> = emptyList(),
    val txHistory: List<Float> = emptyList()
)

class TrafficRateMonitor {
    private var prevRxBytes: Long = TrafficStats.getTotalRxBytes()
    private var prevTxBytes: Long = TrafficStats.getTotalTxBytes()
    private var prevTimeMs: Long = System.currentTimeMillis()

    private val _snapshot = MutableStateFlow(TrafficRateSnapshot())
    val snapshot: StateFlow<TrafficRateSnapshot> = _snapshot.asStateFlow()

    fun sample() {
        val nowMs = System.currentTimeMillis()
        val rx = TrafficStats.getTotalRxBytes()
        val tx = TrafficStats.getTotalTxBytes()
        val elapsedSec = ((nowMs - prevTimeMs) / 1000.0).coerceAtLeast(0.25)

        val deltaRx = if (rx >= prevRxBytes && prevRxBytes >= 0) rx - prevRxBytes else 0L
        val deltaTx = if (tx >= prevTxBytes && prevTxBytes >= 0) tx - prevTxBytes else 0L

        val rxMbps = (deltaRx * 8.0) / (elapsedSec * 1_000_000.0)
        val txMbps = (deltaTx * 8.0) / (elapsedSec * 1_000_000.0)

        prevRxBytes = rx
        prevTxBytes = tx
        prevTimeMs = nowMs

        val prev = _snapshot.value
        _snapshot.value = TrafficRateSnapshot(
            rxMbps = rxMbps,
            txMbps = txMbps,
            rxHistory = (prev.rxHistory + rxMbps.toFloat()).takeLast(40),
            txHistory = (prev.txHistory + txMbps.toFloat()).takeLast(40)
        )
    }
}
