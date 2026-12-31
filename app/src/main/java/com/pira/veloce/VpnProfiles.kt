/**
 * WireGuard, OpenConnect, OpenVPN, IKEv2, SSTP, MASQUE and
 * Tailscale profiles. These protocols run as endpoints inside the
 * bundled Hiddify (x-ray, sing-box) core (wireguard, openconnect,
 * openvpn-client, ikev2-client, sstp-client, masque-client and
 * tailscale endpoint types; the 6.2.1 core is built with
 * with_sstp, with_masque and with_tailscale), on every ABI the
 * core ships for — no extra binary is bundled. This file owns the
 * form settings, validation, endpoint JSON building and the profile
 * file parsers (.ovpn, strongSwan .sswan, Apple .mobileconfig and
 * AnyConnect XML) that the File/Text import auto-detects by content.
 * Credentials only ever live in the encrypted profile vault; nothing
 * here logs or prints them.
 */
package com.pira.veloce

import java.util.Base64
import org.json.JSONArray
import org.json.JSONObject

/** Saved settings of one VPN endpoint profile. */
data class VpnSettings(
    val protocol: String = "openconnect", // wireguard | openconnect | openvpn-client | ikev2-client | sstp-client | masque-client | tailscale
    val server: String = "",
    val port: String = "", // blank = protocol default
    val flavor: String = "anyconnect", // OpenConnect flavor
    val network: String = "udp", // OpenVPN transport
    val username: String = "",
    val password: String = "",
    val authGroup: String = "", // OpenConnect auth group / realm
    val remoteId: String = "", // IKEv2 server identity
    val localId: String = "", // IKEv2 client identity
    val preSharedKey: String = "", // IKEv2 PSK
    val ca: String = "", // CA certificate PEM (optional)
    val clientCert: String = "", // client certificate PEM (optional)
    val clientKey: String = "", // client private key PEM (optional)
    val tlsKey: String = "", // OpenVPN tls-auth / tls-crypt key (optional)
    val tlsKeyType: String = "tls_crypt", // tls_auth | tls_crypt | tls_crypt_v2
    val tlsKeyDirection: String = "", // tls-auth key direction: "" | client | server
    /**
     * OpenVPN data ciphers, colon-separated (optional). This is the
     * TLS-mode data_ciphers list, never the static_key-only cipher.
     */
    val cipher: String = "",
    val cipherFallback: String = "", // OpenVPN data_ciphers_fallback
    val explicitExitNotify: Int = 0, // OpenVPN explicit-exit-notify
    val remoteCertTls: String = "", // OpenVPN remote-cert-tls
    val auth: String = "", // OpenVPN auth digest (optional)
    val insecure: Boolean = false, // OpenConnect: skip server certificate check
    // WireGuard (manual add, Add servers -> VPN):
    val privateKey: String = "",
    val addresses: String = "", // interface addresses, comma-separated CIDRs
    val peerPublicKey: String = "",
    val allowedIps: String = "0.0.0.0/0, ::/0", // comma-separated CIDRs
    val mtu: String = "", // blank = core default
    val keepalive: String = "", // persistent keepalive seconds, blank = off
    // SSTP:
    val host: String = "", // HTTP Host header (optional)
    val identity: String = "", // outer EAP identity (optional)
    val authMethods: String = "", // PPP auth methods, comma-separated (optional)
    val mppe: Boolean = false, // request MPPE during PPP negotiation
    // SSTP / MASQUE TLS:
    val tlsServerName: String = "", // TLS server name / SNI (optional)
    // Custom sing-box MASQUE (CONNECT-IP), not Aether WARP:
    val path: String = "", // URI template path (optional)
    val httpVersion: String = "3", // 1 | 2 | 3
    val disableVersionFallback: Boolean = false,
    val advertiseRoutes: String = "", // MASQUE/Tailscale, comma-separated CIDRs
    // Tailscale:
    val authKey: String = "", // auth key (optional once state exists)
    val controlUrl: String = "", // coordination server URL (optional)
    val hostname: String = "", // node hostname (optional)
    val ephemeral: Boolean = false,
    val acceptRoutes: Boolean = false,
    val exitNode: String = "", // exit node name or IP (optional)
    val exitNodeAllowLan: Boolean = false,
    val advertiseExitNode: Boolean = false,
    val stateDirectory: String = "", // preserved from import; blank = app-managed
)

/** Builds endpoint JSON and imports VPN config files. */
object VpnProfiles {
    val KINDS =
        setOf(
            "openconnect",
            "openvpn-client",
            "ikev2-client",
            "sstp-client",
            "masque-client",
            "tailscale",
        )

    const val INVALID_OVPN =
        "Invalid OpenVPN profile. Check the remote server and inline certificates."
    const val EXTERNAL_OVPN =
        "This OpenVPN profile references external certificate files. Import a profile with inline certificates instead."
    const val HOOKS_OVPN = "OpenVPN script hooks (up/down/plugin) are not supported."
    const val INVALID_PROFILE = "Invalid VPN profile file. Check the server and credentials."

    fun isVpn(node: Node) = node.kind in KINDS

    /**
     * WireGuard, OpenConnect, OpenVPN, IKEv2, SSTP, MASQUE,
     * Tailscale and Tor have no delay test in any mode: the VPN
     * protocols are persistent sing-box endpoints, not urltest
     * outbounds, and their ports answer neither TCP nor ICMP
     * probes reliably; Tor has no fixed server to ping and its
     * bootstrap makes a delay number meaningless, in every chain
     * mode too. Every Test/ping path excludes them entirely. A
     * node imported as raw endpoint/endpoint JSON may carry
     * another kind, so the wrapped type counts too.
     */
    val NO_DELAY_KINDS =
        setOf(
            "smartdns",
            "wireguard",
            "openconnect",
            "openvpn-client",
            "ikev2-client",
            "sstp-client",
            "masque-client",
            "tailscale",
            "tor",
            // Persistent endpoints like the VPN protocols above.
            "awg",
            "warp",
            "tunnel_client",
        )

