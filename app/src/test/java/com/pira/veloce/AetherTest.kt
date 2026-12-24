/**
 * Unit tests for Aether settings, CLI arguments and endpoint scanning.
 */
package com.pira.veloce

import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test

class AetherTest {
    @Test
    fun argsMatchUpstreamCli() {
        val settings =
            AetherSettings(
                protocol = "masque",
                scan = "turbo",
                ip = "both",
                transport = "h2",
                noize = "gfw",
                ech = true,
                fragment = true,
                peer = "162.159.198.1:443",
                exitLoc = "!ir",
                dns = "1.1.1.1, 9.9.9.9",
                keepalive = 25,
            )
        assertEquals("", Aether.error(settings))
        assertEquals(
            listOf(
                "--bind",
                "127.0.0.1:1819",
                "--config",
                "/data/aether/aether.toml",
                "--scan",
                "turbo",
                "--ip",
                "both",
                "--protocol",
                "masque",
                "--h2",
                "--noize",
                "gfw",
                "--ech",
                "auto",
                "--fragment",
                "--peer",
                "162.159.198.1:443",
                "--exit-loc",
                "!IR",
                "--dns",
                "1.1.1.1, 9.9.9.9",
                "--keepalive",
                "25",
            ),
            settings.args(1819, "/data/aether/aether.toml"),
        )
    }

    @Test
    fun nestedProtocolsUseTheirOwnFlags() {
        val classic =
            AetherSettings(
                protocol = "gool-classic",
                peer = "162.159.192.1:2408,188.114.96.1:2408",
            )
        val classicArgs = classic.args(1, "c.toml")
        assertTrue("--gool-classic" in classicArgs)
        assertFalse("--protocol" in classicArgs)
        assertTrue("--wiw-peers" in classicArgs)
        // MASQUE transport flags do not apply to classic gool.
        assertFalse("--h3" in classicArgs)

        val gool =
            AetherSettings(
                protocol = "gool",
                peer = "188.114.96.1:2408",
                nat64 = "NL,GB",
            )
        val goolArgs = gool.args(1, "c.toml")
        assertTrue("--gool-peer" in goolArgs)
        assertTrue("--nat64" in goolArgs)
        assertTrue("NL,GB" in goolArgs)

        val mim = AetherSettings(protocol = "mim").args(1, "c.toml")
        assertTrue(mim.zipWithNext().any { it == "--protocol" to "mim" })
        assertTrue("--h3" in mim)

        // NAT64 is gool-only on the command line.
        val wg = AetherSettings(protocol = "wg", nat64 = "NL").args(1, "c.toml")
        assertFalse("--nat64" in wg)
        assertFalse("--h3" in wg)
    }

    @Test
    fun rejectsValuesOutsideTheUpstreamSets() {
        for (bad in
            listOf(
                AetherSettings(protocol = "warp"),
                AetherSettings(scan = "fast"),
                AetherSettings(ip = "v5"),
                AetherSettings(transport = "h1"),
                AetherSettings(noize = "loud"),
                AetherSettings(peer = "example.com:443"),
                AetherSettings(peer = "1.2.3.4:0"),
                AetherSettings(peer = "1.2.3.4:65536"),
                AetherSettings(peer = "999.2.3.4:443"),
                AetherSettings(peer = "1.2.3.4:443,5.6.7.8:443"),
                AetherSettings(protocol = "mim", peer = "1.2.3.4:443,1.2.3.4:443"),
                AetherSettings(exitLoc = "IRAN"),
                AetherSettings(exitLoc = "!"),
                AetherSettings(protocol = "gool", nat64 = "example.com"),
                AetherSettings(protocol = "gool", nat64 = "2a00::/64"),
                AetherSettings(dns = "dns.example"),
                AetherSettings(keepalive = 99999),
                AetherSettings(keepalive = -1),
            ))
            assertTrue(Aether.error(bad).isNotEmpty())
        assertEquals("", Aether.error(AetherSettings()))
        assertEquals(
            "",
            Aether.error(
                AetherSettings(
                    protocol = "mim",
                    peer = "[2606:4700::1]:443,162.159.198.1:443",
                    exitLoc = "de,se",
                    dns = "2606:4700:4700::1111",
                    keepalive = 0,
                )
            ),
        )
        assertEquals(
            "",
            Aether.error(AetherSettings(protocol = "gool", nat64 = "2a00:1450::/96")),
        )
    }

