/**
 * WireGuard .conf (wg-quick INI) import: parse [Interface]/[Peer] and
 * convert to a sing-box wireguard endpoint config for the core parser.
 */
package com.pira.veloce

import java.security.MessageDigest
import java.util.Base64
import org.json.JSONArray
import org.json.JSONObject

/** Import failure whose message is a translatable UI string. */
class ImportError(message: String) : Exception(message)

/** Parses wg-quick .conf files into endpoint configs. */
object WireGuardConf {
    const val INVALID =
        "Invalid WireGuard configuration. Check PrivateKey, Address, PublicKey and Endpoint."
    const val HOOKS = "WireGuard shell hooks (PreUp/PostUp) are not supported."

    private val hooks = setOf("preup", "postup", "predown", "postdown")
    private val section = Regex("""\[\s*([A-Za-z]+)\s*]""")

    fun isWireGuard(text: String): Boolean =
        text.lineSequence().any {
            section.matchEntire(it.trim())?.groupValues?.get(1)?.equals("interface", true) == true
        }

    /**
     * Convert a .conf document to a sing-box config JSON string holding one
     * wireguard endpoint. Interface DNS entries become UDP DNS servers
     * detouring through the endpoint, so they survive as node dependencies.
     * Shell hooks are rejected; Table/SaveConfig/FwMark are ignored because
     * Android and the core own interface setup.
     */
    fun convert(text: String, name: String = "", includeDns: Boolean = true): String {
        try {
            return build(text, name, includeDns)
        } catch (e: ImportError) {
            throw e
        } catch (_: Exception) {
            throw ImportError(INVALID)
        }
    }

    private fun build(text: String, name: String, includeDns: Boolean): String {
        val iface = mutableMapOf<String, MutableList<String>>()
        val peers = mutableListOf<MutableMap<String, MutableList<String>>>()
        var current: MutableMap<String, MutableList<String>>? = null
        for (rawLine in text.removePrefix("\uFEFF").lines()) {
            var line = rawLine.trim()
            if (line.isEmpty() || line.startsWith("#") || line.startsWith(";")) continue
            val comment = line.indexOf(" #")
            if (comment > 0) line = line.substring(0, comment).trim()
            val header = section.matchEntire(line)
            if (header != null) {
                current =
                    when (header.groupValues[1].lowercase()) {
                        "interface" -> iface
                        "peer" -> mutableMapOf<String, MutableList<String>>().also { peers += it }
                        else -> throw ImportError(INVALID)
                    }
                continue
            }
            val eq = line.indexOf('=')
            val target = current ?: throw ImportError(INVALID)
            if (eq <= 0) throw ImportError(INVALID)
            val key = line.substring(0, eq).trim().lowercase().replace(" ", "")
            val value = line.substring(eq + 1).trim()
            if (key in hooks) throw ImportError(HOOKS)
            if (value.isNotEmpty()) target.getOrPut(key) { mutableListOf() } += value
        }

        fun Map<String, List<String>>.one(key: String) = this[key]?.lastOrNull().orEmpty()
        fun Map<String, List<String>>.list(key: String) =
            this[key].orEmpty().flatMap { it.split(',') }.map { it.trim() }.filter {
                it.isNotEmpty()
            }

        val privateKey = key(iface.one("privatekey"))
        val addresses = iface.list("address").map { cidr(it) }.distinct()
        if (addresses.isEmpty() || peers.isEmpty()) throw ImportError(INVALID)

        val peerJson = JSONArray()
        var firstHost = ""
        for (peer in peers) {
            val out =
                JSONObject()
                    .put("public_key", key(peer.one("publickey")))
                    .put(
                        "allowed_ips",
                        JSONArray(
                            peer.list("allowedips")
                                .map { cidr(it) }
                                .distinct()
                                .ifEmpty { listOf("0.0.0.0/0", "::/0") }
                        ),
                    )
            val psk = peer.one("presharedkey")
            if (psk.isNotEmpty()) out.put("pre_shared_key", key(psk))
            val endpoint = peer.one("endpoint")
            if (endpoint.isNotEmpty()) {
                val (host, port) = endpoint(endpoint)
                if (firstHost.isEmpty()) firstHost = host
                out.put("address", host).put("port", port)
            }
            val keepalive = peer.one("persistentkeepalive")
            if (keepalive.isNotEmpty()) {
                val seconds = keepalive.toIntOrNull() ?: throw ImportError(INVALID)
                if (seconds !in 0..65535) throw ImportError(INVALID)
                if (seconds > 0) out.put("persistent_keepalive_interval", seconds)
            }
            peerJson.put(out)
        }

        val tag = name.trim().take(60).ifBlank { firstHost.ifBlank { "WireGuard" } }
        val endpoint =
            JSONObject()
                .put("type", "wireguard")
                .put("tag", tag)
                .put("address", JSONArray(addresses))
                .put("private_key", privateKey)
                .put("peers", peerJson)
        val mtu = iface.one("mtu")
        if (mtu.isNotEmpty()) {
            val value = mtu.toIntOrNull() ?: throw ImportError(INVALID)
            if (value !in 576..9000) throw ImportError(INVALID)
            endpoint.put("mtu", value)
        }
        val listen = iface.one("listenport")
        if (listen.isNotEmpty()) {
            val value = listen.toIntOrNull() ?: throw ImportError(INVALID)
            if (value !in 0..65535) throw ImportError(INVALID)
            if (value > 0) endpoint.put("listen_port", value)
        }

        val config = JSONObject().put("endpoints", JSONArray().put(endpoint))
        // DNS may mix server IPs with search domains; only IPs become servers.
        val dns = iface.list("dns").filter { isIp(it) }.distinct()
        if (includeDns && dns.isNotEmpty()) {
            val suffix =
                MessageDigest.getInstance("SHA-256")
                    .digest((dns.joinToString(",") + peers.first().one("publickey")).toByteArray())
                    .joinToString("") { "%02x".format(it) }
                    .take(8)
            val servers = JSONArray()
            dns.forEachIndexed { i, ip ->
                servers.put(
                    JSONObject()
                        .put("type", "udp")
                        .put("tag", "wg-dns-$suffix-$i")
                        .put("server", ip)
                        .put("server_port", 53)
                        .put("detour", tag)
                )
            }
            config.put("dns", JSONObject().put("servers", servers))
        }
        return config.toString()
    }

