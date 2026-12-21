package com.netpulse.pro.signal

import kotlinx.serialization.Serializable

data class BandInfo(
    val bandName: String,
    val frequencyMhz: Double,
    val duplexMode: String
)

enum class SignalRating { EXCELLENT, GOOD, FAIR, POOR, UNKNOWN }

data class CellularQualityAssessment(
    val score: Int,
    val rating: SignalRating,
    val estimatedModulation: String,
    val adviceFa: String,
    val adviceEn: String
)

@Serializable
data class SignalSpot(
    val id: String,
    val label: String,
    val timestampMs: Long,
    val type: String, // "CELLULAR" or "WIFI"
    val primaryDbm: Int,
    val secondaryMetric: Int? = null, // SINR for cellular, link speed Mbps for wifi
    val bandOrChannel: String,
    val score: Int,
    val mapX: Float? = null,
    val mapY: Float? = null
)

object RfLookupTables {

    private data class EarfcnRange(
        val band: String,
        val fDlLow: Double,
        val nOffsDl: Int,
        val nMaxDl: Int,
        val duplex: String
    )

    // 3GPP TS 36.101 LTE downlink EARFCN ranges (covers global + Iran carriers)
    private val lteBands = listOf(
        EarfcnRange("B1", 2110.0, 0, 599, "FDD"),
        EarfcnRange("B2", 1930.0, 600, 1199, "FDD"),
        EarfcnRange("B3", 1805.0, 1200, 1949, "FDD"),
        EarfcnRange("B5", 869.0, 2400, 2649, "FDD"),
        EarfcnRange("B7", 2620.0, 2750, 3449, "FDD"),
        EarfcnRange("B8", 925.0, 3450, 3799, "FDD"),
        EarfcnRange("B12", 729.0, 5010, 5179, "FDD"),
        EarfcnRange("B13", 746.0, 5180, 5279, "FDD"),
        EarfcnRange("B20", 791.0, 6150, 6449, "FDD"),
        EarfcnRange("B28", 758.0, 9210, 9659, "FDD"),
        EarfcnRange("B38", 2570.0, 37750, 38249, "TDD"),
        EarfcnRange("B40", 2300.0, 38650, 39649, "TDD"),
        EarfcnRange("B41", 2496.0, 39650, 41589, "TDD"),
        EarfcnRange("B42", 3400.0, 41590, 43589, "TDD"),
        EarfcnRange("B43", 3600.0, 43590, 45589, "TDD"),
        EarfcnRange("B66", 2110.0, 66436, 67335, "FDD"),
        EarfcnRange("B71", 617.0, 68586, 68935, "FDD")
    )

    private data class NrBandRange(
        val band: String,
        val minArfcn: Int,
        val maxArfcn: Int,
        val duplex: String
    )

    // 3GPP TS 38.101-1 NR-ARFCN ranges for common global 5G bands
    private val nrBands = listOf(
        NrBandRange("n1", 422000, 434000, "FDD"),
        NrBandRange("n3", 361000, 376000, "FDD"),
        NrBandRange("n5", 173800, 178800, "FDD"),
        NrBandRange("n7", 524000, 538000, "FDD"),
        NrBandRange("n8", 185000, 192000, "FDD"),
        NrBandRange("n20", 158200, 164200, "FDD"),
        NrBandRange("n28", 151600, 160600, "FDD"),
        NrBandRange("n38", 514000, 524000, "TDD"),
        NrBandRange("n40", 460000, 480000, "TDD"),
        NrBandRange("n41", 499200, 537999, "TDD"),
        NrBandRange("n77", 620000, 680000, "TDD"),
        NrBandRange("n78", 620000, 653333, "TDD"),
        NrBandRange("n79", 693334, 733333, "TDD")
    )

    fun lteEarfcnToBand(earfcn: Int): BandInfo? {
        if (earfcn < 0) return null
        val match = lteBands.firstOrNull { earfcn in it.nOffsDl..it.nMaxDl } ?: return null
        val freq = match.fDlLow + 0.1 * (earfcn - match.nOffsDl)
        return BandInfo(match.band, freq, match.duplex)
    }

    fun nrArfcnToFrequencyMhz(nrArfcn: Int): Double? {
        if (nrArfcn < 0 || nrArfcn > 3279165) return null
        return when {
            nrArfcn <= 599999 -> nrArfcn * 0.005 // ΔFGlobal = 5 kHz
            nrArfcn <= 2016666 -> 3000.0 + (nrArfcn - 600000) * 0.015 // ΔFGlobal = 15 kHz
            else -> 24250.08 + (nrArfcn - 2016667) * 0.060 // ΔFGlobal = 60 kHz
        }
    }

