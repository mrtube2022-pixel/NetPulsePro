package com.netpulse.pro.signal

import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.provider.Settings

data class BrandRadioGuide(
    val brandLabel: String,
    val tipFa: String,
    val tipEn: String
)

object RadioModeHelper {

    fun detectBrandGuide(): BrandRadioGuide {
        val m = Build.MANUFACTURER.lowercase()
        return when {
            m.contains("samsung") -> BrandRadioGuide(
                brandLabel = "Samsung (${Build.MODEL})",
                tipFa = "در گوشی‌های سامسونگ، منوی RadioInfo معمولاً با *#*#4636#*#* باز نمی‌شود. از دکمه باز کردن منوی رسمی زیر استفاده کنید و روی «LTE only» یا «NR/LTE» فقط در صورت فعال بودن VoLTE قفل کنید.",
                tipEn = "Samsung One UI often hides *#*#4636#*#*. Use the official launcher button below and only select 'LTE only' or 'NR/LTE' if VoLTE is enabled."
            )
            m.contains("xiaomi") || m.contains("redmi") || m.contains("poco") -> BrandRadioGuide(
                brandLabel = "Xiaomi / Redmi / Poco (${Build.MODEL})",
                tipFa = "در شیائومی/پوکو می‌توانید مستقیم منوی Phone information را باز کنید یا در شماره‌گیر *#*#4636#*#* بزنید. برای برگشت، Preferred Network Type را روی حالت خودکار قرار دهید.",
                tipEn = "On MIUI/HyperOS, Phone Information usually opens directly via the button below or *#*#4636#*#*. Switch back to auto mode to restore calls if VoLTE is off."
            )
            m.contains("google") || m.contains("pixel") -> BrandRadioGuide(
                brandLabel = "Google Pixel (${Build.MODEL})",
                tipFa = "پیکسل به‌طور کامل از *#*#4636#*#* و منوی رسمی RadioInfo پشتیبانی می‌کند. پس از تغییر باند/نسل، چند ثانیه صبر کنید تا آنتن دوباره ثبت شود.",
                tipEn = "Google Pixel natively supports *#*#4636#*#* and RadioInfo. Wait a few seconds after changing mode for re-registration."
            )
            m.contains("huawei") || m.contains("honor") -> BrandRadioGuide(
                brandLabel = "Huawei / Honor (${Build.MODEL})",
                tipFa = "در هواوی/آنر دسترسی مستقیم به RadioInfo ممکن است محدود باشد. از تنظیمات شبکه موبایل (Preferred network mode) استفاده کنید.",
                tipEn = "Huawei/Honor may restrict hidden RadioInfo panels. Use the system Mobile Network settings panel opened as fallback."
            )
            m.contains("oneplus") || m.contains("oppo") || m.contains("realme") -> BrandRadioGuide(
                brandLabel = "OnePlus / Oppo / Realme (${Build.MODEL})",
                tipFa = "دکمه باز کردن منوی رسمی RadioInfo یا کد *#*#4636#*#* در اغلب نسخه‌های ColorOS/OxygenOS کار می‌کند.",
                tipEn = "Most OxygenOS/ColorOS builds allow launching RadioInfo directly or dialing *#*#4636#*#*."
            )
            else -> BrandRadioGuide(
                brandLabel = "${Build.MANUFACTURER} (${Build.MODEL})",
                tipFa = "از دکمه منوی رسمی اندروید برای انتخاب نسل پایدار 4G/5G استفاده کنید. هیچ تغییری دائمی نیست و با انتخاب حالت خودکار برمی‌گردد.",
                tipEn = "Use Android's official radio panel to pick a stable 4G/5G mode. Changes are fully reversible by choosing automatic mode."
            )
        }
    }

    /**
     * Safely launches Android's built-in RadioInfo panel if resolvable, falling back
     * cleanly to official Network Operator Settings. Never uses hidden/root APIs.
     */
    fun openOfficialRadioMenu(context: Context): Boolean {
        val candidates = listOf(
            ComponentName("com.android.phone", "com.android.phone.settings.RadioInfo"),
            ComponentName("com.android.settings", "com.android.settings.RadioInfo"),
            ComponentName("com.android.settings", "com.android.settings.TestingSettings")
        )
        val pm = context.packageManager
        for (cn in candidates) {
            val intent = Intent().apply {
                component = cn
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            val resolvable = pm.resolveActivity(intent, PackageManager.MATCH_DEFAULT_ONLY) != null
            if (resolvable) {
                val started = runCatching { context.startActivity(intent) }.isSuccess
                if (started) return true
            }
        }
        // Graceful fallback to official mobile network settings
        val fallback = Intent(Settings.ACTION_NETWORK_OPERATOR_SETTINGS).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        return runCatching { context.startActivity(fallback) }.isSuccess
    }

    /**
     * Opens the dialer pre-filled with *#*#4636#*#* (ACTION_DIAL only — never ACTION_CALL).
     */
    fun openTestingDialerCode(context: Context): Boolean {
        val encoded = Uri.encode("*#*#4636#*#*")
        val intent = Intent(Intent.ACTION_DIAL, Uri.parse("tel:$encoded")).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        return runCatching { context.startActivity(intent) }.isSuccess
    }

    fun openPrivateDnsSettings(context: Context): Boolean {
        val intent = Intent(Settings.ACTION_WIRELESS_SETTINGS).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        return runCatching { context.startActivity(intent) }.isSuccess
    }

    fun openUsageAccessSettings(context: Context): Boolean {
        val intent = Intent(Settings.ACTION_USAGE_ACCESS_SETTINGS).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        return runCatching { context.startActivity(intent) }.isSuccess
    }

    fun openAppDetailsSettings(context: Context, packageName: String): Boolean {
        val intent = Intent(
            Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
            Uri.parse("package:$packageName")
        ).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        return runCatching { context.startActivity(intent) }.isSuccess
    }
}