    @Test
    fun scanReadsTheSelectedEndpointPerProtocol() {
        assertEquals(
            "162.159.198.1:443",
            Aether.scannedEndpoint(
                "masque",
                listOf("[+] selected MASQUE gateway 162.159.198.1:443 (rtt 40ms)"),
            ),
        )
        assertEquals(
            "162.159.192.1:2408",
            Aether.scannedEndpoint(
                "wg",
                listOf("[+] selected WireGuard endpoint 162.159.192.1:2408 (rtt 40ms)"),
            ),
        )
        assertEquals(
            "188.114.96.1:2408",
            Aether.scannedEndpoint(
                "gool",
                listOf(
                    "[+] gool ready: masque 162.159.198.1:443 carries wireguard 188.114.96.1:2408 through the NAT64 2a00::/96"
                ),
            ),
        )
        assertEquals(
            "162.159.192.1:2408,188.114.96.1:2408",
            Aether.scannedEndpoint(
                "gool-classic",
                listOf(
                    "[+] using cloudflare edge 162.159.192.1:2408 (outer) and 188.114.96.1:2408 (inner)"
                ),
            ),
        )
        assertEquals(
            "162.159.198.1:443,188.114.97.1:443",
            Aether.scannedEndpoint(
                "mim",
                listOf(
                    "[+] masque-in-masque ready: 162.159.198.1:443 (outer) and 188.114.97.1:443 (inner)"
                ),
            ),
        )
        // A later selection wins over an exit-rejected earlier one.
        assertEquals(
            "162.159.195.1:500",
            Aether.scannedEndpoint(
                "wg",
                listOf(
                    "[+] selected WireGuard endpoint 162.159.192.1:2408 (rtt 40ms)",
                    "[-] exit location IR rejected (block IR)",
                    "[+] selected WireGuard endpoint 162.159.195.1:500 (rtt 55ms)",
                ),
            ),
        )
        assertNull(Aether.scannedEndpoint("wg", listOf("[*] scanning")))
    }

    @Test
    fun keyFilesMatchRegisterKinds() {
        assertEquals(listOf("aether.toml"), Aether.keyFiles("wg"))
        assertEquals(listOf("aether-masque.toml"), Aether.keyFiles("masque"))
        assertEquals(
            listOf("aether-masque.toml", "aether-masque-gool.toml"),
            Aether.keyFiles("gool"),
        )
        assertEquals(
            listOf("aether.toml", "aether-secondary.toml"),
            Aether.keyFiles("gool-classic"),
        )
        assertEquals(
            listOf("aether-masque.toml", "aether-masque-secondary.toml"),
            Aether.keyFiles("mim"),
        )
        assertEquals(5, Aether.keyFiles("all")?.size)
        assertNull(Aether.keyFiles("everything"))
    }

    @Test
    fun profileRoundTripKeepsStableId() {
        val settings = AetherSettings(protocol = "gool", peer = "188.114.96.1:2408")
        val node = Aether.node("Warp", settings, "stable-id")
        assertEquals("stable-id", node.id)
        assertEquals("aether", node.kind)
        assertEquals(settings, Aether.settingsOf(node))
        val raw = JSONObject(node.outbound).getJSONObject("_out")
        assertEquals("aether", raw.getString("type"))
        assertEquals("Warp", raw.getString("tag"))
        assertEquals("stable-id", raw.getString("aether_id"))
        // Defaults fill in for a bare profile, like the desktop form.
        assertEquals(
            AetherSettings(),
            AetherSettings.read(JSONObject("""{"type":"aether","aether":{}}""")),
        )
    }

    @Test
    fun nativeJsonImport() {
        val nodes =
            Aether.nativeNodes(
                """{"outbounds":[{"type":"aether","tag":"Warp","aether_id":"abc","aether":{"protocol":"wg"}}]}"""
            )
        assertEquals(1, nodes?.size)
        assertEquals("abc", nodes?.first()?.id)
        assertEquals("wg", nodes?.first()?.let { Aether.settingsOf(it).protocol })
        assertNull(Aether.nativeNodes("""{"type":"aether"}"""))
        assertNull(
            Aether.nativeNodes(
                """{"outbounds":[{"type":"aether","aether":{"protocol":"warp"}}]}"""
            )
        )
        assertNull(Aether.nativeNodes("""{"outbounds":[{"type":"vless"}]}"""))
        assertNull(Aether.nativeNodes("not json"))
    }
}
