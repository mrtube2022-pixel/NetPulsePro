package com.netpulse.pro.dns

object DnsCatalog {

    val builtInResolvers: List<DnsResolverProfile> = listOf(
        DnsResolverProfile(
            id = "cloudflare",
            name = "Cloudflare",
            ipv4 = "1.1.1.1",
            secondaryIpv4 = "1.0.0.1",
            dohUrl = "https://cloudflare-dns.com/dns-query",
            dotHostname = "1dot1dot1dot1.cloudflare-dns.com",
            category = DnsCategory.GLOBAL_ENCRYPTED,
            isEncrypted = true,
            enabledByDefault = true,
            descriptionFa = "سریع‌ترین DNS جهانی با رمزنگاری DoH/DoT و حریم خصوصی بالا",
            descriptionEn = "Ultra-fast global encrypted DoH/DoT resolver"
        ),
        DnsResolverProfile(
            id = "cloudflare_sec",
            name = "Cloudflare Security",
            ipv4 = "1.1.1.2",
            secondaryIpv4 = "1.0.0.2",
            dohUrl = "https://security.cloudflare-dns.com/dns-query",
            dotHostname = "security.cloudflare-dns.com",
            category = DnsCategory.GLOBAL_ENCRYPTED,
            isEncrypted = true,
            enabledByDefault = false,
            descriptionFa = "مسدودسازی بدافزارها و فیشینگ با همان سرعت کلودفلر",
            descriptionEn = "Cloudflare speed with malware & phishing protection"
        ),
        DnsResolverProfile(
            id = "google",
            name = "Google DNS",
            ipv4 = "8.8.8.8",
            secondaryIpv4 = "8.8.4.4",
            dohUrl = "https://dns.google/dns-query",
            dotHostname = "dns.google",
            category = DnsCategory.GLOBAL_ENCRYPTED,
            isEncrypted = true,
            enabledByDefault = true,
            descriptionFa = "پایداری بسیار بالا و پوشش جهانی CDNهای گوگل",
            descriptionEn = "Highly reliable global encrypted resolver"
        ),
        DnsResolverProfile(
            id = "quad9",
            name = "Quad9 Security",
            ipv4 = "9.9.9.9",
            secondaryIpv4 = "149.112.112.112",
            dohUrl = "https://dns.quad9.net/dns-query",
            dotHostname = "dns.quad9.net",
            category = DnsCategory.GLOBAL_ENCRYPTED,
            isEncrypted = true,
            enabledByDefault = true,
            descriptionFa = "امنیت سخت‌گیرانه ضدبدافزار با پشتیبانی کامل DoH/DoT",
            descriptionEn = "Security-focused non-profit encrypted resolver"
        ),
        DnsResolverProfile(
            id = "adguard",
            name = "AdGuard DNS",
            ipv4 = "94.140.14.14",
            secondaryIpv4 = "94.140.15.15",
            dohUrl = "https://dns.adguard-dns.com/dns-query",
            dotHostname = "dns.adguard-dns.com",
            category = DnsCategory.GLOBAL_ENCRYPTED,
            isEncrypted = true,
            enabledByDefault = false,
            descriptionFa = "حذف تبلیغات و ردیاب‌ها (صفحات را سبک‌تر و سریع‌تر باز می‌کند)",
            descriptionEn = "Blocks ads & trackers for lighter, faster browsing"
        ),
        DnsResolverProfile(
            id = "controld",
            name = "Control D",
            ipv4 = "76.76.2.0",
            secondaryIpv4 = "76.76.10.0",
            dohUrl = "https://freedns.controld.com/p0",
            dotHostname = "p0.freedns.controld.com",
            category = DnsCategory.GLOBAL_ENCRYPTED,
            isEncrypted = true,
            enabledByDefault = false,
            descriptionFa = "بدون فیلترینگ اضافه، رمزنگاری‌شده با مسیرهای سریع Anycast",
            descriptionEn = "Unfiltered encrypted Anycast DNS"
        ),
        DnsResolverProfile(
            id = "opendns",
            name = "Cisco OpenDNS",
            ipv4 = "208.67.222.222",
            secondaryIpv4 = "208.67.220.220",
            dohUrl = "https://doh.opendns.com/dns-query",
            dotHostname = "dns.opendns.com",
            category = DnsCategory.GLOBAL_ENCRYPTED,
            isEncrypted = true,
            enabledByDefault = false,
            descriptionFa = "سرور قدیمی و قابل اعتماد سیسکو با DoH",
            descriptionEn = "Trusted Cisco encrypted resolver"
        ),
        // Optional regional/gaming presets (OFF by default, transparently marked unencrypted UDP)
        DnsResolverProfile(
            id = "radar",
            name = "Radar Game",
            ipv4 = "10.202.10.10",
            secondaryIpv4 = "10.202.10.11",
            dohUrl = null,
            dotHostname = null,
            category = DnsCategory.REGIONAL_GAMING,
            isEncrypted = false,
            enabledByDefault = false,
            descriptionFa = "اختیاری (UDP بدون رمزنگاری): پروفایل منطقه‌ای/گیمینگ برای کاهش خطای تحریم بازی‌ها",
            descriptionEn = "Optional (unencrypted UDP): Regional gaming resolver"
        ),
        DnsResolverProfile(
            id = "electro",
            name = "Electro",
            ipv4 = "78.157.42.100",
            secondaryIpv4 = "78.157.42.101",
            dohUrl = null,
            dotHostname = null,
            category = DnsCategory.REGIONAL_GAMING,
            isEncrypted = false,
            enabledByDefault = false,
            descriptionFa = "اختیاری (UDP بدون رمزنگاری): پروفایل منطقه‌ای گیمینگ",
            descriptionEn = "Optional (unencrypted UDP): Regional gaming resolver"
        ),
        DnsResolverProfile(
            id = "shecan",
            name = "Shecan",
            ipv4 = "178.22.122.100",
            secondaryIpv4 = "185.51.200.2",
            dohUrl = "https://free.shecan.ir/dns-query",
            dotHostname = "free.shecan.ir",
            category = DnsCategory.REGIONAL_GAMING,
            isEncrypted = true,
            enabledByDefault = false,
            descriptionFa = "اختیاری (پروفایل منطقه‌ای): رفع خطاهای تحریم سرویس‌های برنامه‌نویسی/وب",
            descriptionEn = "Optional regional anti-sanction DoH resolver"
        ),
        DnsResolverProfile(
            id = "dns403",
            name = "403.online",
            ipv4 = "10.202.10.202",
            secondaryIpv4 = "10.202.10.102",
            dohUrl = null,
            dotHostname = null,
            category = DnsCategory.REGIONAL_GAMING,
            isEncrypted = false,
            enabledByDefault = false,
            descriptionFa = "اختیاری (UDP بدون رمزنگاری): پروفایل منطقه‌ای رفع خطای 403",
            descriptionEn = "Optional (unencrypted UDP): Regional 403 bypass resolver"
        )
    )