    fun endpointType(node: Node): String {
        val wrapped = runCatching { JSONObject(node.outbound) }.getOrNull() ?: return node.kind
        val ep =
            wrapped.optJSONObject("_endpoint") ?: wrapped.optJSONObject("_out") ?: wrapped
        return ep.optString("type", node.kind)
    }

    fun hasNoDelayTest(node: Node): Boolean =
        node.kind in NO_DELAY_KINDS || endpointType(node) in NO_DELAY_KINDS

    fun isWireGuard(node: Node): Boolean =
        node.kind == "wireguard" || endpointType(node) == "wireguard"

    /**
     * The pencil opens the VPN form for OpenConnect/OpenVPN/IKEv2/
     * SSTP/MASQUE/Tailscale and
     * for single-peer WireGuard; a multi-peer WireGuard endpoint
     * keeps the full manual form so no peer is dropped.
     */
    fun editableInVpnForm(node: Node): Boolean {
        if (isVpn(node)) return true
        if (!isWireGuard(node)) return false
        val wrapped = runCatching { JSONObject(node.outbound) }.getOrNull() ?: return false
        val ep = wrapped.optJSONObject("_endpoint") ?: wrapped
        return (ep.optJSONArray("peers")?.length() ?: 0) <= 1
    }

    fun displayName(kind: String) =
        when (kind) {
            "wireguard" -> "WireGuard"
            "openconnect" -> "OpenConnect"
            "openvpn-client" -> "OpenVPN"
            "ikev2-client" -> "IKEv2"
            "sstp-client" -> "SSTP"
            "masque-client" -> "MASQUE"
            "tailscale" -> "Tailscale"
            else -> kind.uppercase()
        }

    fun defaultPort(kind: String) =
        when (kind) {
            "wireguard" -> 51820
            "openconnect" -> 443
            "openvpn-client" -> 1194
            "ikev2-client" -> 500
            "sstp-client" -> 443
            "masque-client" -> 443
            else -> 0
        }

    private fun cleanName(name: String, fallback: String) =
        name.replace(Regex("[\\u0000-\\u001f\\u202a-\\u202e\\u2066-\\u2069]"), "")
            .trim()
            .take(60)
            .ifBlank { fallback }

    private fun pemLines(value: String): JSONArray? {
        val lines = value.trim().lines().map { it.trim() }.filter { it.isNotEmpty() }
        return if (lines.isEmpty()) null else JSONArray(lines)
    }

    private fun pemText(value: Any?): String =
        when (value) {
            is JSONArray -> List(value.length()) { value.optString(it) }.joinToString("\n")
            is String -> value
            else -> ""
        }

    // Returns a translated-message key, or "" when the settings are valid.
    fun error(s: VpnSettings): String {
        if (s.protocol !in KINDS && s.protocol != "wireguard")
            return "Invalid VPN protocol"
        val server = s.server.trim()
        /*
         * Tailscale has no server address: it joins a tailnet with an
         * auth key (or the state saved from an earlier login).
         */
        if (s.protocol != "tailscale" &&
            (server.isEmpty() || server.any { it.isWhitespace() })
        )
            return "Enter the VPN server"
        if (s.protocol == "openconnect" && s.flavor !in setOf("anyconnect", "gp", "fortinet", "f5", "pulse", "nc"))
            return "Invalid OpenConnect flavor"
        if (s.protocol == "openvpn-client" && s.network !in setOf("udp", "tcp"))
            return "Invalid OpenVPN transport"
        val port = s.port.trim()
        val portNumber = port.toIntOrNull()
        if (port.isNotEmpty() && (portNumber == null || portNumber !in 1..65535))
            return "Invalid server port"
        if (s.clientCert.isNotBlank() != s.clientKey.isNotBlank())
            return "Client certificate and key must be provided together"
        if (s.tlsKey.isNotBlank() && s.tlsKeyType !in setOf("tls_auth", "tls_crypt", "tls_crypt_v2"))
            return "Invalid OpenVPN TLS key type"
        if (s.protocol == "wireguard") {
            val invalid =
                "Invalid WireGuard profile. Check the keys, addresses and endpoint."
            if (!isWgKey(s.privateKey) || !isWgKey(s.peerPublicKey)) return invalid
            if (s.preSharedKey.isNotBlank() && !isWgKey(s.preSharedKey)) return invalid
            if (csv(s.addresses).isEmpty() || csv(s.addresses).any { !isCidr(it) })
                return invalid
            if (csv(s.allowedIps).any { !isCidr(it) }) return invalid
            val mtu = s.mtu.trim()
            if (mtu.isNotEmpty() && (mtu.toIntOrNull() ?: 0) !in 576..9000) return invalid
            val keepalive = s.keepalive.trim()
            if (keepalive.isNotEmpty() && (keepalive.toIntOrNull() ?: -1) !in 0..65535)
                return invalid
        }
        if (s.protocol == "sstp-client") {
            val methods = csv(s.authMethods).map { it.lowercase() }
            if (methods.any {
                    it !in
                        setOf(
                            "mschapv2",
                            "mschap",
                            "chap",
                            "pap",
                            "eap-mschapv2",
                            "eap-md5",
                            "eap-tls",
                            "peap",
                        )
                }
            )
                return "Invalid SSTP authentication method"
            val mtu = s.mtu.trim()
            if (mtu.isNotEmpty() && (mtu.toIntOrNull() ?: 0) !in 576..9000)
                return "Invalid MTU"
            if (s.host.any { it.isWhitespace() } ||
                s.tlsServerName.any { it.isWhitespace() }
            )
                return "Enter the VPN server"
        }
        if (s.protocol == "masque-client") {
            if (s.httpVersion !in setOf("1", "2", "3"))
                return "Invalid MASQUE HTTP version"
            if (s.path.isNotBlank() && !s.path.trim().startsWith("/"))
                return "Invalid MASQUE path"
            if (csv(s.addresses).any { !isCidr(it) } ||
                csv(s.advertiseRoutes).any { !isCidr(it) }
            )
                return "Invalid MASQUE address or route"
            val mtu = s.mtu.trim()
            if (mtu.isNotEmpty() && (mtu.toIntOrNull() ?: 0) !in 576..9000)
                return "Invalid MTU"
            if (s.tlsServerName.any { it.isWhitespace() })
                return "Enter the VPN server"
        }
        if (s.protocol == "tailscale") {
            if (s.authKey.any { it.isWhitespace() })
                return "Invalid Tailscale auth key"
            val control = s.controlUrl.trim()
            if (control.isNotEmpty() &&
                (!control.startsWith("https://") && !control.startsWith("http://") ||
                    control.any { it.isWhitespace() })
            )
                return "Invalid Tailscale control URL"
            if (s.hostname.any { it.isWhitespace() } ||
                s.exitNode.any { it.isWhitespace() }
            )
                return "Invalid Tailscale hostname or exit node"
            if (csv(s.advertiseRoutes).any { !isCidr(it) })
                return "Invalid Tailscale advertised route"
        }
        return ""
    }