    private fun key(value: String): String {
        val decoded =
            try {
                Base64.getDecoder().decode(value)
            } catch (_: Exception) {
                throw ImportError(INVALID)
            }
        if (decoded.size != 32) throw ImportError(INVALID)
        return value
    }

    private fun isIp(value: String): Boolean {
        if (value.contains(':'))
            return value.all { it in "0123456789abcdefABCDEF:." } && !value.contains(":::")
        val parts = value.split('.')
        return parts.size == 4 &&
            parts.all { part ->
                part.isNotEmpty() &&
                    part.all { it.isDigit() } &&
                    (part.toIntOrNull() ?: 256) in 0..255
            }
    }

    private fun cidr(value: String): String {
        val ip = value.substringBefore('/').trim()
        if (!isIp(ip)) throw ImportError(INVALID)
        val max = if (ip.contains(':')) 128 else 32
        val prefix =
            if ('/' in value) value.substringAfter('/').trim().toIntOrNull()
            else max
        if (prefix == null || prefix !in 0..max) throw ImportError(INVALID)
        return "$ip/$prefix"
    }

    private fun endpoint(value: String): Pair<String, Int> {
        val host: String
        val portText: String
        if (value.startsWith("[")) {
            val close = value.indexOf(']')
            if (close <= 1 || value.getOrNull(close + 1) != ':') throw ImportError(INVALID)
            host = value.substring(1, close)
            portText = value.substring(close + 2)
            if (!isIp(host)) throw ImportError(INVALID)
        } else {
            val colon = value.lastIndexOf(':')
            if (colon <= 0 || value.indexOf(':') != colon) throw ImportError(INVALID)
            host = value.substring(0, colon)
            portText = value.substring(colon + 1)
            if (host.any { it.isWhitespace() || it == '/' || it == '[' || it == ']' })
                throw ImportError(INVALID)
        }
        val port = portText.toIntOrNull() ?: throw ImportError(INVALID)
        if (port !in 1..65535) throw ImportError(INVALID)
        return host to port
    }
}
