package com.netpulse.pro.monitor

import com.netpulse.pro.diagnostics.BenchmarkRecord
import com.netpulse.pro.signal.CellularSnapshot
import com.netpulse.pro.signal.WifiSnapshot
import java.util.Locale

enum class AuditSeverity { HIGH, MEDIUM, INFO }
enum class AuditTargetTab { SIGNAL_CELLULAR, SIGNAL_WIFI, SMART_DNS, SPEED_TEST, TURBO_LINK }

data class AuditRecommendation(
    val id: String,
    val severity: AuditSeverity,
    val titleFa: String,
    val titleEn: String,
    val detailFa: String,
    val detailEn: String,
    val actionTab: AuditTargetTab
)

object SmartNetworkAuditor {

    fun audit(
        cellular: CellularSnapshot,
        wifi: WifiSnapshot,
        smartDnsActive: Boolean,
        latestBenchmark: BenchmarkRecord?,
        txMbps: Double
    ): List<AuditRecommendation> {
        val items = mutableListOf<AuditRecommendation>()

        if (cellular.is3gFallback) {
            items.add(
                AuditRecommendation(
                    id = "3g_fallback",
                    severity = AuditSeverity.HIGH,
                    titleFa = "گوشی روی شبکه قدیمی 3G/2G افتاده است",
                    titleEn = "Phone fell back to 3G/2G",
                    detailFa = "منوی رسمی قفل 4G/5G را بررسی کنید تا سرعت و پینگ به حالت پایدار برگردد.",
                    detailEn = "Review the official 4G/5G mode menu to restore stable speed and latency.",
                    actionTab = AuditTargetTab.SIGNAL_CELLULAR
                )
            )
        }

        if (cellular.rsrpDbm != null && cellular.rsrpDbm >= -92 && cellular.sinrDb != null && cellular.sinrDb < 5) {
            items.add(
                AuditRecommendation(
                    id = "low_sinr",
                    severity = AuditSeverity.HIGH,
                    titleFa = "تداخل بالای دکل (SINR پایین رغم RSRP خوب)",
                    titleEn = "High RF interference (Low SINR)",
                    detailFa = "با سونار صوتی به سمت پنجره یا نقطه بدون دید به دکل مزاحم جابه‌جا شوید.",
                    detailEn = "Use Audio Sonar to locate a cleaner spot with better SINR.",
                    actionTab = AuditTargetTab.SIGNAL_CELLULAR
                )
            )
        } else if (cellular.rsrpDbm != null && cellular.rsrpDbm < -108) {
            items.add(
                AuditRecommendation(
                    id = "weak_rsrp",
                    severity = AuditSeverity.HIGH,
                    titleFa = "قدرت سیگنال سیم‌کارت ضعیف است (${cellular.rsrpDbm} dBm)",
                    titleEn = "Weak cellular signal (${cellular.rsrpDbm} dBm)",
                    detailFa = "چند نقطه خانه را در رادار آنتن ثبت کنید تا بهترین نقطه را پیدا کنید.",
                    detailEn = "Log multiple room spots in Signal Radar to find the best reception.",
                    actionTab = AuditTargetTab.SIGNAL_CELLULAR
                )
            )
        }

        if (wifi.isConnected && wifi.analysis.shouldUpgradeTo5Ghz) {
            items.add(
                AuditRecommendation(
                    id = "wifi_5g",
                    severity = AuditSeverity.HIGH,
                    titleFa = "شبکه 5GHz وای‌فای شما در دسترس است",
                    titleEn = "5 GHz Wi-Fi network available",
                    detailFa = "الان روی 2.4GHz شلوغ هستید. اتصال به 5GHz سرعت را چند برابر پایدارتر می‌کند.",
                    detailEn = "Currently on 2.4 GHz. Switching to 5 GHz cuts congestion dramatically.",
                    actionTab = AuditTargetTab.SIGNAL_WIFI
                )
            )
        }

        if (wifi.isConnected && wifi.channel > 0) {
            val congList = if (wifi.frequencyMhz != null && wifi.frequencyMhz < 3000) {
                wifi.analysis.congestion24Ghz
            } else wifi.analysis.congestion5Ghz
            val curCong = congList.firstOrNull { it.channel == wifi.channel }?.congestionScore ?: 0
            if (curCong >= 55) {
                val recCh = if (wifi.frequencyMhz != null && wifi.frequencyMhz < 3000) {
                    wifi.analysis.best24GhzChannel
                } else wifi.analysis.best5GhzChannel ?: wifi.channel
                items.add(
                    AuditRecommendation(
                        id = "wifi_congestion",
                        severity = AuditSeverity.MEDIUM,
                        titleFa = "کانال وای‌فای فعلی (${wifi.channel}) شلوغ است",
                        titleEn = "Current Wi-Fi channel (${wifi.channel}) is congested",
                        detailFa = "کانال پیشنهادی خلوت‌تر برای تنظیم روی مودم: کانال $recCh",
                        detailEn = "Cleaner recommended channel for your router: Channel $recCh",
                        actionTab = AuditTargetTab.SIGNAL_WIFI
                    )
                )
            }
        }

        if (!smartDnsActive) {
            items.add(
                AuditRecommendation(
                    id = "smart_dns_off",
                    severity = AuditSeverity.INFO,
                    titleFa = "SmartDNS محلی خاموش است",
                    titleEn = "Local SmartDNS is inactive",
                    detailFa = "برای کش محلی DNS و انتخاب سریع‌ترین IP بدون ترافیک کامل VPN، SmartDNS یا Private DNS نیتیو را فعال کنید.",
                    detailEn = "Enable DNS-only SmartDNS or Native Private DNS for faster lookups and edge IP selection.",
                    actionTab = AuditTargetTab.SMART_DNS
                )
            )
        }

        if (latestBenchmark != null && latestBenchmark.bufferbloatGrade in listOf("D", "F")) {
            items.add(
                AuditRecommendation(
                    id = "bufferbloat",
                    severity = AuditSeverity.HIGH,
                    titleFa = "بافربلات شدید (نمره ${latestBenchmark.bufferbloatGrade}) شناسایی شد",
                    titleEn = "Severe Bufferbloat (Grade ${latestBenchmark.bufferbloatGrade})",
                    detailFa = "اپ‌های پرمصرف پس‌زمینه را بررسی و در صورت امکان SQM/CAKE را روی مودم فعال کنید.",
                    detailEn = "Check background bandwidth hogs and enable SQM/CAKE on your router if available.",
                    actionTab = AuditTargetTab.SPEED_TEST
                )
            )
        }

        if (txMbps >= 2.0) {
            items.add(
                AuditRecommendation(
                    id = "bg_upload",
                    severity = AuditSeverity.MEDIUM,
                    titleFa = "آپلود بالای لحظه‌ای در جریان است (${String.format(Locale.US, "%.1f", txMbps)} Mbps)",
                    titleEn = "High ongoing upload (${String.format(Locale.US, "%.1f", txMbps)} Mbps)",
                    detailFa = "آپلود پس‌زمینه می‌تواند پینگ و دانلود را مختل کند. لیست اپ‌های پرمصرف را بررسی کنید.",
                    detailEn = "Background uploads can spike ping and choke downloads. Check top apps.",
                    actionTab = AuditTargetTab.SPEED_TEST
                )
            )
        }

        return items.sortedBy {
            when (it.severity) {
                AuditSeverity.HIGH -> 0
                AuditSeverity.MEDIUM -> 1
                AuditSeverity.INFO -> 2
            }
        }
    }
}