    private fun csv(value: String): List<String> =
        value.split(',').map { it.trim() }.filter { it.isNotEmpty() }

    private fun isWgKey(value: String): Boolean =
        runCatching { Base64.getDecoder().decode(value.trim()).size == 32 }
            .getOrDefault(false)

    private fun isCidr(value: String): Boolean {
        val ip = value.substringBefore('/').trim()
        val v6 = ':' in ip
        val ipOk =
            if (v6) ip.all { it in "0123456789abcdefABCDEF:." } && ":::" !in ip
            else {
                val parts = ip.split('.')
                parts.size == 4 &&
                    parts.all { it.isNotEmpty() && it.all(Char::isDigit) &&
                        (it.toIntOrNull() ?: 256) in 0..255 }
            }
        if (!ipOk) return false
        if ('/' !in value) return true
        val prefix = value.substringAfter('/').trim().toIntOrNull() ?: return false
        return prefix in 0..(if (v6) 128 else 32)
    }

    private fun cidr(value: String): String {
        val ip = value.substringBefore('/').trim()
        if ('/' in value) return ip + "/" + value.substringAfter('/').trim()
        return ip + "/" + if (':' in ip) "128" else "32"
    }

    /** Build the sing-box endpoint JSON for one profile. */
    fun endpoint(name: String, s: VpnSettings): JSONObject {
        val out =
            JSONObject()
                .put("type", s.protocol)
                .put("tag", cleanName(name, displayName(s.protocol)))
        val server = s.server.trim()
        val port = s.port.trim().toIntOrNull()
        when (s.protocol) {
            "wireguard" -> {
                out.put("address", JSONArray(csv(s.addresses).map { cidr(it) }))
                out.put("private_key", s.privateKey.trim())
                s.mtu.trim().toIntOrNull()?.let { out.put("mtu", it) }
                val peer =
                    JSONObject()
                        .put("address", server)
                        .put("port", port ?: 51820)
                        .put("public_key", s.peerPublicKey.trim())
                        .put(
                            "allowed_ips",
                            JSONArray(
                                csv(s.allowedIps).map { cidr(it) }
                                    .ifEmpty { listOf("0.0.0.0/0", "::/0") }
                            ),
                        )
                if (s.preSharedKey.isNotBlank())
                    peer.put("pre_shared_key", s.preSharedKey.trim())
                s.keepalive.trim().toIntOrNull()?.takeIf { it > 0 }?.let {
                    peer.put("persistent_keepalive_interval", it)
                }
                out.put("peers", JSONArray().put(peer))
            }
            "openconnect" -> {
                /**
                 * The core takes an HTTPS URL; a bare host[:port][/path]
                 * gets the scheme added, an explicit port wins over the
                 * one typed in the form.
                 */
                val url =
                    when {
                        "://" in server -> server
                        port != null && port != 443 && ':' !in server.substringBefore('/') ->
                            "https://$server:$port"
                        else -> server
                    }
                out.put("server", url)
                if (s.flavor.isNotBlank() && s.flavor != "anyconnect")
                    out.put("flavor", s.flavor)
                if (s.username.isNotBlank()) out.put("username", s.username.trim())
                if (s.password.isNotEmpty()) out.put("password", s.password)
                if (s.authGroup.isNotBlank()) out.put("auth_group", s.authGroup.trim())
                val tls = JSONObject()
                if (s.insecure) tls.put("insecure", true)
                pemLines(s.ca)?.let { tls.put("certificate_authority", it) }
                pemLines(s.clientCert)?.let { tls.put("client_certificate", it) }
                pemLines(s.clientKey)?.let { tls.put("client_key", it) }
                if (tls.length() > 0) out.put("tls", tls)
            }
            "openvpn-client" -> {
                out.put("server", server)
                out.put("server_port", port ?: 1194)
                if (s.network != "udp") out.put("network", s.network)
                if (s.username.isNotBlank()) out.put("username", s.username.trim())
                if (s.password.isNotEmpty()) out.put("password", s.password)
                /**
                 * TLS mode takes data_ciphers/data_ciphers_fallback;
                 * a bare "cipher" there is rejected by the core (it is
                 * static_key-only), which broke .ovpn import.
                 */
                val dataCiphers =
                    s.cipher.split(':', ',').map { it.trim() }
                        .filter { it.isNotEmpty() }.distinct()
                if (dataCiphers.isNotEmpty())
                    out.put("data_ciphers", JSONArray(dataCiphers))
                val fallback =
                    s.cipherFallback.trim()
                        .ifBlank { dataCiphers.singleOrNull().orEmpty() }
                if (fallback.isNotBlank())
                    out.put("data_ciphers_fallback", fallback)
                if (s.explicitExitNotify > 0)
                    out.put("explicit_exit_notify", s.explicitExitNotify)
                if (s.auth.isNotBlank()) out.put("auth", s.auth.trim())
                val tls = JSONObject()
                if (s.remoteCertTls in setOf("server", "client", "none"))
                    tls.put("remote_certificate_tls", s.remoteCertTls)
                pemLines(s.ca)?.let { tls.put("certificate", it) }
                pemLines(s.clientCert)?.let { tls.put("client_certificate", it) }
                pemLines(s.clientKey)?.let { tls.put("client_key", it) }
                if (s.tlsKey.isNotBlank()) {
                    val wrap =
                        JSONObject()
                            .put("type", s.tlsKeyType)
                            .put("key", pemLines(s.tlsKey) ?: JSONArray())
                    if (s.tlsKeyType == "tls_auth" && s.tlsKeyDirection.isNotBlank())
                        wrap.put("direction", s.tlsKeyDirection)
                    tls.put("control_wrap", wrap)
                }
                /*
                 * TLS mode is the core default; an (even empty) tls object
                 * is what the endpoint expects there.
                 */
                out.put("tls", tls)
            }
            "ikev2-client" -> {
                out.put("server", server)
                if (port != null && port != 500) out.put("server_port", port)
                if (s.username.isNotBlank()) out.put("username", s.username.trim())
                if (s.password.isNotEmpty()) out.put("password", s.password)
                if (s.preSharedKey.isNotEmpty()) out.put("pre_shared_key", s.preSharedKey)
                if (s.remoteId.isNotBlank()) out.put("remote_id", s.remoteId.trim())
                if (s.localId.isNotBlank()) out.put("local_id", s.localId.trim())
                pemLines(s.ca)?.let { out.put("certificate", it) }
                pemLines(s.clientCert)?.let { out.put("client_certificate", it) }
                pemLines(s.clientKey)?.let { out.put("client_key", it) }
            }
            "sstp-client" -> {
                out.put("server", server)
                out.put("server_port", port ?: 443)
                if (s.host.isNotBlank()) out.put("host", s.host.trim())
                if (s.username.isNotBlank()) out.put("username", s.username.trim())
                if (s.password.isNotEmpty()) out.put("password", s.password)
                if (s.identity.isNotBlank()) out.put("identity", s.identity.trim())
                val methods = csv(s.authMethods).map { it.lowercase() }
                if (methods.isNotEmpty())
                    out.put("auth_methods", JSONArray(methods))
                if (s.mppe) out.put("mppe", true)
                s.mtu.trim().toIntOrNull()?.let { out.put("mtu", it) }
                out.put("tls", clientTls(s))
            }
            "masque-client" -> {
                /*
                 * Custom sing-box MASQUE (CONNECT-IP over HTTP/1.1,
                 * HTTP/2 or HTTP/3) against the user's own server;
                 * this is not the Aether Cloudflare WARP profile.
                 */
                out.put("server", server)
                out.put("server_port", port ?: 443)
                if (s.username.isNotBlank()) out.put("username", s.username.trim())
                if (s.password.isNotEmpty()) out.put("password", s.password)
                if (s.path.isNotBlank()) out.put("path", s.path.trim())
                out.put("version", s.httpVersion.toIntOrNull() ?: 3)
                if (s.disableVersionFallback)
                    out.put("disable_version_fallback", true)
                if (csv(s.addresses).isNotEmpty())
                    out.put(
                        "address",
                        JSONArray(csv(s.addresses).map { cidr(it) }),
                    )
                if (csv(s.advertiseRoutes).isNotEmpty())
                    out.put(
                        "advertise_routes",
                        JSONArray(csv(s.advertiseRoutes).map { cidr(it) }),
                    )
                s.mtu.trim().toIntOrNull()?.let { out.put("mtu", it) }
                out.put("tls", clientTls(s))
            }
            "tailscale" -> {
                if (s.stateDirectory.isNotBlank())
                    out.put("state_directory", s.stateDirectory.trim())
                if (s.authKey.isNotBlank()) out.put("auth_key", s.authKey.trim())
                if (s.controlUrl.isNotBlank())
                    out.put("control_url", s.controlUrl.trim())
                if (s.ephemeral) out.put("ephemeral", true)
                if (s.hostname.isNotBlank()) out.put("hostname", s.hostname.trim())
                if (s.acceptRoutes) out.put("accept_routes", true)
                if (s.exitNode.isNotBlank()) out.put("exit_node", s.exitNode.trim())
                if (s.exitNodeAllowLan)
                    out.put("exit_node_allow_lan_access", true)
                if (csv(s.advertiseRoutes).isNotEmpty())
                    out.put(
                        "advertise_routes",
                        JSONArray(csv(s.advertiseRoutes).map { cidr(it) }),
                    )
                if (s.advertiseExitNode) out.put("advertise_exit_node", true)
            }
        }
        return out
    }

