package com.netpulse.pro.diagnostics

data class BufferbloatResult(
    val grade: String,
    val addedLatencyMs: Double,
    val adviceFa: String,
    val adviceEn: String
)

object BufferbloatGrader {
    fun grade(
        idlePingMs: Double,
        loadedDownloadPingMs: Double,
        loadedUploadPingMs: Double
    ): BufferbloatResult {
        val peakLoaded = maxOf(loadedDownloadPingMs, loadedUploadPingMs)
        val delta = (peakLoaded - idlePingMs).coerceAtLeast(0.0)
        return when {
            delta < 5.0 -> BufferbloatResult(
                grade = "A+",
                addedLatencyMs = delta,
                adviceFa = "پاسخ‌گویی عالی تحت فشار؛ هیچ بافربلاتی وجود ندارد.",
                adviceEn = "Outstanding responsiveness under load; virtually zero bufferbloat."
            )
            delta < 30.0 -> BufferbloatResult(
                grade = "A",
                addedLatencyMs = delta,
                adviceFa = "خیلی خوب — مناسب بازی آنلاین و تماس تصویری بدون لگ.",
                adviceEn = "Great for online gaming and video calls with minimal bloat."
            )
            delta < 60.0 -> BufferbloatResult(
                grade = "B",
                addedLatencyMs = delta,
                adviceFa = "قابل قبول — ممکن است در دانلود هم‌زمان کمی نوسان پینگ ببینید.",
                adviceEn = "Good, though heavy parallel downloads may add slight latency."
            )
            delta < 200.0 -> BufferbloatResult(
                grade = "C",
                addedLatencyMs = delta,
                adviceFa = "بافربلات متوسط — محدود کردن اپ‌های پرمصرف پس‌زمینه و بهینه‌سازی کانال وای‌فای کمک می‌کند.",
                adviceEn = "Moderate bufferbloat — curb background hogs and optimize Wi-Fi channel."
            )
            delta < 400.0 -> BufferbloatResult(
                grade = "D",
                addedLatencyMs = delta,
                adviceFa = "بافربلات زیاد — هنگام دانلود یا آپلود، پینگ به‌شدت بالا می‌رود.",
                adviceEn = "Heavy bufferbloat — latency spikes sharply during transfers."
            )
            else -> BufferbloatResult(
                grade = "F",
                addedLatencyMs = delta,
                adviceFa = "بافربلات شدید — روی روتر خانگی فعال‌سازی SQM/CAKE و روی گوشی قطع اپ‌های پرمصرف پس‌زمینه پیشنهاد می‌شود.",
                adviceEn = "Severe bufferbloat — consider SQM/CAKE on your router and stop background uploads."
            )
        }
    }
}
