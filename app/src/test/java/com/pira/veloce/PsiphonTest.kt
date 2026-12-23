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
    fun themeAndChainPolicyRoundTrip() {
        val p = Policy(theme = "light", chainMode = "server-after", chainRegion = "DE")
        val read = Policy.read(p.json())
        assertEquals("light", read.theme)
        assertEquals("server-after", read.chainMode)
        assertEquals("DE", read.chainRegion)
        // Older profiles have no theme/chain fields: dark, no chain.
        val old = p.json().apply { remove("theme"); remove("chainMode"); remove("chainRegion") }
        val migrated = Policy.read(old)
        assertEquals("dark", migrated.theme)
        assertEquals("off", migrated.chainMode)
    }
}
