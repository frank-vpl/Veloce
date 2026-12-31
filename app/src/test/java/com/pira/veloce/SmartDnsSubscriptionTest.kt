package com.pira.veloce

import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test

class SmartDnsSubscriptionTest {
    @Test fun parsesDnsUriWithPath() {
        val node = SmartDns.parse("dns://dns.example.com?type=https&path=/q/secret#My%20DNS")!!
        assertEquals("smartdns", node.kind)
        assertEquals("My DNS", node.name)
        assertEquals("https://dns.example.com/q/secret", SmartDns.dnsAddress(node))
    }
    @Test fun rejectsBadTransportAndCredentials() {
        assertNull(SmartDns.parse("dns://dns.example.com?type=bogus"))
        assertNull(SmartDns.parse("dns://user:pass@dns.example.com?type=https"))
        assertNull(SmartDns.parse("https://dns.example.com?type=https"))
    }
    @Test fun splitExtractsDnsLines() {
        val (rest, nodes) = SmartDns.split(
            "vless://x@example.com:443#s\ndns://1.1.1.1?type=udp#plain\ndns://dns.example.com?type=https#doh"
        )
        assertEquals(2, nodes.size)
        assertEquals("doh", nodes.first().name) // https first
        assertTrue(rest.contains("vless://"))
        assertFalse(rest.contains("dns://"))
    }
    @Test fun subscriptionInfoHeaders() {
        val info = SubscriptionInfo.parse(mapOf(
            "Subscription-Userinfo" to "upload=100; download=900; total=2000; expire=1893456000",
            "Profile-Title" to "base64:YQ==",
            "Support-Url" to "https://t.me/example",
            "Profile-Web-Page-Url" to "https://example.com",
        ))!!
        assertEquals(1000L, info.used)
        assertEquals(0.5f, info.fraction, 0.001f)
        assertEquals("a", info.title)
        assertEquals("https://t.me/example", info.supportUrl)
        assertNotNull(info.daysLeft(0))
    }
    @Test fun subscriptionInfoBodyCommentsAndEmpty() {
        val info = SubscriptionInfo.parse(emptyMap(),
            "#subscription-userinfo: upload=0; download=5; total=10; expire=0\nvless://x")
        assertEquals(5L, info!!.used)
        assertNull(SubscriptionInfo.parse(emptyMap(), "vless://x"))
    }
    @Test fun rejectQuicDefaultAndSettings() {
        val p = Policy()
        assertFalse(p.rejectQuic)
        assertTrue(JSONObject(Core.settingsJson(p)).getBoolean("block-quic"))
        assertFalse(JSONObject(Core.settingsJson(p.copy(rejectQuic = false))).getBoolean("block-quic"))
        assertFalse(JSONObject(Core.settingsJson(p.copy(serviceMode = "proxy"))).getBoolean("block-quic"))
    }
    @Test fun smartDnsSettingsAndConfig() {
        val node = SmartDns.parse("dns://dns.example.com?type=https&path=/q/x#d")!!
        val settings = JSONObject(Core.settingsJson(Policy(), smartDns = node))
        assertEquals("https://dns.example.com/q/x", settings.getString("remote-dns-address"))
        val rules = settings.getJSONObject("route-rule").getJSONArray("rules").toString()
        assertTrue(rules.contains("smartdns:anti-bypass"))
        val config = JSONObject(Core.configContent(node))
        assertEquals("direct", config.getJSONArray("outbounds").getJSONObject(0).getString("type"))
    }
    @Test fun sourceInfoRoundTrip() {
        val src = Source("1", "s", "https://example.com/sub", 0, emptyList(),
            info = SubscriptionInfo(1, 2, 10, 1893456000, "t", "https://t.me/x", "", ""))
        val back = Source.read(src.json())
        assertEquals(3L, back.info!!.used)
        assertEquals("https://t.me/x", back.info!!.supportUrl)
    }
}
