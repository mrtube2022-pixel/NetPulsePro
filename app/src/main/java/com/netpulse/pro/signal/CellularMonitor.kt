package com.netpulse.pro.signal

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import android.telephony.CellInfo
import android.telephony.CellInfoGsm
import android.telephony.CellInfoLte
import android.telephony.CellInfoNr
import android.telephony.CellInfoWcdma
import android.telephony.CellSignalStrengthLte
import android.telephony.CellSignalStrengthNr
import android.telephony.SignalStrength
import android.telephony.TelephonyCallback
import android.telephony.TelephonyManager
import androidx.core.content.ContextCompat
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.util.concurrent.Executors

data class NeighborCell(
    val tech: String,
    val band: String,
    val arfcn: Int?,
    val pci: Int?,
    val rsrpDbm: Int?,
    val rsrqDb: Int?
)

data class CellularSnapshot(
    val hasPermission: Boolean = false,
    val networkType: String = "N/A",
    val operatorName: String = "—",
    val rsrpDbm: Int? = null,
    val rsrqDb: Int? = null,
    val sinrDb: Int? = null,
    val cqi: Int? = null,
    val bandName: String = "—",
    val frequencyMhz: Double? = null,
    val arfcn: Int? = null,
    val bandwidthMhz: Double? = null,
    val pci: Int? = null,
    val cellId: Long? = null,
    val enbId: Int? = null,
    val timingAdvanceMeters: Int? = null,
    val is3gFallback: Boolean = false,
    val quality: CellularQualityAssessment = RfLookupTables.computeCellularScore(null, null, null),
    val neighbors: List<NeighborCell> = emptyList(),
    val rsrpHistory: List<Int> = emptyList(),
    val sinrHistory: List<Int> = emptyList(),
    val lastUpdatedMs: Long = 0L
)

class CellularMonitor(private val context: Context) {

    private val telephonyManager =
        context.getSystemService(Context.TELEPHONY_SERVICE) as TelephonyManager
    private val executor = Executors.newSingleThreadExecutor()

    private val _snapshot = MutableStateFlow(CellularSnapshot())
    val snapshot: StateFlow<CellularSnapshot> = _snapshot.asStateFlow()

    private var activeCallback: Any? = null
    private var lastRsrpFallback: Int? = null
    private var lastRsrqFallback: Int? = null
    private var lastSinrFallback: Int? = null

    fun hasRequiredPermissions(): Boolean {
        val hasFine = ContextCompat.checkSelfPermission(
            context, Manifest.permission.ACCESS_FINE_LOCATION
        ) == PackageManager.PERMISSION_GRANTED
        val hasPhone = ContextCompat.checkSelfPermission(
            context, Manifest.permission.READ_PHONE_STATE
        ) == PackageManager.PERMISSION_GRANTED
        return hasFine && hasPhone
    }

