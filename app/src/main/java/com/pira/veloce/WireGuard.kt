/**
 * WireGuard / AmneziaWG .conf (wg-quick INI) import: parse
 * [Interface]/[Device]/[Peer] and convert to a sing-box wireguard or
 * awg endpoint config for the core parser. A file carrying any
 * AmneziaWG obfuscation key (Jc, S1, H1, I1, HeaderProtectionKey,
 * RandomTrailers, ...) imports as AmneziaWG with every value kept;
 * a plain file stays WireGuard.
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
        "Invalid WireGuard/AmneziaWG configuration. Check PrivateKey, Address, PublicKey and Endpoint."
    const val HOOKS = "WireGuard shell hooks (PreUp/PostUp) are not supported."

    private val hooks = setOf("preup", "postup", "predown", "postdown")
    private val section = Regex("""\[\s*([A-Za-z]+)\s*]""")

    fun isWireGuard(text: String): Boolean =
        text.lineSequence().any {
            section.matchEntire(it.trim())?.groupValues?.get(1)?.equals("interface", true) == true
        }

    /*
     * AmneziaWG .conf keys (normalized: lowercase, no spaces, "_" or
     * "-") mapped to the core's awg endpoint fields. Jc/Jmin/Jmax,
     * S1-S4, H1-H4 and I1-I5 are AmneziaWG 1.x/2.0; HeaderProtectionKey,
     * ContentPaddingAddition and the timers are 3.0; RandomTrailers and
     * DisableCookies are 3.1. Ip/Id/Ib are the masquerade fields.
     */
    private val awgInts =
        mapOf(
            "jc" to "jc", "jmin" to "jmin", "jmax" to "jmax",
            "s1" to "s1", "s2" to "s2", "s3" to "s3", "s4" to "s4",
        )
    private val awgRanges =
        mapOf(
            "h1" to "h1", "h2" to "h2", "h3" to "h3", "h4" to "h4",
            "contentpaddingaddition" to "content_padding_addition",
            "rekeyaftertime" to "rekey_after_time",
            "rekeytimeout" to "rekey_timeout",
            "rejectaftertime" to "reject_after_time",
            "keepalivetimeout" to "keepalive_timeout",
            "maxhandshakeattempts" to "max_handshake_attempts",
        )
    private val awgStrings =
        mapOf(
            "i1" to "i1", "i2" to "i2", "i3" to "i3", "i4" to "i4", "i5" to "i5",
            "ip" to "ip", "id" to "id", "ib" to "ib",
        )
    private val awgBools =
        mapOf("randomtrailers" to "random_trailers", "disablecookies" to "disable_cookies")
    private val awgKeys =
        awgInts.keys + awgRanges.keys + awgStrings.keys + awgBools.keys + "headerprotectionkey"

    private fun normKey(key: String) =
        key.trim().lowercase().replace(" ", "").replace("_", "").replace("-", "")

    /** True when the .conf carries any AmneziaWG obfuscation key. */
    fun isAmneziaWG(text: String): Boolean {
        var inIface = false
        for (rawLine in text.removePrefix("\uFEFF").lines()) {
            val line = rawLine.trim()
            val header = section.matchEntire(line)
            if (header != null) {
                inIface = header.groupValues[1].lowercase() in setOf("interface", "device")
                continue
            }
            if (!inIface) continue
            val eq = line.indexOf('=')
            if (eq > 0 && normKey(line.substring(0, eq)) in awgKeys) return true
        }
        return false
    }

    /**
     * Convert a .conf document to a sing-box config JSON string holding one
     * wireguard endpoint, or one awg endpoint when the file carries
     * AmneziaWG keys. Interface DNS entries become UDP DNS servers
     * detouring through the endpoint, so they survive as node dependencies.
     * Shell hooks are rejected; Table/SaveConfig/FwMark are ignored because
     * Android and the core own interface setup. AmneziaWG 3.x may put its
     * keys in a [Device] section instead of [Interface]; both are read.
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
        var commentName = ""
        for (rawLine in text.removePrefix("\uFEFF").lines()) {
            var line = rawLine.trim()
            if (line.startsWith("#") || line.startsWith(";")) {
                // Providers name the server in a "# Name = ..." comment.
                val named = Regex("""(?i)^[#;]\s*name\s*=\s*(.+)$""").matchEntire(line)
                if (named != null && commentName.isEmpty())
                    commentName = named.groupValues[1].trim()
                continue
            }
            if (line.isEmpty()) continue
            val comment = line.indexOf(" #")
            if (comment > 0) line = line.substring(0, comment).trim()
            val header = section.matchEntire(line)
            if (header != null) {
                current =
                    when (header.groupValues[1].lowercase()) {
                        // AmneziaWG 3.x moves obfuscation into [Device];
                        // it describes the same device as [Interface].
                        "interface", "device" -> iface
                        "peer" -> mutableMapOf<String, MutableList<String>>().also { peers += it }
                        else -> throw ImportError(INVALID)
                    }
                continue
            }
            val eq = line.indexOf('=')
            val target = current ?: throw ImportError(INVALID)
            if (eq <= 0) throw ImportError(INVALID)
            val key = normKey(line.substring(0, eq))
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
        val awg = awgBlock(iface)
        val amnezia = awg != null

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
            // The awg endpoint spells it preshared_key, wireguard pre_shared_key.
            if (psk.isNotEmpty())
                out.put(if (amnezia) "preshared_key" else "pre_shared_key", key(psk))
            val endpoint = peer.one("endpoint")
            if (endpoint.isNotEmpty()) {
                val (host, port) = endpoint(endpoint)
                if (firstHost.isEmpty()) firstHost = host
                out.put("address", host).put("port", port)
            }
            val keepalive = peer.one("persistentkeepalive")
            if (keepalive.isNotEmpty() && !keepalive.equals("off", true)) {
                /*
                 * AmneziaWG 3.x writes a range ("25-35"); the core takes a
                 * fixed interval, so the lower bound is used and the NAT
                 * mapping stays alive either way.
                 */
                val seconds =
                    keepalive.substringBefore('-').trim().toIntOrNull()
                        ?: throw ImportError(INVALID)
                if (keepalive.contains('-')) range(keepalive)
                if (seconds !in 0..65535) throw ImportError(INVALID)
                if (seconds > 0) out.put("persistent_keepalive_interval", seconds)
            }
            peerJson.put(out)
        }

        val tag =
            name.trim().take(60).ifBlank {
                commentName.take(60).ifBlank {
                    firstHost.ifBlank { if (amnezia) "AmneziaWG" else "WireGuard" }
                }
            }
        val endpoint =
            JSONObject()
                .put("type", if (amnezia) "awg" else "wireguard")
                .put("tag", tag)
                .put("address", JSONArray(addresses))
                .put("private_key", privateKey)
                .put("peers", peerJson)
        if (awg != null) endpoint.put("awg", awg)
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

    /*
     * The awg obfuscation block from the [Interface]/[Device] keys, or
     * null when the file is plain WireGuard. Values are validated here
     * so a bad file fails at import with a clear message instead of at
     * connect time inside the core.
     */
    private fun awgBlock(iface: Map<String, List<String>>): JSONObject? {
        fun one(key: String) = iface[key]?.lastOrNull().orEmpty()
        if (awgKeys.none { one(it).isNotEmpty() }) return null
        val out = JSONObject()
        for ((conf, field) in awgInts) {
            val value = one(conf)
            if (value.isEmpty()) continue
            val number = value.toIntOrNull() ?: throw ImportError(INVALID)
            if (number !in 0..65535) throw ImportError(INVALID)
            out.put(field, number)
        }
        val jmin = out.optInt("jmin", -1)
        val jmax = out.optInt("jmax", -1)
        if (jmin >= 0 && jmax >= 0 && jmax < jmin) throw ImportError(INVALID)
        for ((conf, field) in awgRanges) {
            val value = one(conf)
            if (value.isEmpty()) continue
            out.put(field, range(value))
        }
        // The four header values must not overlap each other.
        val headers =
            listOf("h1", "h2", "h3", "h4").mapNotNull { field ->
                out.optString(field).takeIf { it.isNotEmpty() }?.let { value ->
                    val parts = value.split('-').map { it.toLong() }
                    parts.first()..parts.last()
                }
            }
        for (i in headers.indices)
            for (j in i + 1 until headers.size)
                if (headers[i].first <= headers[j].last && headers[j].first <= headers[i].last)
                    throw ImportError(INVALID)
        for ((conf, field) in awgStrings) {
            val value = one(conf)
            if (value.isNotEmpty()) out.put(field, value)
        }
        for ((conf, field) in awgBools) {
            val value = one(conf)
            if (value.isEmpty()) continue
            out.put(
                field,
                when (value.lowercase()) {
                    "true", "on", "yes", "1", "enabled" -> true
                    "false", "off", "no", "0", "disabled" -> false
                    else -> throw ImportError(INVALID)
                },
            )
        }
        val headerKey = one("headerprotectionkey")
        if (headerKey.isNotEmpty()) out.put("header_protection_key", headerProtectionKey(headerKey))
        return out
    }

    /** A number or "min-max" range, kept as the string the core takes. */
    private fun range(value: String): String {
        val parts = value.split('-').map { it.trim() }
        if (parts.size !in 1..2) throw ImportError(INVALID)
        val numbers = parts.map { it.toLongOrNull() ?: throw ImportError(INVALID) }
        if (numbers.any { it !in 0..4294967295L }) throw ImportError(INVALID)
        if (numbers.size == 2 && numbers[1] < numbers[0]) throw ImportError(INVALID)
        return numbers.joinToString("-")
    }

    /*
     * The core wants the header protection key as 64 hex digits; .conf
     * files carry it base64 (what awg genkey emits) or hex. Both import.
     */
    private fun headerProtectionKey(value: String): String {
        if (Regex("^[0-9a-fA-F]{64}$").matches(value)) return value.lowercase()
        val decoded =
            try {
                Base64.getDecoder().decode(value)
            } catch (_: Exception) {
                throw ImportError(INVALID)
            }
        if (decoded.size != 32) throw ImportError(INVALID)
        return decoded.joinToString("") { "%02x".format(it) }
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
