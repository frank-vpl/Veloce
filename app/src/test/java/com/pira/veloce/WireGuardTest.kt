/**
 * Unit tests for WireGuard .conf import and its validation.
 */
package com.pira.veloce

import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test

class WireGuardTest {
    // Documentation-only keys (all-zero / repeated bytes), never real credentials.
    private val sample =
        """
        # sample
        [Interface]
        PrivateKey = AAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAA=
        Address = 10.0.0.2/32, fd00::2/128
        DNS = 1.1.1.1, example.local
        MTU = 1280

        [Peer]
        PublicKey = AQEBAQEBAQEBAQEBAQEBAQEBAQEBAQEBAQEBAQEBAQE=
        PresharedKey = AgICAgICAgICAgICAgICAgICAgICAgICAgICAgICAgI=
        Endpoint = vpn.example:51820
        AllowedIPs = 0.0.0.0/0, ::/0
        PersistentKeepalive = 25
        """.trimIndent()

    @Test
    fun convertsConfToEndpoint() {
        assertTrue(WireGuardConf.isWireGuard(sample))
        assertFalse(WireGuardConf.isWireGuard("vless://example"))
        val config = JSONObject(WireGuardConf.convert(sample, "Home WG"))
        val endpoint = config.getJSONArray("endpoints").getJSONObject(0)
        assertEquals("wireguard", endpoint.getString("type"))
        assertEquals("Home WG", endpoint.getString("tag"))
        assertEquals(1280, endpoint.getInt("mtu"))
        assertEquals("10.0.0.2/32", endpoint.getJSONArray("address").getString(0))
        val peer = endpoint.getJSONArray("peers").getJSONObject(0)
        assertEquals("vpn.example", peer.getString("address"))
        assertEquals(51820, peer.getInt("port"))
        assertEquals(25, peer.getInt("persistent_keepalive_interval"))
        assertTrue(peer.has("pre_shared_key"))
        assertEquals("::/0", peer.getJSONArray("allowed_ips").getString(1))
        // Search domains are dropped; the DNS IP detours through the endpoint.
        val dns = config.getJSONObject("dns").getJSONArray("servers")
        assertEquals(1, dns.length())
        assertEquals("1.1.1.1", dns.getJSONObject(0).getString("server"))
        assertEquals("Home WG", dns.getJSONObject(0).getString("detour"))
    }

    @Test
    fun ipv6EndpointAndDefaults() {
        val text =
            sample
                .replace("vpn.example:51820", "[2001:db8::1]:51820")
                .replace("AllowedIPs = 0.0.0.0/0, ::/0\n", "")
        val peer =
            JSONObject(WireGuardConf.convert(text))
                .getJSONArray("endpoints")
                .getJSONObject(0)
                .getJSONArray("peers")
                .getJSONObject(0)
        assertEquals("2001:db8::1", peer.getString("address"))
        assertEquals(2, peer.getJSONArray("allowed_ips").length())
    }

    @Test
    fun rejectsHooksAndBadKeys() {
        val hooked = sample.replace("MTU = 1280", "PostUp = echo hi")
        assertEquals(
            WireGuardConf.HOOKS,
            assertThrows(ImportError::class.java) { WireGuardConf.convert(hooked) }.message,
        )
        val bad = sample.replace("AQEBAQEBAQEBAQEBAQEBAQEBAQEBAQEBAQEBAQEBAQE=", "not-a-key")
        assertEquals(
            WireGuardConf.INVALID,
            assertThrows(ImportError::class.java) { WireGuardConf.convert(bad) }.message,
        )
    }
}