    /**
     * Outbound TLS for the SSTP/MASQUE endpoints: TLS is the
     * transport itself, so it is always enabled; the CA and client
     * certificate fields are PEM line arrays like the core expects.
     */
    private fun clientTls(s: VpnSettings): JSONObject {
        val tls = JSONObject().put("enabled", true)
        if (s.tlsServerName.isNotBlank())
            tls.put("server_name", s.tlsServerName.trim())
        if (s.insecure) tls.put("insecure", true)
        pemLines(s.ca)?.let { tls.put("certificate", it) }
        pemLines(s.clientCert)?.let { tls.put("client_certificate", it) }
        pemLines(s.clientKey)?.let { tls.put("client_key", it) }
        return tls
    }

    /** Read form settings back from a stored endpoint node (pencil edit). */
    fun settingsOf(node: Node): VpnSettings {
        val ep = JSONObject(node.outbound).optJSONObject("_endpoint") ?: JSONObject()
        val kind = ep.optString("type", node.kind)
        val tls = ep.optJSONObject("tls") ?: JSONObject()
        val wrap = tls.optJSONObject("control_wrap") ?: JSONObject()
        /**
         * OpenVPN may carry a servers list (multi-remote .ovpn); the form
         * edits the first remote and saving keeps only that one.
         */
        val firstRemote = ep.optJSONArray("servers")?.optJSONObject(0)
        val peer = ep.optJSONArray("peers")?.optJSONObject(0)
        val server =
            ep.optString("server").ifBlank { firstRemote?.optString("server").orEmpty() }
                .ifBlank { peer?.optString("address").orEmpty() }
        val port =
            ep.optInt("server_port").takeIf { it > 0 }
                ?: firstRemote?.optInt("server_port")?.takeIf { it > 0 }
                ?: peer?.optInt("port")?.takeIf { it > 0 }
        return VpnSettings(
            protocol = kind,
            server = server,
            port = port?.takeIf { it != defaultPort(kind) }?.toString().orEmpty(),
            flavor = ep.optString("flavor", "anyconnect").ifBlank { "anyconnect" },
            network =
                ep.optString("network")
                    .ifBlank { firstRemote?.optString("network").orEmpty() }
                    .removeSuffix("4")
                    .removeSuffix("6")
                    .ifBlank { "udp" },
            username = ep.optString("username"),
            password = ep.optString("password"),
            authGroup = ep.optString("auth_group"),
            remoteId = ep.optString("remote_id"),
            localId = ep.optString("local_id"),
            preSharedKey =
                ep.optString("pre_shared_key")
                    .ifBlank { peer?.optString("pre_shared_key").orEmpty() },
            ca =
                pemText(
                    tls.opt("certificate_authority") ?: tls.opt("certificate")
                        ?: ep.opt("certificate")
                ),
            clientCert = pemText(tls.opt("client_certificate") ?: ep.opt("client_certificate")),
            clientKey = pemText(tls.opt("client_key") ?: ep.opt("client_key")),
            tlsKey = pemText(wrap.opt("key")),
            tlsKeyType = wrap.optString("type", "tls_crypt").ifBlank { "tls_crypt" },
            tlsKeyDirection = wrap.optString("direction"),
            cipher =
                when (val dc = ep.opt("data_ciphers")) {
                    is JSONArray ->
                        List(dc.length()) { dc.optString(it) }
                            .filter { it.isNotBlank() }.joinToString(":")
                    is String -> dc
                    else -> ep.optString("cipher")
                },
            cipherFallback = ep.optString("data_ciphers_fallback"),
            explicitExitNotify = ep.optInt("explicit_exit_notify"),
            remoteCertTls = tls.optString("remote_certificate_tls"),
            auth = ep.optString("auth"),
            insecure = tls.optBoolean("insecure"),
            privateKey = ep.optString("private_key"),
            addresses =
                ep.optJSONArray("address")?.let { arr ->
                    List(arr.length()) { arr.optString(it) }.joinToString(", ")
                }.orEmpty(),
            peerPublicKey = peer?.optString("public_key").orEmpty(),
            allowedIps =
                peer?.optJSONArray("allowed_ips")?.let { arr ->
                    List(arr.length()) { arr.optString(it) }.joinToString(", ")
                }?.ifBlank { "0.0.0.0/0, ::/0" } ?: "0.0.0.0/0, ::/0",
            mtu = ep.optInt("mtu").takeIf { it > 0 }?.toString().orEmpty(),
            keepalive =
                peer?.optInt("persistent_keepalive_interval")?.takeIf { it > 0 }
                    ?.toString().orEmpty(),
            host = ep.optString("host"),
            identity = ep.optString("identity"),
            authMethods =
                ep.optJSONArray("auth_methods")?.let { arr ->
                    List(arr.length()) { arr.optString(it) }.joinToString(", ")
                }.orEmpty(),
            mppe = ep.optBoolean("mppe"),
            tlsServerName = tls.optString("server_name"),
            path = ep.optString("path"),
            httpVersion =
                ep.optInt("version").takeIf { it in 1..3 }?.toString() ?: "3",
            disableVersionFallback = ep.optBoolean("disable_version_fallback"),
            advertiseRoutes =
                ep.optJSONArray("advertise_routes")?.let { arr ->
                    List(arr.length()) { arr.optString(it) }.joinToString(", ")
                }.orEmpty(),
            authKey = ep.optString("auth_key"),
            controlUrl = ep.optString("control_url"),
            hostname = ep.optString("hostname"),
            ephemeral = ep.optBoolean("ephemeral"),
            acceptRoutes = ep.optBoolean("accept_routes"),
            exitNode = ep.optString("exit_node"),
            exitNodeAllowLan = ep.optBoolean("exit_node_allow_lan_access"),
            advertiseExitNode = ep.optBoolean("advertise_exit_node"),
            stateDirectory = ep.optString("state_directory"),
        )
    }

