/**
 * Unit tests for the manual-editor catalog: every Hiddify-core
 * protocol and Xray transport the form must offer, and the fields
 * an imported config needs to round-trip through pencil edit.
 */
package com.pira.veloce

import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test

class CatalogTest {
    private val cat = Catalog(JSONObject())

    private fun fields(kind: String, type: String): Set<String> {
        val schema = cat.protocol(kind, type)
        assertNotNull("$kind/$type must be in the manual catalog", schema)
        return cat.propertyNames(schema!!).toSet()
    }

    private fun transportTypes(): Set<String> {
        val vless = cat.protocol("outbound", "vless")!!
        val transport = vless.getJSONObject("properties").getJSONObject("transport")
        return cat.alternatives(transport).map { cat.typeOf(it) }.toSet()
    }

    @Test
    fun hiddifyProtocolsAreOffered() {
        val outbounds = cat.names("outbound")
        for (type in
            listOf(
                "vless", "vmess", "trojan", "shadowsocks", "hysteria2", "tuic",
                "anytls", "ssh", "juicity", "mieru", "shadowquic", "sudoku",
                "trusttunnel", "dnstt", "masterdns", "soar", "gooserelay",
                "call", "bond", "masque", "wireguard_legacy", "xray",
            ))
            assertTrue("$type missing from manual Server list", type in outbounds)
        val endpoints = cat.names("endpoint")
        for (type in
            listOf(
                "wireguard", "openconnect", "openvpn-client", "ikev2-client",
                "sstp-client", "masque-client", "tailscale", "awg", "warp",
                "tunnel_client",
            ))
            assertTrue("$type missing from manual Endpoint list", type in endpoints)
    }

    @Test
    fun xrayTransportsAreOffered() {
        val types = transportTypes()
        for (type in
            listOf("ws", "http", "httpupgrade", "grpc", "quic", "xhttp", "raw", "mkcp", "xdrive"))
            assertTrue("transport $type missing", type in types)
        // Multiplex gains rmux; gRPC keeps its custom-path service_name.
        val vless = cat.protocol("outbound", "vless")!!
        val mux =
            vless.getJSONObject("properties").getJSONObject("multiplex")
                .getJSONObject("properties").getJSONObject("protocol")
        assertTrue("rmux" in cat.enums(mux))
        assertTrue("encryption" in fields("outbound", "vless"))
        assertTrue("finalmask" in fields("outbound", "vless"))
        assertTrue("finalmask" in fields("endpoint", "wireguard"))
    }

    @Test
    fun xhttpFieldsRoundTrip() {
        val vless = cat.protocol("outbound", "vless")!!
        val transport = vless.getJSONObject("properties").getJSONObject("transport")
        val xhttp = cat.alternatives(transport).first { cat.typeOf(it) == "xhttp" }
        val names = cat.propertyNames(xhttp).toSet()
        for (field in
            listOf(
                "mode", "host", "path", "headers", "x_padding_bytes", "xmux",
                "sc_max_each_post_bytes", "session_placement", "download",
            ))
            assertTrue("xhttp.$field missing", field in names)
        val mode = xhttp.getJSONObject("properties").getJSONObject("mode")
        assertEquals(
            listOf("auto", "packet-up", "stream-up", "stream-one"),
            cat.enums(mode),
        )
    }

    @Test
    fun newProtocolMainFields() {
        assertTrue(fields("outbound", "mieru").containsAll(listOf("portBindings", "username", "password")))
        assertTrue(fields("outbound", "sudoku").containsAll(listOf("key", "table_type", "http_mask")))
        assertTrue(fields("outbound", "dnstt").containsAll(listOf("pubkey", "domain", "resolvers", "smart_pool")))
        assertTrue(fields("outbound", "masterdns").containsAll(listOf("domains", "resolvers", "key")))
        assertTrue(fields("outbound", "call").containsAll(listOf("platform", "join_link", "cookies")))
        assertTrue(fields("outbound", "bond").contains("outbounds"))
        assertTrue(fields("outbound", "xray").contains("xconfig"))
        assertTrue(fields("endpoint", "awg").containsAll(listOf("private_key", "address", "awg", "peers")))
        assertTrue(fields("endpoint", "warp").containsAll(listOf("mode", "profile", "masque", "scanner", "awg")))
        assertTrue(fields("endpoint", "tunnel_client").containsAll(listOf("uuid", "key", "outbound")))
        // Main fields show without "Show all optional fields".
        for (field in listOf("encryption", "finalmask", "portBindings", "join_link", "xconfig", "awg", "scanner"))
            assertTrue("$field must be a common field", field in Catalog.common)
    }

    @Test
    fun endpointProtocolsHaveNoDelayTest() {
        for (kind in listOf("awg", "warp", "tunnel_client", "wireguard", "tor")) {
            val node =
                Node(
                    "id-$kind",
                    kind,
                    kind,
                    "",
                    0,
                    JSONObject().put("_endpoint", JSONObject().put("type", kind)).toString(),
                )
            assertTrue("$kind must have no delay test", VpnProfiles.hasNoDelayTest(node))
        }
    }
}
