package com.netpulse.pro.dns

/**
 * Fast, pure-Kotlin classifier identifying domestic Iranian domains, banks,
 * local network hosts, and captive-portal probes that must be resolved directly
 * through the ISP/system DNS so domestic internet never breaks or routes poorly.
 */
object DomesticDomainClassifier {

    private val domesticExactRoots: Set<String> = hashSetOf(
        // Major domestic shopping, media & everyday services on non-.ir TLDs
        "digikala.com",
        "digistyle.com",
        "digikala.ir",
        "fidibo.com",
        "aparat.com",
        "filimo.com",
        "telewebion.com",
        "torob.com",
        "basalam.com",
        "snapp.cab",
        "snapp.market",
        "snapp.doctor",
        "snapp.express",
        "tapsi.cab",
        "eitaa.com",
        "soroush.app",
        "gap.im",
        "igap.net",
        "bale.ai",
        "mellatbank.com",
        "zarinpal.com",
        "varzesh3.com",
        "digiato.com",
        "tarafdari.com",
        "neshan.org",
        "arvancloud.com",
        "abrnoc.com",
        "parspack.com",
        "sotoon.ir",
        "divarcdn.com",
        "dkstatics-public.digikala.com",
        "sheypoor.com",
        "yjc.news",
        "asriran.com",
        "tabnak.ir",
        "isna.ir",
        "irna.ir",
        "farsnews.ir",
        "tasnimnews.com",
        "mehrnews.com",
        "mci.ir",
        "irancell.ir",
        "rightel.ir",
        "shatel.ir",
        "tci.ir",
        "mobinnet.ir",
        "asiatech.ir",
        "mokhaberat.ir",
        "parto.co",
        // Captive portal & OS connectivity checks (keep native for accurate Wi-Fi login)
        "captive.apple.com",
        "connectivitycheck.gstatic.com",
        "connectivitycheck.android.com",
        "clients3.google.com",
        "msftconnecttest.com",
        "msftncsi.com"
    )

    private val domesticTlds: Set<String> = hashSetOf(
        "ir",
        "xn--mgba3a4f16a", // .ایران IDN TLD
        "local",
        "lan",
        "home",
        "internal",
        "arpa"
    )

    fun isDomesticOrLocal(rawDomain: String): Boolean {
        val domain = rawDomain.trim().trimEnd('.').lowercase()
        if (domain.isEmpty()) return false

        // 1. Check TLD suffix (.ir, .ایران, .local, .lan, .home, .internal, .arpa)
        if (domain in domesticTlds) return true
        val tld = domain.substringAfterLast('.', "")
        if (tld.isNotEmpty() && tld in domesticTlds) {
            return true
        }

        // 2. Check exact match or subdomain match against known domestic roots
        if (domain in domesticExactRoots) return true
        var dotIdx = domain.indexOf('.')
        while (dotIdx != -1) {
            val parent = domain.substring(dotIdx + 1)
            if (parent in domesticExactRoots) return true
            dotIdx = domain.indexOf('.', dotIdx + 1)
        }

        return false
    }
}