    fun nrArfcnToBand(nrArfcn: Int): BandInfo? {
        val freq = nrArfcnToFrequencyMhz(nrArfcn) ?: return null
        // Check n78 explicitly before n77 since n78 (3300–3800 MHz) is the most common subset
        val match = nrBands.firstOrNull { it.band == "n78" && nrArfcn in it.minArfcn..it.maxArfcn }
            ?: nrBands.firstOrNull { nrArfcn in it.minArfcn..it.maxArfcn }
            ?: return BandInfo("NR", freq, "TDD/FDD")
        return BandInfo(match.band, freq, match.duplex)
    }

    /**
     * Converts LTE Timing Advance (0..1282) to approximate distance in meters.
     * 1 TA step in LTE corresponds to ~78.12 meters (16 * Ts * c / 2).
     */
    fun timingAdvanceToMeters(ta: Int): Int? {
        if (ta < 0 || ta > 1282) return null
        return ta * 78
    }

    fun estimateModulation(sinrDb: Int?): String {
        if (sinrDb == null) return "N/A"
        return when {
            sinrDb >= 20 -> "256-QAM"
            sinrDb >= 13 -> "64-QAM"
            sinrDb >= 5 -> "16-QAM"
            else -> "QPSK"
        }
    }

    fun computeCellularScore(
        rsrp: Int?,
        sinr: Int?,
        rsrq: Int?
    ): CellularQualityAssessment {
        if (rsrp == null && sinr == null && rsrq == null) {
            return CellularQualityAssessment(
                score = 0,
                rating = SignalRating.UNKNOWN,
                estimatedModulation = "N/A",
                adviceFa = "داده رادیویی هنوز دریافت نشده است.",
                adviceEn = "No RF telemetry received yet."
            )
        }

        // Normalize RSRP: -120 dBm -> 0, -70 dBm -> 100
        val rsrpNorm = rsrp?.let { ((it + 120).toFloat() / 50f * 100f).coerceIn(0f, 100f) } ?: 50f
        // Normalize SINR: -5 dB -> 0, +25 dB -> 100
        val sinrNorm = sinr?.let { ((it + 5).toFloat() / 30f * 100f).coerceIn(0f, 100f) } ?: rsrpNorm
        // Normalize RSRQ: -20 dB -> 0, -3 dB -> 100
        val rsrqNorm = rsrq?.let { ((it + 20).toFloat() / 17f * 100f).coerceIn(0f, 100f) } ?: rsrpNorm

        val weighted = (rsrpNorm * 0.40f + sinrNorm * 0.40f + rsrqNorm * 0.20f).toInt().coerceIn(0, 100)
        val rating = when {
            weighted >= 80 -> SignalRating.EXCELLENT
            weighted >= 60 -> SignalRating.GOOD
            weighted >= 38 -> SignalRating.FAIR
            else -> SignalRating.POOR
        }

        val (adviceFa, adviceEn) = when {
            rsrp != null && rsrp >= -90 && sinr != null && sinr < 5 -> Pair(
                "قدرت سیگنال (RSRP) خوب است اما SINR پایین است — یعنی تداخل دکل‌های اطراف یا شلوغی باند زیاد است. تغییر مکان به سمت پنجره مخالف یا قفل روی باند خلوت‌تر کمک می‌کند.",
                "RSRP is strong but SINR is low — indicates interference or heavy band congestion. Try facing another window or locking to a cleaner band."
            )
            rsrp != null && rsrp < -108 -> Pair(
                "دریافت سیگنال ضعیف است (زیر -108 dBm). با سونار صوتی به پنجره یا طبقات بالاتر بروید تا آنتن مستقیم‌تری بگیرید.",
                "Weak signal (below -108 dBm). Use Audio Sonar to locate a window or elevated spot with clearer line-of-sight."
            )
            rsrq != null && rsrq <= -15 -> Pair(
                "شاخص RSRQ ضعیف است که معمولاً نشانه شلوغی شدید دکل فعلی در این ساعت است.",
                "Low RSRQ indicates heavy tower load right now."
            )
            weighted >= 75 -> Pair(
                "کیفیت رادیویی بسیار خوب است. اگر سرعت پایین است، مشکل احتمالاً از DNS، شلوغی سرور یا سقف اپراتور است.",
                "RF signal quality is strong. If speed feels slow, check DNS latency, bufferbloat, or carrier congestion."
            )
            else -> Pair(
                "کیفیت متوسط است. ثبت چند نقطه با رادار آنتن می‌تواند بهترین محل را نشان دهد.",
                "Moderate RF quality. Log a few spots in the Signal Radar to find your strongest corner."
            )
        }

        return CellularQualityAssessment(
            score = weighted,
            rating = rating,
            estimatedModulation = estimateModulation(sinr),
            adviceFa = adviceFa,
            adviceEn = adviceEn
        )
    }
}