    fun start() {
        refresh()
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S && activeCallback == null) {
            try {
                val cb = object : TelephonyCallback(),
                    TelephonyCallback.CellInfoListener,
                    TelephonyCallback.SignalStrengthsListener {
                    override fun onCellInfoChanged(cellInfo: MutableList<CellInfo>) {
                        parseCellInfoList(cellInfo)
                    }

                    override fun onSignalStrengthsChanged(signalStrength: SignalStrength) {
                        extractSignalStrengthFallback(signalStrength)
                        refresh()
                    }
                }
                telephonyManager.registerTelephonyCallback(executor, cb)
                activeCallback = cb
            } catch (_: SecurityException) {
                // Gracefully degrade when permission is missing
            }
        }
    }

    fun stop() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            val cb = activeCallback as? TelephonyCallback
            if (cb != null) {
                runCatching { telephonyManager.unregisterTelephonyCallback(cb) }
                activeCallback = null
            }
        }
    }

    fun refresh() {
        val hasLoc = ContextCompat.checkSelfPermission(
            context, Manifest.permission.ACCESS_FINE_LOCATION
        ) == PackageManager.PERMISSION_GRANTED

        val hasPhone = ContextCompat.checkSelfPermission(
            context, Manifest.permission.READ_PHONE_STATE
        ) == PackageManager.PERMISSION_GRANTED

        val operator = runCatching {
            telephonyManager.networkOperatorName.takeIf { it.isNotBlank() } ?: "—"
        }.getOrDefault("—")

        val networkTypeName = if (hasPhone) resolveNetworkTypeName() else "N/A"
        val isLegacy = networkTypeName.startsWith("3G") || networkTypeName.startsWith("2G")

        if (!hasLoc) {
            _snapshot.value = _snapshot.value.copy(
                hasPermission = false,
                operatorName = operator,
                networkType = networkTypeName,
                is3gFallback = isLegacy,
                lastUpdatedMs = System.currentTimeMillis()
            )
            return
        }

        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                telephonyManager.requestCellInfoUpdate(
                    executor,
                    object : TelephonyManager.CellInfoCallback() {
                        override fun onCellInfo(cellInfo: MutableList<CellInfo>) {
                            parseCellInfoList(cellInfo)
                        }

                        override fun onError(errorCode: Int, detail: Throwable?) {
                            runCatching { parseCellInfoList(telephonyManager.allCellInfo ?: emptyList()) }
                        }
                    }
                )
            } else {
                parseCellInfoList(telephonyManager.allCellInfo ?: emptyList())
            }
        } catch (_: SecurityException) {
            _snapshot.value = _snapshot.value.copy(
                hasPermission = false,
                operatorName = operator,
                networkType = networkTypeName,
                is3gFallback = isLegacy
            )
        }
    }

    private fun extractSignalStrengthFallback(ss: SignalStrength) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            val nr = ss.cellSignalStrengths.filterIsInstance<CellSignalStrengthNr>().firstOrNull()
            if (nr != null) {
                lastRsrpFallback = nr.ssRsrp.validOrNull(-140..-44)
                lastRsrqFallback = nr.ssRsrq.validOrNull(-43..20)
                lastSinrFallback = nr.ssSinr.validOrNull(-23..40)
                return
            }
            val lte = ss.cellSignalStrengths.filterIsInstance<CellSignalStrengthLte>().firstOrNull()
            if (lte != null) {
                lastRsrpFallback = lte.rsrp.validOrNull(-140..-44)
                lastRsrqFallback = lte.rsrq.validOrNull(-20..-3)
                lastSinrFallback = lte.rssnr.validOrNull(-20..30)
            }
        }
    }

    private fun parseCellInfoList(list: List<CellInfo>) {
        val operator = runCatching {
            telephonyManager.networkOperatorName.takeIf { it.isNotBlank() } ?: "—"
        }.getOrDefault("—")

        val hasPhone = ContextCompat.checkSelfPermission(
            context, Manifest.permission.READ_PHONE_STATE
        ) == PackageManager.PERMISSION_GRANTED
        val networkTypeName = if (hasPhone) resolveNetworkTypeName() else "LTE"

        val registered = list.filter { it.isRegistered }
        val serving = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            registered.firstOrNull { it is CellInfoNr }
                ?: registered.firstOrNull { it is CellInfoLte }
                ?: registered.firstOrNull()
        } else {
            registered.firstOrNull { it is CellInfoLte } ?: registered.firstOrNull()
        }

        val neighbors = list.filter { !it.isRegistered }.mapNotNull { info ->
            parseNeighbor(info)
        }.sortedByDescending { it.rsrpDbm ?: -200 }.take(12)

        var rsrp: Int? = null
        var rsrq: Int? = null
        var sinr: Int? = null
        var cqi: Int? = null
        var bandName = "—"
        var freqMhz: Double? = null
        var arfcn: Int? = null
        var bwMhz: Double? = null
        var pci: Int? = null
        var cellId: Long? = null
        var enbId: Int? = null
        var taMeters: Int? = null
        var effectiveType = networkTypeName

        when {
            Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q && serving is CellInfoNr -> {
                val id = serving.cellIdentity as? android.telephony.CellIdentityNr
                val ss = serving.cellSignalStrength as? CellSignalStrengthNr
                rsrp = ss?.ssRsrp?.validOrNull(-140..-44) ?: lastRsrpFallback
                rsrq = ss?.ssRsrq?.validOrNull(-43..20) ?: lastRsrqFallback
                sinr = ss?.ssSinr?.validOrNull(-23..40) ?: lastSinrFallback
                val nrArfcn = id?.nrarfcn?.takeIf { it != CELL_UNAVAILABLE && it >= 0 }
                arfcn = nrArfcn
                nrArfcn?.let {
                    val info = RfLookupTables.nrArfcnToBand(it)
                    if (info != null) {
                        bandName = "${info.bandName} (${info.duplexMode})"
                        freqMhz = info.frequencyMhz
                    }
                }
                pci = id?.pci?.takeIf { it != CELL_UNAVAILABLE && it >= 0 }
                cellId = id?.nci?.takeIf { it != CELL_UNAVAILABLE_LONG && it >= 0 }
                if (!effectiveType.contains("5G")) effectiveType = "5G NR"
            }

            serving is CellInfoLte -> {
                val id = serving.cellIdentity
                val ss = serving.cellSignalStrength
                rsrp = ss.rsrp.validOrNull(-140..-44) ?: lastRsrpFallback
                rsrq = ss.rsrq.validOrNull(-20..-3) ?: lastRsrqFallback
                sinr = ss.rssnr.validOrNull(-20..30) ?: lastSinrFallback
                cqi = ss.cqi.takeIf { it != CELL_UNAVAILABLE && it in 0..15 }
                val earfcn = id.earfcn.takeIf { it != CELL_UNAVAILABLE && it >= 0 }
                arfcn = earfcn
                earfcn?.let {
                    val info = RfLookupTables.lteEarfcnToBand(it)
                    if (info != null) {
                        bandName = "${info.bandName} (${info.duplexMode})"
                        freqMhz = info.frequencyMhz
                    }
                }
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                    val bwKhz = id.bandwidth.takeIf { it != CELL_UNAVAILABLE && it > 0 }
                    if (bwKhz != null) bwMhz = bwKhz / 1000.0
                }
                pci = id.pci.takeIf { it != CELL_UNAVAILABLE && it >= 0 }
                val ci = id.ci.takeIf { it != CELL_UNAVAILABLE && it >= 0 }
                if (ci != null) {
                    cellId = ci.toLong()
                    enbId = ci / 256
                }
                taMeters = RfLookupTables.timingAdvanceToMeters(ss.timingAdvance)
                if (registered.any { Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q && it is CellInfoNr }) {
                    effectiveType = "5G NSA"
                } else if (neighbors.size >= 2 && effectiveType == "4G LTE") {
                    effectiveType = "4G LTE"
                }
            }

            serving is CellInfoWcdma -> {
                val dbm = serving.cellSignalStrength.dbm.validOrNull(-120..-40)
                rsrp = dbm
                bandName = "3G WCDMA"
                arfcn = serving.cellIdentity.uarfcn.takeIf { it != CELL_UNAVAILABLE && it >= 0 }
                cellId = serving.cellIdentity.cid.takeIf { it != CELL_UNAVAILABLE && it >= 0 }?.toLong()
                effectiveType = "3G HSPA"
            }

            serving is CellInfoGsm -> {
                rsrp = serving.cellSignalStrength.dbm.validOrNull(-120..-40)
                bandName = "2G GSM"
                arfcn = serving.cellIdentity.arfcn.takeIf { it != CELL_UNAVAILABLE && it >= 0 }
                effectiveType = "2G GSM"
            }

            else -> {
                rsrp = lastRsrpFallback
                rsrq = lastRsrqFallback
                sinr = lastSinrFallback
            }
        }

        val isLegacy = effectiveType.startsWith("3G") || effectiveType.startsWith("2G")
        val quality = RfLookupTables.computeCellularScore(rsrp, sinr, rsrq)
        val prev = _snapshot.value
        val newRsrpHist = if (rsrp != null) (prev.rsrpHistory + rsrp).takeLast(60) else prev.rsrpHistory
        val newSinrHist = if (sinr != null) (prev.sinrHistory + sinr).takeLast(60) else prev.sinrHistory

        _snapshot.value = CellularSnapshot(
            hasPermission = true,
            networkType = effectiveType,
            operatorName = operator,
            rsrpDbm = rsrp,
            rsrqDb = rsrq,
            sinrDb = sinr,
            cqi = cqi,
            bandName = bandName,
            frequencyMhz = freqMhz,
            arfcn = arfcn,
            bandwidthMhz = bwMhz,
            pci = pci,
            cellId = cellId,
            enbId = enbId,
            timingAdvanceMeters = taMeters,
            is3gFallback = isLegacy,
            quality = quality,
            neighbors = neighbors,
            rsrpHistory = newRsrpHist,
            sinrHistory = newSinrHist,
            lastUpdatedMs = System.currentTimeMillis()
        )
    }

    private fun parseNeighbor(info: CellInfo): NeighborCell? {
        return when {
            Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q && info is CellInfoNr -> {
                val id = info.cellIdentity as? android.telephony.CellIdentityNr
                val ss = info.cellSignalStrength as? CellSignalStrengthNr
                val arfcn = id?.nrarfcn?.takeIf { it != CELL_UNAVAILABLE && it >= 0 }
                NeighborCell(
                    tech = "5G",
                    band = arfcn?.let { RfLookupTables.nrArfcnToBand(it)?.bandName } ?: "NR",
                    arfcn = arfcn,
                    pci = id?.pci?.takeIf { it != CELL_UNAVAILABLE && it >= 0 },
                    rsrpDbm = ss?.ssRsrp?.validOrNull(-140..-44),
                    rsrqDb = ss?.ssRsrq?.validOrNull(-43..20)
                )
            }
            info is CellInfoLte -> {
                val arfcn = info.cellIdentity.earfcn.takeIf { it != CELL_UNAVAILABLE && it >= 0 }
                NeighborCell(
                    tech = "4G",
                    band = arfcn?.let { RfLookupTables.lteEarfcnToBand(it)?.bandName } ?: "LTE",
                    arfcn = arfcn,
                    pci = info.cellIdentity.pci.takeIf { it != CELL_UNAVAILABLE && it >= 0 },
                    rsrpDbm = info.cellSignalStrength.rsrp.validOrNull(-140..-44),
                    rsrqDb = info.cellSignalStrength.rsrq.validOrNull(-20..-3)
                )
            }
            else -> null
        }
    }

    private fun resolveNetworkTypeName(): String {
        val raw = try {
            telephonyManager.dataNetworkType
        } catch (_: SecurityException) {
            TelephonyManager.NETWORK_TYPE_UNKNOWN
        }
        return when (raw) {
            TelephonyManager.NETWORK_TYPE_NR -> "5G SA/NSA"
            TelephonyManager.NETWORK_TYPE_LTE -> "4G LTE"
            19 -> "4G+ CA" // NETWORK_TYPE_LTE_CA
            TelephonyManager.NETWORK_TYPE_HSPAP,
            TelephonyManager.NETWORK_TYPE_HSPA,
            TelephonyManager.NETWORK_TYPE_HSDPA,
            TelephonyManager.NETWORK_TYPE_HSUPA,
            TelephonyManager.NETWORK_TYPE_UMTS -> "3G HSPA"
            TelephonyManager.NETWORK_TYPE_EDGE,
            TelephonyManager.NETWORK_TYPE_GPRS,
            TelephonyManager.NETWORK_TYPE_GSM -> "2G EDGE/GSM"
            else -> "Mobile"
        }
    }

    private fun Int.validOrNull(range: IntRange): Int? =
        if (this != CELL_UNAVAILABLE && this in range) this else null

    companion object {
        private const val CELL_UNAVAILABLE = Int.MAX_VALUE
        private const val CELL_UNAVAILABLE_LONG = Long.MAX_VALUE
    }
}
