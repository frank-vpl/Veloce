package com.pira.veloce

import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test

class VpnProfilesTest {
    // Documentation-only sample profiles, never real credentials.
    private val ovpn =
        """
        client
        dev tun
        proto udp
        remote vpn.example.com 1194
        auth-user-pass
        cipher AES-256-GCM
        auth SHA256
        <ca>
        -----BEGIN CERTIFICATE-----
        MIIBszCCAVmgAwIBAgIUQ2VydGlmaWNhdGVGb3JUZXN0aW5nT25seQ==
        -----END CERTIFICATE-----
        </ca>
        <tls-crypt>
        -----BEGIN OpenVPN Static key V1-----
        0123456789abcdef0123456789abcdef
        -----END OpenVPN Static key V1-----
        </tls-crypt>
        """.trimIndent()

    @Test
    fun convertsOvpnToEndpoint() {
        assertTrue(VpnProfiles.isOpenVpn(ovpn))
        val config = JSONObject(VpnProfiles.convert(ovpn, "Home")!!)
        val endpoint = config.getJSONArray("endpoints").getJSONObject(0)
        assertEquals("openvpn-client", endpoint.getString("type"))
        assertEquals("Home", endpoint.getString("tag"))
        assertEquals("vpn.example.com", endpoint.getString("server"))
        assertEquals(1194, endpoint.getInt("server_port"))
        assertEquals("AES-256-GCM", endpoint.getString("cipher"))
        val tls = endpoint.getJSONObject("tls")
        assertTrue(tls.has("certificate"))
        assertEquals("tls_crypt", tls.getJSONObject("control_wrap").getString("type"))
    }

    @Test
    fun ovpnInlineCredentialsAndMultiRemote() {
        val text =
            ovpn.replace(
                "remote vpn.example.com 1194",
                "remote a.example.com 443 tcp\nremote b.example.com 1194 udp",
            ) + "\n<auth-user-pass>\nuser1\npass1\n</auth-user-pass>\n"
        val endpoint =
            JSONObject(VpnProfiles.convert(text)!!)
                .getJSONArray("endpoints")
                .getJSONObject(0)
        assertEquals(2, endpoint.getJSONArray("servers").length())
        assertEquals("tcp", endpoint.getJSONArray("servers").getJSONObject(0).getString("network"))
        assertEquals("user1", endpoint.getString("username"))
        assertEquals("pass1", endpoint.getString("password"))
    }

    @Test
    fun ovpnRejectsHooksAndExternalFiles() {
        assertEquals(
            VpnProfiles.HOOKS_OVPN,
            assertThrows(ImportError::class.java) {
                VpnProfiles.convert(ovpn + "\nup /bin/true\n")
            }.message,
        )
        val external = ovpn.replace(Regex("(?s)<ca>.*?</ca>"), "ca ca.crt")
        assertEquals(
            VpnProfiles.EXTERNAL_OVPN,
            assertThrows(ImportError::class.java) { VpnProfiles.convert(external) }.message,
        )
    }

    @Test
    fun convertsStrongSwanProfile() {
        val text =
            """{"uuid":"00000000-0000-4000-8000-000000000000","name":"Office","type":"ikev2-eap","remote":{"addr":"ike.example.com","id":"ike.example.com"},"local":{"eap_id":"user1","shared_secret":"pass1"}}"""
        assertTrue(VpnProfiles.isStrongSwan(text))
        val endpoint =
            JSONObject(VpnProfiles.convert(text)!!)
                .getJSONArray("endpoints")
                .getJSONObject(0)
        assertEquals("ikev2-client", endpoint.getString("type"))
        assertEquals("Office", endpoint.getString("tag"))
        assertEquals("ike.example.com", endpoint.getString("server"))
        assertEquals("user1", endpoint.getString("username"))
    }

    @Test
    fun convertsMobileConfigAndAnyConnect() {
        val mobile =
            """
            <?xml version="1.0"?><plist><dict>
            <key>VPNType</key><string>IKEv2</string>
            <key>RemoteAddress</key><string>ike.example.com</string>
            <key>RemoteIdentifier</key><string>ike.example.com</string>
            <key>AuthName</key><string>user1</string>
            </dict></plist>
            """.trimIndent()
        val ike =
            JSONObject(VpnProfiles.convert(mobile)!!)
                .getJSONArray("endpoints")
                .getJSONObject(0)
        assertEquals("ikev2-client", ike.getString("type"))
        assertEquals("user1", ike.getString("username"))

        val anyConnect =
            """
            <?xml version="1.0"?><AnyConnectProfile><ServerList><HostEntry>
            <HostName>Corp</HostName><HostAddress>vpn.example.com</HostAddress>
            <UserGroup>staff</UserGroup>
            </HostEntry></ServerList></AnyConnectProfile>
            """.trimIndent()
        val oc =
            JSONObject(VpnProfiles.convert(anyConnect)!!)
                .getJSONArray("endpoints")
                .getJSONObject(0)
        assertEquals("openconnect", oc.getString("type"))
        assertEquals("Corp", oc.getString("tag"))
        assertEquals("staff", oc.getString("auth_group"))
    }