    private fun endpointOf(node: Node): JSONObject {
        val wrapped = JSONObject(node.outbound)
        return wrapped.optJSONObject("_endpoint") ?: wrapped
    }

    /**
     * An OpenVPN profile imported from an auth-user-pass .ovpn (or made
     * in the form) without credentials and without a client
     * certificate cannot authenticate until the user types a username
     * and password; the connect button asks for them first.
     */
    fun needsCredentials(node: Node): Boolean {
        if (node.kind != "openvpn-client") return false
        val ep = endpointOf(node)
        if (ep.optString("mode") == "static_key") return false
        if (ep.optString("username").isNotBlank() &&
            ep.optString("password").isNotEmpty()
        )
            return false
        val tls = ep.optJSONObject("tls") ?: JSONObject()
        val clientCert = tls.opt("client_certificate")
        val hasClientCert =
            when (clientCert) {
                is JSONArray -> clientCert.length() > 0
                is String -> clientCert.isNotBlank()
                else -> false
            }
        return !hasClientCert
    }

    fun usernameOf(node: Node): String = endpointOf(node).optString("username")

    fun passwordOf(node: Node): String = endpointOf(node).optString("password")

    /**
     * Same node with username/password set on its endpoint; every
     * other imported field (data ciphers, certificates, tls-crypt,
     * timers) is kept exactly as imported.
     */
    fun withCredentials(node: Node, username: String, password: String): Node {
        val wrapped = JSONObject(node.outbound)
        val ep = wrapped.optJSONObject("_endpoint") ?: wrapped
        ep.put("username", username.trim()).put("password", password)
        return node.copy(outbound = wrapped.toString())
    }

