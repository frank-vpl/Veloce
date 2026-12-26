/**
 * Unit tests for WireGuard / AmneziaWG .conf import and validation.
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

    // AmneziaWG 3.1 file: obfuscation keys, header ranges, a base64
    // HeaderProtectionKey and the 3.1 switches (documentation values).
    private val awgSample =
        """
        # Name = Germany AWG
        [Interface]
        PrivateKey = AAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAA=
        Address = 10.8.0.2/32
        DNS = 1.1.1.1
        MTU = 1280
        Jc = 4
        Jmin = 40
        Jmax = 70
        S1 = 15
        S2 = 18
        S3 = 20
        S4 = 12
        H1 = 100000-100500
        H2 = 200000-200500
        H3 = 300000-300500
        H4 = 400000-400500
        I1 = <b 0xc0ffee><r 24><t>
        HeaderProtectionKey = AgICAgICAgICAgICAgICAgICAgICAgICAgICAgICAgI=
        ContentPaddingAddition = 0-16
        RekeyAfterTime = 100-120
        RandomTrailers = on
        DisableCookies = true

        [Peer]
        PublicKey = AQEBAQEBAQEBAQEBAQEBAQEBAQEBAQEBAQEBAQEBAQE=
        PresharedKey = AgICAgICAgICAgICAgICAgICAgICAgICAgICAgICAgI=
        Endpoint = wg.example:51820
        AllowedIPs = 0.0.0.0/0, ::/0
        PersistentKeepalive = 25-35
        """.trimIndent()

    @Test
    fun convertsAmneziaConfToAwgEndpoint() {
        assertTrue(WireGuardConf.isWireGuard(awgSample))
        assertTrue(WireGuardConf.isAmneziaWG(awgSample))
        assertFalse(WireGuardConf.isAmneziaWG(sample))
        val config = JSONObject(WireGuardConf.convert(awgSample))
        val endpoint = config.getJSONArray("endpoints").getJSONObject(0)
        assertEquals("awg", endpoint.getString("type"))
        assertEquals("Germany AWG", endpoint.getString("tag"))
        val awg = endpoint.getJSONObject("awg")
        assertEquals(4, awg.getInt("jc"))
        assertEquals(40, awg.getInt("jmin"))
        assertEquals(70, awg.getInt("jmax"))
        assertEquals(15, awg.getInt("s1"))
        assertEquals(12, awg.getInt("s4"))
        assertEquals("100000-100500", awg.getString("h1"))
        assertEquals("400000-400500", awg.getString("h4"))
        assertEquals("<b 0xc0ffee><r 24><t>", awg.getString("i1"))
        // Base64 in the file, 64 hex digits for the core.
        assertEquals(
            "0202020202020202020202020202020202020202020202020202020202020202",
            awg.getString("header_protection_key"),
        )
        assertEquals("0-16", awg.getString("content_padding_addition"))
        assertEquals("100-120", awg.getString("rekey_after_time"))
        assertTrue(awg.getBoolean("random_trailers"))
        assertTrue(awg.getBoolean("disable_cookies"))
        val peer = endpoint.getJSONArray("peers").getJSONObject(0)
        // The awg endpoint spells it preshared_key, not pre_shared_key.
        assertTrue(peer.has("preshared_key"))
        assertFalse(peer.has("pre_shared_key"))
        // Keepalive range: the core takes a fixed interval (lower bound).
        assertEquals(25, peer.getInt("persistent_keepalive_interval"))
        // Interface DNS still detours through the endpoint.
        val dns = config.getJSONObject("dns").getJSONArray("servers")
        assertEquals("Germany AWG", dns.getJSONObject(0).getString("detour"))
    }

    @Test
    fun amneziaDeviceSectionAndPlainFileStaySeparate() {
        val device =
            awgSample
                .replace("Jc = 4\n", "")
                .replace("[Peer]", "[Device]\nJc = 4\n\n[Peer]")
        val endpoint =
            JSONObject(WireGuardConf.convert(device, "Dev"))
                .getJSONArray("endpoints")
                .getJSONObject(0)
        assertEquals("awg", endpoint.getString("type"))
        assertEquals(4, endpoint.getJSONObject("awg").getInt("jc"))
        // A plain WireGuard file never gains an awg block.
        val plain =
            JSONObject(WireGuardConf.convert(sample, "Home WG"))
                .getJSONArray("endpoints")
                .getJSONObject(0)
        assertEquals("wireguard", plain.getString("type"))
        assertFalse(plain.has("awg"))
    }

    @Test
    fun rejectsBadAmneziaValues() {
        for (bad in
            listOf(
                awgSample.replace("Jc = 4", "Jc = many"),
                awgSample.replace("Jmax = 70", "Jmax = 10"),
                awgSample.replace("H2 = 200000-200500", "H2 = 100400-100900"),
                awgSample.replace("RandomTrailers = on", "RandomTrailers = maybe"),
                awgSample.replace(
                    "HeaderProtectionKey = AgICAgICAgICAgICAgICAgICAgICAgICAgICAgICAgI=",
                    "HeaderProtectionKey = short",
                ),
            ))
            assertEquals(
                WireGuardConf.INVALID,
                assertThrows(ImportError::class.java) { WireGuardConf.convert(bad) }.message,
            )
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
