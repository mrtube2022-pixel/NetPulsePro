package com.netpulse.pro.ui

import java.util.Locale
import kotlin.math.abs

/**
 * Translates raw RF, latency, and throughput metrics into warm, zero-jargon
 * everyday sentences for Simple Mode (never exposing acronyms like RSRP, SINR,
 * RSRQ, PCI, eNB, CQI, MTU, Bufferbloat, dBm, or DoH).
 */
object SimpleVerdictFormatter {

    fun signalLabel(score: Int, isFa: Boolean): String = when {
        score <= 0 -> if (isFa) "در حال بررسی" else "Checking"
        score >= 80 -> if (isFa) "عالی" else "Excellent"
        score >= 58 -> if (isFa) "خوب" else "Good"
        score >= 36 -> if (isFa) "متوسط" else "Fair"
        else -> if (isFa) "ضعیف" else "Weak"
    }

    fun signalCoachingTip(
        score: Int,
        is3gFallback: Boolean,
        isWifi: Boolean,
        shouldUpgrade5g: Boolean,
        bestWifiChannel: Int?,
        isFa: Boolean
    ): String = when {
        !isWifi && is3gFallback -> if (isFa) {
            "گوشی روی شبکه قدیمی‌تر افتاده است. با دکمه قفل 4G/5G زیر می‌توانید اتصال را پایدارتر کنید."
        } else {
            "Your phone dropped to an older slower network. Use the 4G/5G lock button below to stay on a faster one."
        }
        isWifi && shouldUpgrade5g -> if (isFa) {
            "شبکه وای‌فای ۵ گیگاهرتز سریع‌تر در دسترس است؛ اگر به آن وصل شوید سرعت و پایداری خیلی بهتر می‌شود."
        } else {
            "A faster 5 GHz version of your Wi-Fi is nearby. Switching to it gives smoother, faster speed."
        }
        isWifi && score in 1..54 && bestWifiChannel != null -> if (isFa) {
            "آنتن وای‌فای شلوغ یا ضعیف است. نزدیک‌تر شدن به مودم یا تنظیم مودم روی کانال $bestWifiChannel کمک می‌کند."
        } else {
            "Wi-Fi reception is busy or weak. Move closer to the router or set it to channel $bestWifiChannel."
        }
        score <= 0 -> if (isFa) {
            "کمی صبر کنید تا کیفیت آنتن بررسی شود (یا دسترسی‌های لازم را تأیید کنید)."
        } else {
            "Waiting for signal reading (make sure permissions are allowed)."
        }
        score >= 80 -> if (isFa) {
            "آنتن این نقطه عالی است! اگر هنوز سرعت کُند است، دکمه تقویت وب یا تست سرعت را امتحان کنید."
        } else {
            "Reception here is excellent! If pages still feel slow, try Web Boost or run a speed check."
        }
        score >= 58 -> if (isFa) {
            "وضعیت آنتن خوب است. برای اطمینان می‌توانید یکی دو نقطه دیگر اتاق را هم مقایسه کنید."
        } else {
            "Reception is good. You can still compare a couple more spots around the room."
        }
        score >= 36 -> if (isFa) {
            "آنتن متوسط است. بوق راهنما را روشن کنید و آرام به سمت پنجره یا فضای بازتر حرکت کنید."
        } else {
            "Reception is fair. Turn on the audio guide and walk slowly toward a window or open area."
        }
        else -> if (isFa) {
            "آنتن این نقطه ضعیف است. با بوق راهنما جای بهتری در خانه یا محل کار پیدا کنید."
        } else {
            "Reception here is weak. Use the audio guide to locate a stronger spot nearby."
        }
    }

    fun speedVerdict(
        downloadMbps: Double,
        idlePingMs: Double,
        bufferbloatGrade: String?,
        isFa: Boolean
    ): String {
        val heavyLag = bufferbloatGrade in listOf("D", "F")
        return when {
            downloadMbps <= 0.0 -> if (isFa) {
                "برای دیدن وضعیت واقعی اینترنت، یکی از تست‌های زیر را بزنید."
            } else {
                "Tap a button below to check your real internet speed."
            }
            downloadMbps >= 25.0 && idlePingMs <= 70.0 && !heavyLag -> if (isFa) {
                "عالی برای فیلم با کیفیت بالا، تماس تصویری و بازی آنلاین بدون لگ."
            } else {
                "Great for HD streaming, video calls, and smooth online gaming."
            }
            downloadMbps >= 10.0 && !heavyLag -> if (isFa) {
                "خوب برای فیلم، شبکه‌های اجتماعی و وب‌گردی؛ برای دانلودهای خیلی سنگین کمی صبر لازم است."
            } else {
                "Good for video streaming, social apps, and browsing."
            }
            heavyLag -> if (isFa) {
                "سرعت مناسب است ولی موقع دانلود هم‌زمان کمی لگ می‌گیرد؛ بستن برنامه‌های پس‌زمینه کمک می‌کند."
            } else {
                "Speed is decent, though heavy downloads add lag. Closing background apps can help."
            }
            else -> if (isFa) {
                "الان اینترنت نسبتاً کُند است؛ نقطه دیگری با آنتن قوی‌تر یا ترکیب هم‌زمان وای‌فای و سیم‌کارت را امتحان کنید."
            } else {
                "Speed is relatively slow right now. Try a stronger spot or combine Wi-Fi + SIM for downloads."
            }
        }
    }

    fun formatBeforeAfterSentence(
        downloadPct: Double,
        pingDiffMs: Double,
        isFa: Boolean
    ): String {
        val dlAbs = String.format(Locale.US, "%.0f", abs(downloadPct))
        val pingAbs = String.format(Locale.US, "%.0f", abs(pingDiffMs))
        return when {
            downloadPct > 2.0 && pingDiffMs < -2.0 -> if (isFa) {
                "عالی! سرعت دانلود $dlAbs٪ بیشتر و زمان پاسخ $pingAbs میلی‌ثانیه سریع‌تر شده است."
            } else {
                "Nice! Download is $dlAbs% faster and response time improved by $pingAbs ms."
            }
            downloadPct > 2.0 -> if (isFa) {
                "سرعت دانلود نسبت به تست قبل $dlAbs٪ بیشتر شده است."
            } else {
                "Download speed improved by $dlAbs% compared to Before."
            }
            pingDiffMs < -2.0 -> if (isFa) {
                "سرعت باز شدن سایت‌ها بهتر شد (زمان پاسخ $pingAbs میلی‌ثانیه کمتر)."
            } else {
                "Connection feels snappier (response time dropped by $pingAbs ms)."
            }
            downloadPct < -5.0 -> if (isFa) {
                "نسبت به تست قبل $dlAbs٪ افت داشتید — شاید آن نقطه آنتن ضعیف‌تری دارد یا شبکه شلوغ‌تر شده است."
            } else {
                "Download is $dlAbs% lower than before — this spot may have weaker reception or busier traffic."
            }
            else -> if (isFa) {
                "تفاوت محسوسی بین تست قبل و بعد ثبت نشد (شرایط شبکه تقریباً یکسان است)."
            } else {
                "Speed is about the same as your Before test."
            }
        }
    }
}