    fun endpointJson(node: Node): String = endpointOf(node).toString()

    /* ---- Content detection for File/Text import ---- */

    /** Translated label key for a detected format, or null. */
    fun detectedLabel(text: String): String? =
        when {
            WireGuardConf.isAmneziaWG(text) -> "AmneziaWG configuration detected"
            WireGuardConf.isWireGuard(text) -> "WireGuard configuration detected"
            isOpenVpn(text) -> "OpenVPN profile detected"
            isStrongSwan(text) -> "IKEv2 profile detected"
            isMobileConfig(text) -> "IKEv2 profile detected"
            isAnyConnectProfile(text) -> "OpenConnect profile detected"
            else -> null
        }

    fun isOpenVpn(text: String): Boolean {
        var remote = false
        var marker = false
        for (raw in text.lineSequence()) {
            val line = raw.trim()
            when {
                line.startsWith("remote ") || line.startsWith("remote\t") -> remote = true
                line == "client" || line.startsWith("dev tun") || line.startsWith("dev-node") ||
                    line == "<ca>" || line.startsWith("auth-user-pass") ||
                    line.startsWith("proto ") || line.startsWith("tls-client") -> marker = true
            }
            if (remote && marker) return true
        }
        return false
    }

    fun isStrongSwan(text: String): Boolean {
        val trimmed = text.trim()
        if (!trimmed.startsWith("{")) return false
        val json = runCatching { JSONObject(trimmed) }.getOrNull() ?: return false
        return json.optString("type").startsWith("ikev2") &&
            json.optJSONObject("remote")?.optString("addr").orEmpty().isNotBlank()
    }

    fun isMobileConfig(text: String): Boolean =
        text.contains("<plist") && text.contains("RemoteAddress") &&
            (text.contains("IKEv2") || text.contains("VPNType"))

    fun isAnyConnectProfile(text: String): Boolean =
        text.contains("<AnyConnectProfile") && text.contains("<HostAddress>")

    /**
     * Convert a detected VPN profile file to a sing-box config holding
     * one endpoint. Returns null when the text is not one of these
     * formats (the core parser then handles it); throws ImportError
     * with a translatable message when it is detected but unusable.
     */
    fun convert(text: String, name: String = ""): String? {
        val endpoint =
            when {
                isOpenVpn(text) -> openVpnEndpoint(text, name)
                isStrongSwan(text) -> strongSwanEndpoint(text, name)
                isMobileConfig(text) -> mobileConfigEndpoint(text, name)
                isAnyConnectProfile(text) -> anyConnectEndpoint(text, name)
                else -> return null
            }
        return JSONObject().put("endpoints", JSONArray().put(endpoint)).toString()
    }

    /* ---- OpenVPN .ovpn ---- */

