/**
 * Unit tests for VPN endpoint profiles and config-file import
 * (OpenVPN, IKEv2, OpenConnect, Tor bridges and friends).
 */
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
        /*
         * TLS mode: no bare "cipher" (the core rejects it there);
         * the cipher line becomes data_ciphers + fallback.
         */
        assertFalse(endpoint.has("cipher"))
        assertEquals(
            "AES-256-GCM",
            endpoint.getJSONArray("data_ciphers").getString(0),
        )
        assertEquals("AES-256-GCM", endpoint.getString("data_ciphers_fallback"))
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

    /**
     * The common provider .ovpn shape: auth-user-pass with no saved
     * credentials, no client certificate, a legacy cipher line and
     * the negotiated list in setenv opt. Documentation values only.
     */
    private fun providerOvpn(proto: String) =
        """
        client
        dev tun
        proto $proto
        remote vpn.example.com 443
        resolv-retry infinite
        nobind
        persist-key
        persist-tun
        ${if (proto == "udp") "explicit-exit-notify 3" else ""}
        remote-cert-tls server
        auth-user-pass
        setenv CLIENT_CERT 0
        setenv opt data-ciphers AES-256-GCM:AES-128-GCM:CHACHA20-POLY1305:AES-256-CBC:AES-192-CBC:AES-128-CBC:DES-EDE3-CBC
        cipher AES-256-CBC
        auth SHA256
        verb 3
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
    fun ovpnAuthUserPassWithoutCredentialsImports() {
        for (proto in listOf("udp", "tcp")) {
            val endpoint =
                JSONObject(VpnProfiles.convert(providerOvpn(proto), "Provider")!!)
                    .getJSONArray("endpoints")
                    .getJSONObject(0)
            assertEquals("openvpn-client", endpoint.getString("type"))
            assertEquals(443, endpoint.getInt("server_port"))
            if (proto == "tcp")
                assertEquals("tcp", endpoint.getString("network"))
            else assertEquals(3, endpoint.getInt("explicit_exit_notify"))
            // No credentials in the file, and none invented.
            assertFalse(endpoint.has("username"))
            assertFalse(endpoint.has("password"))
            /*
             * The legacy cipher line must not reach the core as a
             * TLS-mode "cipher"; the setenv list is data_ciphers and
             * the cipher line is the fallback.
             */
            assertFalse(endpoint.has("cipher"))
            val ciphers = endpoint.getJSONArray("data_ciphers")
            assertEquals(7, ciphers.length())
            assertEquals("AES-256-GCM", ciphers.getString(0))
            assertEquals("DES-EDE3-CBC", ciphers.getString(6))
            assertEquals(
                "AES-256-CBC",
                endpoint.getString("data_ciphers_fallback"),
            )
            assertEquals("SHA256", endpoint.getString("auth"))
            val tls = endpoint.getJSONObject("tls")
            assertEquals("server", tls.getString("remote_certificate_tls"))
            assertEquals(
                "tls_crypt",
                tls.getJSONObject("control_wrap").getString("type"),
            )

            /**
             * Connect asks for credentials; saving them keeps every
             * other imported field, and the pencil form round-trips
             * data ciphers, fallback and timers.
             */
            val node =
                Node(
                    "id1",
                    "Provider",
                    "openvpn-client",
                    "vpn.example.com",
                    443,
                    JSONObject().put("_endpoint", endpoint).toString(),
                )
            assertTrue(VpnProfiles.needsCredentials(node))
            val saved = VpnProfiles.withCredentials(node, "user1", "pass1")
            assertFalse(VpnProfiles.needsCredentials(saved))
            assertEquals("user1", VpnProfiles.usernameOf(saved))
            val settings = VpnProfiles.settingsOf(saved)
            assertEquals("user1", settings.username)
            assertEquals("pass1", settings.password)
            assertTrue(settings.cipher.startsWith("AES-256-GCM:"))
            assertEquals("AES-256-CBC", settings.cipherFallback)
            assertEquals("server", settings.remoteCertTls)
            if (proto == "udp") assertEquals(3, settings.explicitExitNotify)
            val rebuilt = VpnProfiles.endpoint("Provider", settings)
            assertFalse(rebuilt.has("cipher"))
            assertEquals(7, rebuilt.getJSONArray("data_ciphers").length())
            assertEquals(
                "AES-256-CBC",
                rebuilt.getString("data_ciphers_fallback"),
            )
            assertEquals("user1", rebuilt.getString("username"))
        }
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
        /**
         * A profile saved before local subscriptions existed has no
         * "local" flag and must read exactly as before.
         */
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
        /**
         * Edit the VLESS server: same id, same source, selection kept,
         * the WireGuard sibling untouched.
         */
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

    @Test
    fun vpnEndpointsAreExcludedFromDelayTests() {
        // By kind, and by wrapped endpoint type for raw JSON imports.
        val byKind = Node("i1", "IKE", "ikev2-client", "vpn.example.com", 500, "{}")
        val wrapped =
            Node(
                "i2", "IKE raw", "native", "vpn.example.com", 500,
                JSONObject()
                    .put(
                        "_endpoint",
                        JSONObject().put("type", "ikev2-client").put("tag", "IKE raw"),
                    )
                    .toString(),
            )
        val openVpn = Node("o1", "OVPN", "openvpn-client", "vpn.example.com", 1194, "{}")
        val openConnect = Node("c1", "OC", "openconnect", "vpn.example.com", 443, "{}")
        val wireGuard = Node("w1", "WG", "wireguard", "vpn.example.com", 51820, "{}")
        val vless = Node("v1", "V", "vless", "vpn.example.com", 443, "{}")
        val tor = Tor.node("Tor", TorSettings(), "t1")
        val rawTor =
            Node(
                "t2", "Tor raw", "native", "", 0,
                JSONObject()
                    .put("_out", JSONObject().put("type", "tor").put("tag", "Tor raw"))
                    .toString(),
            )
        assertTrue(VpnProfiles.hasNoDelayTest(tor))
        assertTrue(VpnProfiles.hasNoDelayTest(rawTor))
        assertTrue(VpnProfiles.hasNoDelayTest(byKind))
        assertTrue(VpnProfiles.hasNoDelayTest(wrapped))
        assertTrue(VpnProfiles.hasNoDelayTest(openVpn))
        assertTrue(VpnProfiles.hasNoDelayTest(openConnect))
        assertTrue(VpnProfiles.hasNoDelayTest(wireGuard))
        assertFalse(VpnProfiles.hasNoDelayTest(vless))
    }

    @Test
    fun wireGuardManualFormBuildsEndpoint() {
        // Documentation-only sample keys (32 zero/one bytes, Base64).
        val settings =
            VpnSettings(
                protocol = "wireguard",
                server = "vpn.example.com",
                privateKey = "AAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAA=",
                addresses = "10.0.0.2/32, fd00::2/128",
                peerPublicKey = "AQEBAQEBAQEBAQEBAQEBAQEBAQEBAQEBAQEBAQEBAQE=",
                allowedIps = "0.0.0.0/0, ::/0",
                keepalive = "25",
            )
        assertEquals("", VpnProfiles.error(settings))
        val ep = VpnProfiles.endpoint("WG home", settings)
        assertEquals("wireguard", ep.getString("type"))
        assertEquals("10.0.0.2/32", ep.getJSONArray("address").getString(0))
        val peer = ep.getJSONArray("peers").getJSONObject(0)
        assertEquals("vpn.example.com", peer.getString("address"))
        assertEquals(51820, peer.getInt("port"))
        assertEquals(25, peer.getInt("persistent_keepalive_interval"))
        // Read back for the pencil edit.
        val node =
            Node(
                "w1", "WG home", "wireguard", "vpn.example.com", 51820,
                JSONObject().put("_endpoint", ep).toString(),
            )
        val back = VpnProfiles.settingsOf(node)
        assertEquals("wireguard", back.protocol)
        assertEquals("vpn.example.com", back.server)
        assertEquals(settings.privateKey, back.privateKey)
        assertEquals(settings.peerPublicKey, back.peerPublicKey)
        assertTrue(VpnProfiles.editableInVpnForm(node))
        // A bad key is rejected with the translated message key.
        assertTrue(
            VpnProfiles.error(settings.copy(privateKey = "not-a-key")).isNotEmpty()
        )
    }

    @Test
    fun deletingAConfigFromItsEditDialog() {
        fun node(id: String) =
            Node(id, id, "vless", "vpn.example.com", 443, "{}")
        val local =
            Source(
                "s1", "Mine", "", 0,
                listOf(node("a"), node("b")),
                local = true,
            )
        val single = Source("s2", "One", "", 0, listOf(node("c")))
        val profile = Profile(listOf(local, single), selected = "a")
        /**
         * Deleting the selected config keeps the group and selects
         * the next config in it.
         */
        val afterA = profile.withoutNode(local, node("a"))
        assertEquals(listOf("b"), afterA.sources[0].nodes.map { it.id })
        assertEquals("b", afterA.selected)
        /**
         * A one-config source with no URL goes away with its config;
         * selection elsewhere is untouched.
         */
        val afterC = afterA.withoutNode(single, node("c"))
        assertEquals(1, afterC.sources.size)
        assertEquals("b", afterC.selected)
        // Emptying a local group keeps the group, selection cleared.
        val empty = afterC.withoutNode(afterC.sources[0], node("b"))
        assertEquals(1, empty.sources.size)
        assertTrue(empty.sources[0].nodes.isEmpty())
        assertEquals("", empty.selected)
    }

    @Test
    fun sstpMasqueTailscaleEndpointsAndEditRoundTrip() {
        // Documentation values only, never real credentials.
        val sstp =
            VpnSettings(
                protocol = "sstp-client",
                server = "vpn.example.com",
                username = "user1",
                password = "pass1",
                host = "vpn.example.com",
                identity = "user1@example.com",
                authMethods = "mschapv2, pap",
                mppe = true,
                mtu = "1400",
                tlsServerName = "vpn.example.com",
            )
        assertEquals("", VpnProfiles.error(sstp))
        val sstpEp = VpnProfiles.endpoint("SSTP home", sstp)
        assertEquals("sstp-client", sstpEp.getString("type"))
        assertEquals(443, sstpEp.getInt("server_port"))
        assertEquals("mschapv2", sstpEp.getJSONArray("auth_methods").getString(0))
        assertTrue(sstpEp.getBoolean("mppe"))
        assertTrue(sstpEp.getJSONObject("tls").getBoolean("enabled"))
        assertTrue(
            VpnProfiles.error(sstp.copy(authMethods = "bogus")).isNotEmpty()
        )

        val masque =
            VpnSettings(
                protocol = "masque-client",
                server = "masque.example.com",
                port = "8443",
                username = "user1",
                password = "pass1",
                path = "/.well-known/masque/ip/{target}/{ipproto}/",
                httpVersion = "2",
                disableVersionFallback = true,
                addresses = "192.0.2.2/32",
                advertiseRoutes = "198.51.100.0/24",
                mtu = "1280",
            )
        assertEquals("", VpnProfiles.error(masque))
        val masqueEp = VpnProfiles.endpoint("MASQUE home", masque)
        assertEquals("masque-client", masqueEp.getString("type"))
        assertEquals(8443, masqueEp.getInt("server_port"))
        assertEquals(2, masqueEp.getInt("version"))
        assertEquals(
            "192.0.2.2/32",
            masqueEp.getJSONArray("address").getString(0),
        )
        assertTrue(
            VpnProfiles.error(masque.copy(httpVersion = "9")).isNotEmpty()
        )
        assertTrue(
            VpnProfiles.error(masque.copy(addresses = "not-a-cidr"))
                .isNotEmpty()
        )

        val tailscale =
            VpnSettings(
                protocol = "tailscale",
                authKey = "tskey-auth-example",
                controlUrl = "https://controlplane.tailscale.com",
                hostname = "veloce-phone",
                acceptRoutes = true,
                exitNode = "exit.example.ts.net",
                exitNodeAllowLan = true,
                advertiseRoutes = "192.168.1.0/24",
            )
        // No server address is required for Tailscale.
        assertEquals("", VpnProfiles.error(tailscale))
        val tsEp = VpnProfiles.endpoint("Tailnet", tailscale)
        assertEquals("tailscale", tsEp.getString("type"))
        assertFalse(tsEp.has("server"))
        assertEquals("veloce-phone", tsEp.getString("hostname"))
        assertTrue(tsEp.getBoolean("accept_routes"))
        assertTrue(
            VpnProfiles.error(
                tailscale.copy(controlUrl = "controlplane.tailscale.com")
            )
                .isNotEmpty()
        )

        /*
         * Pencil edit reads every new protocol back, and none of
         * them gets a ping/delay test in any mode.
         */
        for ((settings, ep) in
            listOf(sstp to sstpEp, masque to masqueEp, tailscale to tsEp)) {
            val node =
                Node(
                    "n1",
                    "Home",
                    settings.protocol,
                    settings.server,
                    443,
                    JSONObject().put("_endpoint", ep).toString(),
                )
            val back = VpnProfiles.settingsOf(node)
            assertEquals(settings.protocol, back.protocol)
            assertTrue(VpnProfiles.editableInVpnForm(node))
            assertTrue(VpnProfiles.hasNoDelayTest(node))
            assertEquals("", VpnProfiles.error(back))
        }
        val tsBack =
            VpnProfiles.settingsOf(
                Node(
                    "n2",
                    "Tailnet",
                    "tailscale",
                    "",
                    0,
                    JSONObject().put("_endpoint", tsEp).toString(),
                )
            )
        assertEquals(tailscale.authKey, tsBack.authKey)
        assertEquals(tailscale.exitNode, tsBack.exitNode)
    }

    @Test
    fun proxyServiceModePersistsAndDefaultsToVpn() {
        // Older profiles have no service-mode fields: VPN default.
        val legacy = Policy.read(Policy().json().apply {
            remove("ServiceMode")
            remove("ProxyPort")
        })
        assertEquals("vpn", legacy.serviceMode)
        assertEquals(10808, legacy.proxyPort)
        val proxy = Policy(serviceMode = "proxy", proxyPort = 2081)
        val back = Policy.read(proxy.json())
        assertEquals("proxy", back.serviceMode)
        assertEquals(2081, back.proxyPort)
        // Changing mode or port while connected must reconnect.
        assertFalse(Policy().tunnelConfigEquals(proxy))
        assertFalse(proxy.tunnelConfigEquals(proxy.copy(proxyPort = 2082)))
        assertTrue(proxy.tunnelConfigEquals(proxy.copy(theme = "light")))
    }

    @Test
    fun torProfileValidationOutboundAndRoundTrip() {
        val alone = TorSettings(exitCountry = "DE")
        assertEquals("", Tor.error(alone))
        val out = Tor.outbound(alone, "tor1", null)
        assertEquals("tor", out.getString("type"))
        assertEquals("tor/tor1", out.getString("data_directory"))
        assertEquals("{DE}", out.getJSONObject("torrc").getString("ExitNodes"))
        assertFalse(out.has("executable_path"))
        /**
         * A manual exit country needs Tor's GeoIP databases, or
         * ExitNodes {DE} matches no relay: with the copied-assets
         * directory given, torrc must point at both files.
         */
        val withGeo =
            Tor.outbound(alone, "tor1", null, "/data/files/tor")
                .getJSONObject("torrc")
        assertEquals("{DE}", withGeo.getString("ExitNodes"))
        assertEquals("1", withGeo.getString("StrictNodes"))
        assertEquals("/data/files/tor/geoip", withGeo.getString("GeoIPFile"))
        assertEquals(
            "/data/files/tor/geoip6",
            withGeo.getString("GeoIPv6File"),
        )
        /**
         * Automatic selection gets the databases too, and an
         * imported outbound's own GeoIP path is never overwritten.
         */
        val automatic =
            Tor.outbound(TorSettings(), "tor1", null, "/data/files/tor")
                .getJSONObject("torrc")
        assertEquals(
            "/data/files/tor/geoip",
            automatic.getString("GeoIPFile"),
        )
        assertFalse(automatic.has("ExitNodes"))
        val imported =
            Tor.withGeoIp(
                JSONObject()
                    .put("type", "tor")
                    .put(
                        "torrc",
                        JSONObject().put("GeoIPFile", "/custom/geoip"),
                    ),
                "/data/files/tor",
            )
                .getJSONObject("torrc")
        assertEquals("/custom/geoip", imported.getString("GeoIPFile"))
        assertEquals(
            "/data/files/tor/geoip6",
            imported.getString("GeoIPv6File"),
        )
        val bridged =
            TorSettings(
                mode = "tor-aether",
                partnerId = "a1",
                bridges = "192.0.2.10:443 0123456789ABCDEF0123456789ABCDEF01234567",
            )
        assertEquals("", Tor.error(bridged))
        val args = Tor.outbound(bridged, "tor2", "a1").getJSONArray("extra_args")
        assertEquals("--UseBridges", args.getString(0))
        assertEquals("--Bridge", args.getString(2))
        assertTrue(Tor.error(TorSettings(mode = "nope")).isNotEmpty())
        assertTrue(Tor.error(TorSettings(exitCountry = "DEU")).isNotEmpty())
        assertTrue(Tor.error(TorSettings(mode = "server-after")).isNotEmpty())
        assertTrue(Tor.error(TorSettings(bridges = "not a bridge")).isNotEmpty())
        val node = Tor.node("My Tor", bridged, "tor2")
        assertTrue(Tor.isTor(node))
        assertEquals(bridged, Tor.settingsOf(node))
        assertFalse(Psiphon.isServerPartner(node))
    }

    @Test
    fun torBridgeFetchParsing() {
        assertEquals(
            "https://bridges.torproject.org/bridges/en?transport=obfs4",
            TorBridges.optionsUrl("obfs4", false),
        )
        assertEquals(
            "https://bridges.torproject.org/bridges/en?transport=webtunnel&ipv6=yes",
            TorBridges.optionsUrl("webtunnel", true),
        )
        val page =
            "<html><div id=\"bridgelines\">" +
                "obfs4 192.0.2.10:443 0123456789ABCDEF0123456789ABCDEF01234567 cert=AAAA iat-mode=0<br/>" +
                "obfs4 [2001:db8::10]:443 0123456789ABCDEF0123456789ABCDEF01234567 cert=BBBB iat-mode=0<br/>" +
                "webtunnel 192.0.2.11:443 0123456789ABCDEF0123456789ABCDEF01234567 url=https://example.com/ ver=0.0.1" +
                "</div></html>"
        val obfs4 = TorBridges.parseOptionsPage(page, "obfs4")
        assertEquals(2, obfs4.size)
        assertTrue(obfs4[0].startsWith("obfs4 192.0.2.10:443 "))
        assertEquals(1, TorBridges.parseOptionsPage(page, "webtunnel").size)
        // A captcha page carries no bridge lines.
        val captcha = "<html>Please solve the captcha</html>"
        assertTrue(TorBridges.parseOptionsPage(captcha, "obfs4").isEmpty())
        assertTrue(TorBridges.hasCaptcha(captcha))
        val builtin =
            "{\"snowflake\":[" +
                "\"snowflake 192.0.2.3:80 0123456789ABCDEF0123456789ABCDEF01234567 fingerprint=AAAA url=https://example.com/\"]," +
                "\"meek-azure\":[" +
                "\"meek_lite 192.0.2.2:443 0123456789ABCDEF0123456789ABCDEF01234567 url=https://example.com/ front=example.com\"]}"
        assertEquals(1, TorBridges.parseBuiltin(builtin, "snowflake").size)
        assertEquals(1, TorBridges.parseBuiltin(builtin, "meek-azure").size)
        val defaults =
            "{\"settings\":[" +
                "{\"bridges\":{\"type\":\"obfs4\",\"source\":\"bridgedb\",\"bridge_strings\":[" +
                "\"obfs4 192.0.2.10:443 0123456789ABCDEF0123456789ABCDEF01234567 cert=AAAA iat-mode=0\"]}}," +
                "{\"bridges\":{\"type\":\"webtunnel\",\"source\":\"bridgedb\",\"bridge_strings\":[" +
                "\"webtunnel [2001:db8::11]:443 0123456789ABCDEF0123456789ABCDEF01234567 url=https://example.com/ ver=0.0.1\"]}}]}"
        assertEquals(
            1,
            TorBridges.parseDefaults(defaults, "obfs4", false).size,
        )
        /*
         * IPv6 filter: the IPv4 obfs4 default drops out, the IPv6
         * WebTunnel default stays.
         */
        assertTrue(TorBridges.parseDefaults(defaults, "obfs4", true).isEmpty())
        assertEquals(
            1,
            TorBridges.parseDefaults(defaults, "webtunnel", true).size,
        )
    }

    @Test
    fun customRulesAndLanPolicyPersist() {
        val rule =
            CustomRule(
                name = "Bank",
                action = "direct",
                domainSuffixes = "example.com, site.org",
                ipCidrs = "192.0.2.0/24, 198.51.100.7",
                ports = "443, 8000:9000",
                packageNames = "com.example.app",
            )
        assertEquals("", RoutingRules.error(rule))
        val core = RoutingRules.coreRule(rule, 0)
        assertEquals("direct", core.getString("outbound"))
        assertEquals(
            "example.com",
            core.getJSONArray("domain_suffix").getString(0),
        )
        assertEquals("198.51.100.7/32", core.getJSONArray("ip_cidr").getString(1))
        assertEquals("443", core.getJSONArray("port_range").getString(0))
        assertEquals("8000:9000", core.getJSONArray("port_range").getString(1))
        /**
         * A block-domain rule must generate exactly the core's proto
         * fields: network as an enum string, no port/plural aliases,
         * pasted domain shapes cleaned to bare suffixes.
         */
        val block =
            RoutingRules.coreRule(
                CustomRule(
                    action = "block",
                    domainSuffixes = "https://*.Ads.Example.com:443/x, .tracker.org",
                    network = "udp",
                    ports = "53",
                ),
                1,
            )
        assertEquals("block", block.getString("outbound"))
        assertEquals("ads.example.com", block.getJSONArray("domain_suffix").getString(0))
        assertEquals("tracker.org", block.getJSONArray("domain_suffix").getString(1))
        assertEquals("udp", block.getString("network"))
        assertEquals("53", block.getJSONArray("port_range").getString(0))
        assertFalse(block.has("port"))
        assertFalse(block.has("domain_suffixes"))
        assertTrue(RoutingRules.error(CustomRule()).isNotEmpty())
        assertTrue(RoutingRules.error(rule.copy(ipCidrs = "999.1.1.0/24")).isNotEmpty())
        assertTrue(RoutingRules.error(rule.copy(ports = "70000")).isNotEmpty())
        val policy =
            Policy(
                customRules = listOf(rule),
                shareLan = true,
                lanProtocol = "socks",
                lanUsername = "home",
                lanAuth = false,
                lanBind = "lan",
            )
        val back = Policy.read(policy.json())
        assertEquals(listOf(rule), back.customRules)
        assertEquals("socks", back.lanProtocol)
        assertEquals("home", back.lanUsername)
        assertFalse(back.lanAuth)
        assertEquals("lan", back.lanBind)
        assertFalse(Policy().tunnelConfigEquals(policy))
        // Legacy profile with a LAN password keeps auth on.
        val legacy =
            Policy.read(
                Policy(shareLan = true, lanPassword = "secretsecret").json().apply {
                    remove("LANAuth")
                    remove("LANProtocol")
                    remove("LANBind")
                    remove("CustomRules")
                }
            )
        assertTrue(legacy.lanAuth)
        assertEquals("mixed", legacy.lanProtocol)
        assertEquals("all", legacy.lanBind)
        assertTrue(legacy.customRules.isEmpty())
        // QR/link building URL-encodes credentials.
        val link =
            LanShare.link(
                policy.copy(lanAuth = true, lanPassword = "p@ss word"),
                "192.168.1.5",
                "socks5",
            )
        assertEquals("socks5://home:p%40ss%20word@192.168.1.5:2080", link)
    }

    @Test
    fun exitLocationParsesBothProviders() {
        val who =
            ExitLocations.parseIpWho(
                JSONObject(
                    """{"success":true,"ip":"192.0.2.1","country":"Germany","country_code":"DE","city":"Berlin","region":"Berlin"}"""
                )
            )!!
        assertEquals("Berlin, Germany", who.label)
        assertEquals(2, who.flag.codePointCount(0, who.flag.length))
        assertEquals(
            null,
            ExitLocations.parseIpWho(JSONObject("""{"success":false}""")),
        )
        val free =
            ExitLocations.parseFreeIpApi(
                JSONObject(
                    """{"ipAddress":"192.0.2.2","countryName":"France","countryCode":"FR","cityName":"Paris","regionName":"Ile-de-France"}"""
                )
            )!!
        assertEquals("Paris, France", free.label)
        assertEquals("FR", free.countryCode)
        assertEquals(null, ExitLocations.parseFreeIpApi(JSONObject("{}")))
        /*
         * First try 2s after connecting, then spaced retries so a
         * slow Tor bootstrap still gets its flag (5 tries total).
         */
        assertEquals(2_000L, ExitLocations.FIRST_DELAY_MS)
        assertEquals(
            listOf(5_000L, 10_000L, 15_000L, 20_000L),
            ExitLocations.RETRY_GAPS_MS,
        )
    }

    @Test
    fun vpnModeKeepsMixedPortOpenForExitLookup() {
        /**
         * The core closes the mixed port while the TUN is up
         * unless local-proxy-in-vpn is set; the app itself is
         * outside the VPN, so without it the exit-location
         * lookup (and the connected delay test / LAN forwarder)
         * cannot reach 127.0.0.1:12334 in VPN mode at all.
         */
        val vpn = JSONObject(Core.settingsJson(Policy(serviceMode = "vpn")))
        assertEquals(true, vpn.optBoolean("enable-tun"))
        assertEquals(true, vpn.optBoolean("enable-mixed-port"))
        assertEquals(12334, vpn.optInt("mixed-port"))
        assertEquals(true, vpn.optBoolean("local-proxy-in-vpn"))
        assertEquals(false, vpn.optBoolean("allow-connection-from-lan"))
        val proxy =
            JSONObject(
                Core.settingsJson(
                    Policy(serviceMode = "proxy", proxyPort = 10808)
                )
            )
        assertEquals(false, proxy.optBoolean("enable-tun"))
        assertEquals(10808, proxy.optInt("mixed-port"))
    }
}