    @Test
    fun endpointBuildingAndSettingsRoundTrip() {
        val settings =
            VpnSettings(
                protocol = "ikev2-client",
                server = "ike.example.com",
                username = "user1",
                password = "pass1",
                remoteId = "ike.example.com",
            )
        assertEquals("", VpnProfiles.error(settings))
        val endpoint = VpnProfiles.endpoint("Office", settings)
        assertEquals("ikev2-client", endpoint.getString("type"))
        val node =
            Node(
                "id1",
                "Office",
                "ikev2-client",
                "ike.example.com",
                500,
                JSONObject().put("_endpoint", endpoint).toString(),
            )
        val back = VpnProfiles.settingsOf(node)
        assertEquals("ike.example.com", back.server)
        assertEquals("user1", back.username)
        assertEquals("ike.example.com", back.remoteId)
        assertEquals("Enter the VPN server", VpnProfiles.error(VpnSettings(server = " ")))
    }

    @Test
    fun localSubscriptionRoundTripsAndOldProfilesStillRead() {
        val source =
            Source("s1", "Mine", "", 1L, emptyList(), manual = false, local = true)
        val profile = Profile(listOf(source), "", Policy())
        val back = Profile.read(JSONObject(profile.json().toString()))
        assertTrue(back.sources[0].local)
        assertEquals(1, back.localSubscriptions.size)
        // A profile saved before local subscriptions existed has no
        // "local" flag and must read exactly as before.
        val old =
            JSONObject(
                """{"sources":[{"id":"a","name":"Old","url":"","manual":true,"updated":1,"nodes":[]}],"selected":"","policy":${Policy().json()}}"""
            )
        assertFalse(Profile.read(old).sources[0].local)
    }

    @Test
    fun manualFormCoversWireGuardAndVpnProtocols() {
        val cat = Catalog(JSONObject())
        val endpoints = cat.names("endpoint")
        assertTrue(endpoints.containsAll(listOf("wireguard", "openconnect", "openvpn-client", "ikev2-client")))
        val wg = cat.propertyNames(cat.protocol("endpoint", "wireguard")!!)
        assertTrue(wg.containsAll(listOf("address", "private_key", "peers", "mtu")))
        val oc = cat.propertyNames(cat.protocol("endpoint", "openconnect")!!)
        assertTrue(oc.containsAll(listOf("server", "username", "password", "flavor", "auth_group")))
        val ovpn = cat.propertyNames(cat.protocol("endpoint", "openvpn-client")!!)
        assertTrue(ovpn.containsAll(listOf("server", "server_port", "username", "password", "cipher")))
        val ike = cat.propertyNames(cat.protocol("endpoint", "ikev2-client")!!)
        assertTrue(ike.containsAll(listOf("server", "username", "password", "pre_shared_key", "local_id", "remote_id")))
        val vless = cat.propertyNames(cat.protocol("outbound", "vless")!!)
        assertTrue(vless.containsAll(listOf("server", "server_port", "uuid", "flow", "tls", "transport")))
    }

    @Test
    fun pencilEditPreservesIdSelectionAndSubscription() {
        fun node(id: String, name: String, type: String, extra: JSONObject) =
            Node(
                id, name, type,
                "example.com", 443,
                JSONObject().put("type", type).put("tag", name)
                    .also { extra.keys().forEach { k -> it.put(k, extra.get(k)) } }
                    .toString(),
            )
        val vless = node("v1", "VLESS one", "vless", JSONObject().put("uuid", "00000000-0000-4000-8000-000000000001"))
        val wg = node("w1", "WG one", "wireguard", JSONObject().put("private_key", "AAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAA="))
        val remote = Source("sub1", "Remote sub", "https://example.com/sub", 1L, listOf(vless, wg))
        val profile = Profile(listOf(remote), "v1", Policy())
        // Edit the VLESS server: same id, same source, selection kept,
        // the WireGuard sibling untouched.
        val editedVless = vless.copy(
            name = "VLESS edited",
            outbound = JSONObject(vless.outbound).put("server", "other.example.com").toString(),
        )
        val afterVless = profile.replacingNode(remote, vless, editedVless)
        assertEquals("v1", afterVless.selected)
        assertEquals("sub1", afterVless.sources.single().id)
        assertEquals("https://example.com/sub", afterVless.sources.single().url)
        assertEquals(listOf("v1", "w1"), afterVless.sources.single().nodes.map { it.id })
        assertEquals("VLESS edited", afterVless.sources.single().nodes[0].name)
        assertEquals("WG one", afterVless.sources.single().nodes[1].name)
        // Edit the WireGuard endpoint the same way.
        val editedWg = wg.copy(name = "WG edited")
        val afterWg = afterVless.replacingNode(afterVless.sources.single(), wg, editedWg)
        assertEquals("v1", afterWg.selected)
        assertEquals(listOf("v1", "w1"), afterWg.sources.single().nodes.map { it.id })
        assertEquals("WG edited", afterWg.sources.single().nodes[1].name)
    }
}