    private fun openVpnEndpoint(text: String, name: String): JSONObject {
        val blocks = mutableMapOf<String, String>()
        val directives = mutableListOf<List<String>>()
        var block: String? = null
        val body = StringBuilder()
        for (raw in text.removePrefix("\uFEFF").lines()) {
            val line = raw.trim()
            val open = Regex("<([a-zA-Z0-9-]+)>").matchEntire(line)?.groupValues?.get(1)
            val close = Regex("</([a-zA-Z0-9-]+)>").matchEntire(line)?.groupValues?.get(1)
            when {
                block != null && close != null && close.equals(block, true) -> {
                    blocks[block.lowercase()] = body.toString().trim()
                    block = null
                    body.clear()
                }
                block != null -> body.appendLine(raw.trimEnd())
                open != null -> {
                    block = open
                    body.clear()
                }
                line.isEmpty() || line.startsWith("#") || line.startsWith(";") -> Unit
                else -> directives += splitDirective(line)
            }
        }
        if (block != null) throw ImportError(INVALID_OVPN)
        fun values(key: String) = directives.filter { it.firstOrNull() == key }
        fun one(key: String) = values(key).lastOrNull()?.getOrNull(1).orEmpty()
        if (directives.any { it.firstOrNull() in setOf("up", "down", "plugin", "route-up", "ipchange", "learn-address", "client-connect", "tls-verify") })
            throw ImportError(HOOKS_OVPN)
        if (one("dev").startsWith("tap")) throw ImportError(INVALID_OVPN)

        val remotes = values("remote")
        if (remotes.isEmpty()) throw ImportError(INVALID_OVPN)
        val defaultProto = protoName(one("proto")).ifBlank { "udp" }
        val servers =
            remotes.map { parts ->
                val host = parts.getOrNull(1).orEmpty()
                if (host.isBlank()) throw ImportError(INVALID_OVPN)
                val port = parts.getOrNull(2)?.toIntOrNull() ?: 1194
                if (port !in 1..65535) throw ImportError(INVALID_OVPN)
                Triple(host, port, protoName(parts.getOrNull(3).orEmpty()).ifBlank { defaultProto })
            }

        /*
         * External certificate files cannot be read from a picked
         * profile; only inline blocks travel with the file.
         */
        for (key in listOf("ca", "cert", "key", "tls-auth", "tls-crypt", "tls-crypt-v2", "pkcs12", "secret"))
            if (values(key).any { it.getOrNull(1).orEmpty().isNotBlank() } &&
                blocks[key] == null
            )
                throw ImportError(EXTERNAL_OVPN)

        val out =
            JSONObject()
                .put("type", "openvpn-client")
                .put(
                    "tag",
                    cleanName(name, servers.first().first.ifBlank { "OpenVPN" }),
                )
        if (servers.size == 1) {
            val (host, port, proto) = servers.first()
            out.put("server", host).put("server_port", port)
            if (proto != "udp") out.put("network", proto)
        } else {
            out.put(
                "servers",
                JSONArray(
                    servers.map { (host, port, proto) ->
                        JSONObject()
                            .put("server", host)
                            .put("server_port", port)
                            .put("network", proto)
                    }
                ),
            )
            if (values("remote-random").isNotEmpty()) out.put("remote_random", true)
        }

        val credentials = blocks["auth-user-pass"]?.lines()?.map { it.trim() }.orEmpty()
        if (credentials.isNotEmpty() && credentials[0].isNotBlank())
            out.put("username", credentials[0])
        if (credentials.size > 1 && credentials[1].isNotBlank())
            out.put("password", credentials[1])

        if (blocks["secret"] != null) {
            out.put("mode", "static_key")
            pemLines(blocks.getValue("secret"))?.let { out.put("static_key", it) }
            keyDirection(one("key-direction"))?.let { out.put("key_direction", it) }
            if (one("cipher").isNotBlank()) out.put("cipher", one("cipher"))
            if (one("auth").isNotBlank()) out.put("auth", one("auth"))
            return out
        }

        /**
         * Data ciphers: a TLS-mode endpoint must use data_ciphers /
         * data_ciphers_fallback. The core rejects a bare "cipher" in
         * TLS mode (static_key only), so an .ovpn with the common
         * "cipher AES-256-CBC" line failed to import. The negotiated
         * list often arrives as "setenv opt data-ciphers ..." and the
         * "cipher" line is its fallback.
         */
        fun optValue(key: String) =
            directives.lastOrNull {
                it.size > 3 && it[0] == "setenv" && it[1] == "opt" && it[2] == key
            }?.getOrNull(3).orEmpty()
        val cipherLine = one("cipher").ifBlank { optValue("cipher") }
        val dataCiphers =
            one("data-ciphers").ifBlank { optValue("data-ciphers") }
                // ncp-ciphers is the pre-2.5 name providers such as
                // Windscribe still ship for the same negotiated list.
                .ifBlank { one("ncp-ciphers") }
                .ifBlank { optValue("ncp-ciphers") }
                .split(':').map { it.trim() }
                .filter { it.isNotEmpty() }.distinct()
        if (dataCiphers.isNotEmpty())
            out.put("data_ciphers", JSONArray(dataCiphers))
        else if (cipherLine.isNotBlank())
            out.put("data_ciphers", JSONArray(listOf(cipherLine)))
        val cipherFallback =
            one("data-ciphers-fallback")
                .ifBlank { optValue("data-ciphers-fallback") }
                .ifBlank { cipherLine }
        if (cipherFallback.isNotBlank())
            out.put("data_ciphers_fallback", cipherFallback)
        if (one("auth").isNotBlank()) out.put("auth", one("auth"))
        val compress = one("compress")
        if (compress.isNotBlank()) out.put("compression", compress)
        if (values("comp-lzo").isNotEmpty())
            out.put("compression_lzo", one("comp-lzo").ifBlank { "yes" })
        one("tun-mtu").toIntOrNull()?.takeIf { it in 576..9000 }?.let { out.put("mtu", it) }
        one("fragment").toIntOrNull()?.takeIf { it > 0 }?.let { out.put("fragment", it) }
        one("mssfix").toIntOrNull()?.takeIf { it > 0 }?.let { out.put("mss_fix", it) }
        one("ping").toIntOrNull()?.takeIf { it > 0 }?.let { out.put("ping_interval", "${it}s") }
        one("ping-restart").toIntOrNull()?.takeIf { it > 0 }
            ?.let { out.put("ping_restart", "${it}s") }
        one("reneg-sec").toIntOrNull()?.let {
            if (it == 0) out.put("renegotiate_disabled", true)
            else if (it > 0) out.put("renegotiate_interval", "${it}s")
        }
        one("explicit-exit-notify").toIntOrNull()?.takeIf { it > 0 }
            ?.let { out.put("explicit_exit_notify", it) }
        if (values("redirect-gateway").isNotEmpty()) {
            out.put("redirect_gateway", true)
            val flags = values("redirect-gateway").last().drop(1)
            if (flags.isNotEmpty()) out.put("redirect_gateway_flags", JSONArray(flags))
        }

        val tls = JSONObject()
        pemLines(blocks["ca"].orEmpty())?.let { tls.put("certificate", it) }
        pemLines(blocks["cert"].orEmpty())?.let { tls.put("client_certificate", it) }
        pemLines(blocks["key"].orEmpty())?.let { tls.put("client_key", it) }
        val verifyName = values("verify-x509-name").lastOrNull()
        if (verifyName != null && verifyName.size > 1) {
            tls.put("server_name", verifyName[1])
            when (verifyName.getOrNull(2)) {
                "subject" -> tls.put("server_name_type", "subject")
                "name" -> tls.put("server_name_type", "name")
                "name-prefix" -> tls.put("server_name_type", "name-prefix")
            }
        }
        when (one("remote-cert-tls")) {
            "server", "client", "none" -> tls.put("remote_certificate_tls", one("remote-cert-tls"))
        }
        val wrapType =
            when {
                blocks["tls-crypt-v2"] != null -> "tls-crypt-v2" to "tls_crypt_v2"
                blocks["tls-crypt"] != null -> "tls-crypt" to "tls_crypt"
                blocks["tls-auth"] != null -> "tls-auth" to "tls_auth"
                else -> null
            }
        if (wrapType != null) {
            val wrap =
                JSONObject()
                    .put("type", wrapType.second)
                    .put("key", pemLines(blocks.getValue(wrapType.first)) ?: JSONArray())
            if (wrapType.second == "tls_auth")
                keyDirection(
                        values("tls-auth").lastOrNull()?.getOrNull(2).orEmpty()
                            .ifBlank { one("key-direction") }
                    )
                    ?.let { wrap.put("direction", it) }
            tls.put("control_wrap", wrap)
        }
        out.put("tls", tls)
        return out
    }

