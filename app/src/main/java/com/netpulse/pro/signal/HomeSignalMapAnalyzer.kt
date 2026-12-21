package com.netpulse.pro.signal

import kotlin.math.roundToInt

data class RoomPreset(
    val id: String,
    val labelFa: String,
    val labelEn: String,
    val defaultX: Float,
    val defaultY: Float
)

data class HomeMapInsight(
    val sortedSpots: List<SignalSpot>,
    val bestSpot: SignalSpot?,
    val worstSpot: SignalSpot?,
    val spreadPercent: Int,
    val averageScore: Int,
    val verdictFa: String,
    val verdictEn: String
)

/**
 * Pure-Kotlin analyzer for the Home Signal Map ("نقشه آنتن خانه").
 * Computes strongest/weakest spots, spread, home average, and plain everyday
 * placement advice without exposing raw radio jargon.
 */
object HomeSignalMapAnalyzer {

    val roomPresets: List<RoomPreset> = listOf(
        RoomPreset("living_room", "پذیرایی", "Living Room", 0.50f, 0.42f),
        RoomPreset("window", "کنار پنجره", "Near Window", 0.80f, 0.22f),
        RoomPreset("bedroom", "اتاق خواب", "Bedroom", 0.22f, 0.26f),
        RoomPreset("kitchen", "آشپزخانه", "Kitchen", 0.22f, 0.68f),
        RoomPreset("balcony", "بالکن", "Balcony", 0.82f, 0.54f),
        RoomPreset("office", "اتاق کار", "Home Office", 0.52f, 0.18f),
        RoomPreset("hallway", "راهرو", "Hallway", 0.52f, 0.72f),
        RoomPreset("yard", "حیاط / پشت‌بام", "Yard / Roof", 0.80f, 0.82f)
    )

    private val fallbackSlots: List<Pair<Float, Float>> = listOf(
        0.50f to 0.42f,
        0.24f to 0.26f,
        0.78f to 0.26f,
        0.24f to 0.72f,
        0.78f to 0.72f,
        0.50f to 0.18f,
        0.50f to 0.80f,
        0.18f to 0.50f,
        0.82f to 0.50f
    )

    fun effectivePosition(spot: SignalSpot, index: Int): Pair<Float, Float> {
        val x = spot.mapX
        val y = spot.mapY
        return if (x != null && y != null && x.isFinite() && y.isFinite()) {
            x.coerceIn(0.10f, 0.90f) to y.coerceIn(0.12f, 0.88f)
        } else {
            fallbackSlots[index % fallbackSlots.size]
        }
    }

    fun analyze(spots: List<SignalSpot>, isWifi: Boolean): HomeMapInsight {
        val targetType = if (isWifi) "WIFI" else "CELLULAR"
        val sorted = spots
            .filter { it.type == targetType }
            .sortedByDescending { it.score }

        if (sorted.isEmpty()) {
            return HomeMapInsight(
                sortedSpots = emptyList(),
                bestSpot = null,
                worstSpot = null,
                spreadPercent = 0,
                averageScore = 0,
                verdictFa = if (isWifi) {
                    "هنوز هیچ نقطه وای‌فای ثبت نشده. در چند نقطه خانه بایستید و روی نقشه یا نام اتاق بزنید."
                } else {
                    "هنوز هیچ نقطه سیم‌کارت ثبت نشده. در چند جای خانه بایستید و کیفیت آنتن را ذخیره کنید."
                },
                verdictEn = if (isWifi) {
                    "No Wi-Fi spots saved yet. Walk around your home and tap the map or a room chip to save readings."
                } else {
                    "No mobile signal spots saved yet. Walk around your home and save a few spots to compare."
                }
            )
        }

        val best = sorted.first()
        val worst = sorted.last()
        val spread = (best.score - worst.score).coerceAtLeast(0)
        val avg = sorted.map { it.score }.average().roundToInt().coerceIn(0, 100)

        val (verdictFa, verdictEn) = if (sorted.size == 1) {
            Pair(
                "نقطه «${best.label}» با ${best.score}% ثبت شد. حداقل ۱ یا ۲ نقطه دیگر را هم ثبت کنید تا بهترین جای خانه مشخص شود.",
                "Saved \"${best.label}\" at ${best.score}%. Save 1–2 more spots to compare and find your best corner."
            )
        } else if (spread >= 20) {
            Pair(
                "بهترین جای خانه: «${best.label}» (${best.score}%) — $spread% قوی‌تر از «${worst.label}». برای تماس، بازی یا گذاشتن مودم اینجا بهترین انتخاب است.",
                "Best spot: \"${best.label}\" (${best.score}%) — $spread% stronger than \"${worst.label}\". Ideal for calls, downloads, or router placement."
            )
        } else if (best.score >= 70) {
            Pair(
                "آنتن در بیشتر نقاط خانه خوب و یکنواخت است؛ «${best.label}» (${best.score}%) کمی بهتر از بقیه است.",
                "Reception is fairly even and strong across your home; \"${best.label}\" (${best.score}%) leads slightly."
            )
        } else {
            Pair(
                "اختلاف نقاط کم است و بهترین نقطه «${best.label}» (${best.score}%) است. کنار پنجره یا بالکن را هم امتحان کنید.",
                "Spots are close together; \"${best.label}\" (${best.score}%) is best so far. Try checking near a window or balcony."
            )
        }

        return HomeMapInsight(
            sortedSpots = sorted,
            bestSpot = best,
            worstSpot = worst,
            spreadPercent = spread,
            averageScore = avg,
            verdictFa = verdictFa,
            verdictEn = verdictEn
        )
    }
}
