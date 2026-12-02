package com.example

import com.example.core.CountryPhoneMatcher
import com.example.data.model.NumberRequestData
import com.example.network.InAppProxyManager
import com.example.network.ProxyEndpoint
import com.example.network.ProxyParser
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test

class CountryProxyMatchingTest {

    @Test
    fun resolveCountryHandlesIntlAndNanpDisambiguationWithoutFalseUsFallback() {
        val libya = CountryPhoneMatcher.resolveCountry(
            NumberRequestData(
                nationalNumber = "91234567",
                fullNumber = "+21891234567",
                noPlusNumber = "21891234567",
                country = "Libya"
            )
        )
        assertEquals("LY", libya?.code)

        val canada = CountryPhoneMatcher.resolveCountry(
            NumberRequestData(
                nationalNumber = "4165550199",
                fullNumber = "+14165550199",
                noPlusNumber = "14165550199",
                country = "Canada"
            )
        )
        assertEquals("CA", canada?.code)

        val kazakhstan = CountryPhoneMatcher.resolveCountry(
            NumberRequestData(
                nationalNumber = "7011234567",
                fullNumber = "+77011234567",
                noPlusNumber = "77011234567",
                country = "Kazakhstan"
            )
        )
        assertEquals("KZ", kazakhstan?.code)

        val indonesiaCarrier = CountryPhoneMatcher.resolveCountry(
            NumberRequestData(
                nationalNumber = "8123456789",
                fullNumber = "+628123456789",
                noPlusNumber = "628123456789",
                country = "Indonesia Telkomsel"
            )
        )
        assertEquals("ID", indonesiaCarrier?.code)

        // Unknown dial code must not silently fall back to US
        assertNull(CountryPhoneMatcher.countryFromPhone("+9991234567"))
    }

    @Test
    fun proxySelectionMatchesCountryPoolAndRewritesDynamicGatewaysOnly() {
        val pool = ProxyParser.parsePool(
            """
            US|1.1.1.1:8000:user_id_1:pass1
            ID|2.2.2.2:8000:user_my_2:pass2
            BD|3.3.3.3:8000:user_bd_3:pass3
            """.trimIndent()
        )
        assertEquals(3, pool.size)

        val pickedId = InAppProxyManager.pickEndpointForBrowser(
            ipSlotIndex = 0,
            browserKey = "m1_id_t1",
            sessionSeed = 101,
            primary = ProxyEndpoint(),
            pool = pool,
            targetCountry = "ID"
        )
        assertNotNull(pickedId)
        assertEquals("2.2.2.2", pickedId?.host)
        assertEquals("ID", pickedId?.countryTag)

        val pickedBd = InAppProxyManager.pickEndpointForBrowser(
            ipSlotIndex = 0,
            browserKey = "m1_bd_t1",
            sessionSeed = 102,
            primary = ProxyEndpoint(),
            pool = pool,
            targetCountry = "BD"
        )
        assertNotNull(pickedBd)
        assertEquals("3.3.3.3", pickedBd?.host)
        assertEquals("BD", pickedBd?.countryTag)

        // Static non-templated pool fallback must keep its own countryTag rather than faking target country
        val fallbackLy = InAppProxyManager.pickEndpointForBrowser(
            ipSlotIndex = 0,
            browserKey = "m1_ly_t1",
            sessionSeed = 103,
            primary = ProxyEndpoint(),
            pool = pool,
            targetCountry = "LY"
        )
        assertEquals("US", fallbackLy?.countryTag)

        // Dynamic rotating gateway rewrites country param to match final number's country
        val rotatingGateway = ProxyParser.parseLine("geo.iproyal.com:12321:user:pass_country-us_session-abc")!!
        val rewrittenLy = InAppProxyManager.pickEndpointForBrowser(
            ipSlotIndex = 0,
            browserKey = "m1_ly_t2",
            sessionSeed = 104,
            primary = rotatingGateway,
            pool = listOf(rotatingGateway),
            targetCountry = "LY"
        )
        assertEquals("LY", rewrittenLy?.countryTag)
        assertEquals(true, rewrittenLy?.password?.contains("country-ly"))

        val webshareGateway = ProxyParser.parseLine("p.webshare.io:80:myacct-US-rotate:secret")!!
        val rewrittenBd = InAppProxyManager.pickEndpointForBrowser(
            ipSlotIndex = 0,
            browserKey = "m1_bd_t2",
            sessionSeed = 105,
            primary = webshareGateway,
            pool = listOf(webshareGateway),
            targetCountry = "BD"
        )
        assertEquals("BD", rewrittenBd?.countryTag)
        assertEquals("myacct-BD-rotate", rewrittenBd?.username)
    }
}