    private val ipv4Regex = Regex(
        "^((25[0-5]|2[0-4][0-9]|[01]?[0-9][0-9]?)\\.){3}(25[0-5]|2[0-4][0-9]|[01]?[0-9][0-9]?)$"
    )

    fun isValidIpv4(ip: String): Boolean = ipv4Regex.matches(ip.trim())

    fun isValidDohUrl(url: String): Boolean {
        val trimmed = url.trim()
        if (trimmed.isEmpty()) return true
        return trimmed.startsWith("https://", ignoreCase = true) &&
            trimmed.length > 10 &&
            !trimmed.contains(" ") &&
            trimmed.substringAfter("https://").contains(".")
    }

    fun buildCustomResolver(
        name: String,
        ipv4: String,
        dohUrl: String?
    ): DnsResolverProfile? {
        val cleanName = name.trim()
        val cleanIp = ipv4.trim()
        val cleanDoh = dohUrl?.trim()?.takeIf { it.isNotEmpty() }
        if (cleanName.isEmpty() || !isValidIpv4(cleanIp)) return null
        if (cleanDoh != null && !isValidDohUrl(cleanDoh)) return null

        val dotHost = cleanDoh?.let {
            it.substringAfter("https://").substringBefore("/").substringBefore(":")
        }
        return DnsResolverProfile(
            id = "custom_${cleanIp.replace('.', '_')}_${cleanName.hashCode().toUInt()}",
            name = cleanName,
            ipv4 = cleanIp,
            secondaryIpv4 = null,
            dohUrl = cleanDoh,
            dotHostname = dotHost,
            category = DnsCategory.CUSTOM,
            isEncrypted = cleanDoh != null,
            enabledByDefault = false,
            descriptionFa = if (cleanDoh != null) "سرور دلخواه رمزنگاری‌شده (DoH)" else "سرور دلخواه UDP (بدون رمزنگاری)",
            descriptionEn = if (cleanDoh != null) "Custom encrypted DoH resolver" else "Custom plain UDP resolver"
        )
    }

    fun visibleCatalog(
        customResolvers: List<DnsResolverProfile>,
        includeRegional: Boolean
    ): List<DnsResolverProfile> {
        val base = builtInResolvers.filter {
            it.category == DnsCategory.GLOBAL_ENCRYPTED ||
                (includeRegional && it.category == DnsCategory.REGIONAL_GAMING)
        }
        return base + customResolvers
    }
}
