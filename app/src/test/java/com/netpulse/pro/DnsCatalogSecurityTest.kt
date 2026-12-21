package com.netpulse.pro

import com.netpulse.pro.dns.DnsCatalog
import com.netpulse.pro.dns.DnsCategory
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class DnsCatalogSecurityTest {

    @Test
    fun defaults_areStrictlyGlobalAndEncrypted() {
        val defaults = DnsCatalog.builtInResolvers.filter { it.enabledByDefault }
        assertTrue(defaults.isNotEmpty())
        for (r in defaults) {
            assertEquals(DnsCategory.GLOBAL_ENCRYPTED, r.category)
            assertTrue("${r.name} must be encrypted", r.isEncrypted)
            assertTrue("${r.name} DoH URL must use https://", r.dohUrl!!.startsWith("https://"))
        }

        val regional = DnsCatalog.builtInResolvers.filter { it.category == DnsCategory.REGIONAL_GAMING }
        assertTrue(regional.none { it.enabledByDefault })
    }

    @Test
    fun customResolverValidation_rejectsCleartextHttpAndBadIp() {
        assertNull(DnsCatalog.buildCustomResolver("Bad", "999.1.1.1", "https://dns.example.com/dns-query"))
        assertNull(DnsCatalog.buildCustomResolver("Insecure", "1.1.1.1", "http://dns.example.com/dns-query"))
        assertNull(DnsCatalog.buildCustomResolver("", "1.1.1.1", null))

        val valid = DnsCatalog.buildCustomResolver("MyDoH", "1.1.1.1", "https://dns.example.com/dns-query")
        assertNotNull(valid)
        assertTrue(valid!!.isEncrypted)
        assertEquals(DnsCategory.CUSTOM, valid.category)

        val visibleDefault = DnsCatalog.visibleCatalog(emptyList(), includeRegional = false)
        assertFalse(visibleDefault.any { it.category == DnsCategory.REGIONAL_GAMING })
    }

    private fun assertEquals(expected: Any?, actual: Any?) {
        org.junit.Assert.assertEquals(expected, actual)
    }
}