    private fun splitDirective(line: String): List<String> {
        val parts = mutableListOf<String>()
        val current = StringBuilder()
        var quote: Char? = null
        for (c in line) {
            when {
                quote != null && c == quote -> quote = null
                quote == null && (c == '"' || c == '\'') -> quote = c
                quote == null && c.isWhitespace() -> {
                    if (current.isNotEmpty()) {
                        parts += current.toString()
                        current.clear()
                    }
                }
                else -> current.append(c)
            }
        }
        if (current.isNotEmpty()) parts += current.toString()
        if (parts.isNotEmpty()) parts[0] = parts[0].lowercase().removePrefix("--")
        return parts
    }

    private fun protoName(value: String): String =
        when (value.lowercase()) {
            "udp", "udp4", "udp6" -> "udp"
            "tcp", "tcp4", "tcp6", "tcp-client" -> "tcp"
            else -> ""
        }

    private fun keyDirection(value: String): String? =
        when (value.trim()) {
            "0" -> "server"
            "1" -> "client"
            else -> null
        }

    /* ---- strongSwan .sswan (IKEv2) ---- */

    private fun strongSwanEndpoint(text: String, name: String): JSONObject {
        val json =
            runCatching { JSONObject(text.trim()) }.getOrNull()
                ?: throw ImportError(INVALID_PROFILE)
        val remote = json.optJSONObject("remote") ?: throw ImportError(INVALID_PROFILE)
        val server = remote.optString("addr").trim()
        if (server.isBlank()) throw ImportError(INVALID_PROFILE)
        val local = json.optJSONObject("local") ?: JSONObject()
        val out =
            JSONObject()
                .put("type", "ikev2-client")
                .put("tag", cleanName(name.ifBlank { json.optString("name") }, server))
                .put("server", server)
        remote.optInt("port").takeIf { it in 1..65535 && it != 500 }
            ?.let { out.put("server_port", it) }
        if (remote.optString("id").isNotBlank()) out.put("remote_id", remote.optString("id"))
        if (local.optString("id").isNotBlank()) out.put("local_id", local.optString("id"))
        if (local.optString("eap_id").isNotBlank())
            out.put("username", local.optString("eap_id"))
        // strongSwan 2.5.3+ may carry the EAP password as shared_secret.
        if (local.optString("shared_secret").isNotEmpty())
            out.put("password", local.optString("shared_secret"))
        derToPem(remote.optString("cert"))?.let { out.put("certificate", it) }
        json.optInt("mtu").takeIf { it in 576..9000 }?.let { out.put("mtu", it) }
        return out
    }

    // strongSwan stores the CA as base64 DER; the core wants PEM lines.
    private fun derToPem(value: String): JSONArray? {
        val compact = value.filterNot { it.isWhitespace() }
        if (compact.isEmpty()) return null
        if (compact.contains("-----")) return pemLines(value)
        runCatching { Base64.getDecoder().decode(compact) }.getOrElse { return null }
        val lines = mutableListOf("-----BEGIN CERTIFICATE-----")
        lines += compact.chunked(64)
        lines += "-----END CERTIFICATE-----"
        return JSONArray(lines)
    }

    /* ---- Apple .mobileconfig (IKEv2) ---- */

    private fun mobileConfigEndpoint(text: String, name: String): JSONObject {
        fun value(key: String): String {
            val match =
                Regex(
                        "<key>\\s*" + Regex.escape(key) +
                            "\\s*</key>\\s*<(?:string|integer)>([^<]*)</(?:string|integer)>"
                    )
                    .find(text)
            return match?.groupValues?.get(1)?.trim().orEmpty()
                .replace("&amp;", "&")
                .replace("&lt;", "<")
                .replace("&gt;", ">")
        }
        val server = value("RemoteAddress")
        if (server.isBlank()) throw ImportError(INVALID_PROFILE)
        val out =
            JSONObject()
                .put("type", "ikev2-client")
                .put(
                    "tag",
                    cleanName(
                        name.ifBlank { value("UserDefinedName") },
                        server,
                    ),
                )
                .put("server", server)
        if (value("RemoteIdentifier").isNotBlank())
            out.put("remote_id", value("RemoteIdentifier"))
        if (value("LocalIdentifier").isNotBlank())
            out.put("local_id", value("LocalIdentifier"))
        if (value("AuthName").isNotBlank()) out.put("username", value("AuthName"))
        if (value("AuthPassword").isNotEmpty()) out.put("password", value("AuthPassword"))
        if (value("SharedSecret").isNotEmpty())
            out.put("pre_shared_key", value("SharedSecret"))
        return out
    }

    /* ---- AnyConnect XML profile (OpenConnect) ---- */

    private fun anyConnectEndpoint(text: String, name: String): JSONObject {
        fun tagValue(tag: String, within: String = text): String =
            Regex("<" + tag + ">([^<]*)</" + tag + ">")
                .find(within)
                ?.groupValues
                ?.get(1)
                ?.trim()
                .orEmpty()
                .replace("&amp;", "&")
        val host = tagValue("HostAddress")
        if (host.isBlank()) throw ImportError(INVALID_PROFILE)
        val out =
            JSONObject()
                .put("type", "openconnect")
                .put("tag", cleanName(name.ifBlank { tagValue("HostName") }, host))
                .put("server", host)
                .put("flavor", "anyconnect")
        if (tagValue("UserGroup").isNotBlank())
            out.put("auth_group", tagValue("UserGroup"))
        if (tagValue("DefaultUser").isNotBlank())
            out.put("username", tagValue("DefaultUser"))
        return out
    }
}
