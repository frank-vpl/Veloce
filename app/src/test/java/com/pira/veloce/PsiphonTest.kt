/**
 * Unit tests for Psiphon settings, validation and chain outbounds.
 */
package com.pira.veloce

import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test

class PsiphonTest {
    @Test
    fun settingsRoundTripAndValidation() {
        val s = PsiphonSettings("server-after", "de", "cdn", "partner-1", "My server")
        val read = PsiphonSettings.read(JSONObject().put("psiphon", s.json()))
        assertEquals("server-after", read.mode)
        assertEquals("DE", read.region)
        assertEquals("cdn", read.transport)
        assertEquals("partner-1", read.partnerId)
        assertEquals("", Psiphon.error(read))
        assertTrue(Psiphon.error(PsiphonSettings(mode = "bogus")).isNotEmpty())
        assertTrue(Psiphon.error(PsiphonSettings(region = "DEU")).isNotEmpty())
        assertTrue(Psiphon.error(PsiphonSettings(mode = "psiphon-after")).isNotEmpty())
        assertEquals("", Psiphon.error(PsiphonSettings()))
    }

    @Test
    fun nodeAndPartnerRules() {
        val node = Psiphon.node("Chain", PsiphonSettings(), "id-1")
        assertEquals("psiphon", node.kind)
        assertEquals("Psiphon", node.displayKind)
        assertTrue(Psiphon.isPsiphon(node))
        fun n(kind: String) = Node("x", "x", kind, "", 0, "{}")
        // Every sing-box server protocol can be the partner, not only VLESS.
        for (kind in listOf("vless", "vmess", "trojan", "shadowsocks", "hysteria2", "tuic", "wireguard", "openconnect", "openvpn-client", "ikev2-client"))
            assertTrue(kind, Psiphon.isServerPartner(n(kind)))
        assertFalse(Psiphon.isServerPartner(n("aether")))
        assertFalse(Psiphon.isServerPartner(n("psiphon")))
        assertFalse(Psiphon.isServerPartner(n("native")))
    }

    @Test
    fun psiphonAfterServerOutboundDetoursThroughPartner() {
        val out = Psiphon.outbound(PsiphonSettings("psiphon-after", "NL"), "chain", "partner-9")
        assertEquals("psiphon", out.getString("type"))
        assertEquals("partner-9", out.getString("detour"))
        assertEquals("NL", out.getString("egress_region"))
    }

    @Test
    fun egressCountrySelectOptions() {
        /*
         * Automatic (empty) plus the comprehensive egress list; the
         * stored value stays the ISO code.
         */
        assertEquals("", PsiphonSettings().region)
        assertEquals("", Psiphon.error(PsiphonSettings(region = "")))
        val codes = Psiphon.EGRESS_COUNTRIES
        assertEquals(codes.size, codes.distinct().size)
        assertTrue(codes.size >= 30)
        for (code in listOf("DE", "NL", "US", "GB", "JP", "SG", "AU", "BR"))
            assertTrue(code, code in codes)
        for (code in codes) {
            assertTrue(code, Regex("^[A-Z]{2}$").matches(code))
            assertEquals(code, "", Psiphon.error(PsiphonSettings(region = code)))
        }
    }

    @Test
    fun appearanceSettingsDoNotTouchTunnel() {
        val base = Policy()
        /*
         * Theme, language, accent, motion, update checks and
         * delay-test options apply live while connected, with no
         * reconnect.
         */
        assertTrue(base.tunnelConfigEquals(base.copy(theme = "light")))
        assertTrue(base.tunnelConfigEquals(base.copy(language = "fa")))
        assertTrue(base.tunnelConfigEquals(base.copy(accent = 2, motion = false)))
        assertTrue(base.tunnelConfigEquals(base.copy(autoUpdate = true)))
        assertTrue(
            base.tunnelConfigEquals(
                base.copy(testType = "tcp", probeTimeout = 3, warmDelay = true)
            )
        )
        /*
         * Tunnel-affecting changes reconnect seamlessly instead of
         * asking for a manual disconnect.
         */
        assertFalse(base.tunnelConfigEquals(base.copy(dns = "tcp://1.1.1.1")))
        assertFalse(base.tunnelConfigEquals(base.copy(mtu = 1400)))
        assertFalse(base.tunnelConfigEquals(base.copy(mode = "except")))
        assertFalse(base.tunnelConfigEquals(base.copy(regionRoutingMode = "auto")))
        assertFalse(base.tunnelConfigEquals(base.copy(shareLan = true)))
        assertFalse(base.tunnelConfigEquals(base.copy(strategy = "ipv4_only")))
    }

    @Test
    fun themePolicyRoundTrip() {
        val p = Policy(theme = "light")
        val read = Policy.read(p.json())
        assertEquals("light", read.theme)
        /**
         * Older profiles have no theme field (dark), and the removed
         * connect-time Psiphon chain fields are simply ignored.
         */
        val old =
            p.json().apply {
                remove("theme")
                put("chainMode", "server-after")
                put("chainRegion", "DE")
                put("chainAsk", true)
            }
        val migrated = Policy.read(old)
        assertEquals("dark", migrated.theme)
        assertFalse(migrated.json().has("chainMode"))
        assertFalse(migrated.json().has("chainAsk"))
    }
}
