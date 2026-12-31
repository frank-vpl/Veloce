/**
 * Smart DNS (`dns://`) profiles, ported from Veloce Desktop.
 *
 * A Smart DNS profile is DNS-only: traffic itself goes direct and
 * only name resolution is sent to the chosen resolver
 * (https/h3/tls/quic/tcp/udp). Authenticated DoH paths act as
 * per-subscription credentials, so they are never logged or put
 * in error messages.
 */
package com.pira.veloce

import java.net.URI
import java.net.URLDecoder
import java.security.MessageDigest
import java.util.Base64
import org.json.JSONObject

object SmartDns {
    val TRANSPORTS = setOf("https", "h3", "tls", "quic", "tcp", "udp")

    /** Known public resolvers blocked on 443/853 in Smart DNS mode. */
    val ANTI_BYPASS =
        listOf(
            "8.8.8.8", "8.8.4.4", "2001:4860:4860::8888", "2001:4860:4860::8844",
            "1.1.1.1", "1.0.0.1", "1.1.1.2", "1.0.0.2",
            "2606:4700:4700::1111", "2606:4700:4700::1001",
            "2606:4700:4700::1112", "2606:4700:4700::1002",
            "9.9.9.9", "149.112.112.112", "9.9.9.11", "149.112.112.11",
            "2620:fe::fe", "2620:fe::9",
            "94.140.14.14", "94.140.15.15", "2a10:50c0::ad1:ff", "2a10:50c0::ad2:ff",
            "208.67.222.222", "208.67.220.220",
        )

    fun isSmartDns(node: Node): Boolean = node.kind == "smartdns"

    private fun decode(value: String): String =
        runCatching { URLDecoder.decode(value, "UTF-8") }.getOrDefault(value)

    private fun sanitizeTag(input: String): String =
        input.filterNot { it.isISOControl() || it in '\u202a'..'\u202e' || it in '\u2066'..'\u2069' }
            .trim().take(60)

    /** Parse one `dns://host[:port]?type=<transport>[&path=<path>][#remark]`. */
    fun parse(line: String): Node? {
        val trimmed = line.trim()
        if (!trimmed.startsWith("dns://", ignoreCase = true)) return null
        if (trimmed.any(Char::isISOControl)) return null
        val uri = runCatching { URI(trimmed) }.getOrNull() ?: return null
        if (uri.userInfo != null) return null
        val host = uri.host?.trim('[', ']')?.takeIf { it.isNotBlank() } ?: return null
        if (uri.port == 0 || uri.port > 65535) return null
        var transport: String? = null
        var path: String? = null
        uri.rawQuery?.split('&')?.forEach { pair ->
            if (pair.isEmpty()) return@forEach
            val key = pair.substringBefore('=').lowercase()
            val value = decode(pair.substringAfter('=', ""))
            when (key) {
                "type" -> transport = value.trim().lowercase()
                "path" -> if (value.isNotEmpty()) path = value
            }
        }
        val type = transport?.takeIf { it in TRANSPORTS } ?: return null
        val name = sanitizeTag(decode(uri.rawFragment.orEmpty())).ifBlank { sanitizeTag(host) }
        val out = JSONObject()
            .put("type", "smartdns")
            .put("tag", name.ifBlank { host })
            .put("server", host)
            .put("transport", type)
        if (uri.port > 0) out.put("server_port", uri.port)
        if (type in setOf("https", "h3")) {
            path?.let { raw ->
                val normalized = if (raw.startsWith("/")) raw else "/$raw"
                if (normalized.any(Char::isISOControl)) return null
                out.put("path", normalized)
            }
        }
        return node(out)
    }

    /** Build a node from a validated smartdns outbound object. */
    fun node(out: JSONObject): Node? {
        val host = out.optString("server").trim().trim('[', ']')
        val transport = out.optString("transport").trim().lowercase()
        if (host.isBlank() || host.any(Char::isWhitespace) || transport !in TRANSPORTS) return null
        val port = out.optInt("server_port", 0)
        if (port !in 0..65535) return null
        val clean = JSONObject()
            .put("type", "smartdns")
            .put("tag", sanitizeTag(out.optString("tag")).ifBlank { host })
            .put("server", host)
            .put("transport", transport)
        if (port > 0) clean.put("server_port", port)
        if (transport in setOf("https", "h3")) {
            val path = out.optString("path")
            if (path.isNotEmpty()) {
                if (!path.startsWith("/") || path.any(Char::isISOControl)) return null
                clean.put("path", path)
            }
        }
        val wrapped = JSONObject().put("_out", clean)
        val id = MessageDigest.getInstance("SHA-256")
            .digest(wrapped.toString().toByteArray())
            .joinToString("") { "%02x".format(it) }.take(24)
        val defaultPort = when (transport) {
            "https", "h3" -> 443
            "tls", "quic" -> 853
            else -> 53
        }
        return Node(id, clean.optString("tag"), "smartdns", host,
            if (port > 0) port else defaultPort, wrapped.toString())
    }

    private fun decodeLayers(raw: String): String {
        var text = raw.trim()
        repeat(3) {
            val compact = text.filterNot(Char::isWhitespace)
            if (compact.isEmpty() || !compact.all {
                    it.isLetterOrDigit() || it in "+/-_="
                }) return text
            val decoded = runCatching {
                String(Base64.getMimeDecoder().decode(compact.replace('-', '+').replace('_', '/')), Charsets.UTF_8).trim()
            }.getOrNull()
            if (decoded.isNullOrEmpty() || decoded == text) return text
            text = decoded
        }
        return text
    }

    /**
     * Separate `dns://` entries from a subscription body (plain or
     * Base64 layers). Returns the remaining body and the Smart DNS
     * nodes, https first like desktop.
     */
    fun split(input: String): Pair<String, List<Node>> {
        val decoded = decodeLayers(input)
        if (!decoded.contains("dns://", ignoreCase = true)) return input to emptyList()
        val entries = mutableListOf<Node>()
        val rest = mutableListOf<String>()
        var saw = false
        for (line in decoded.lines()) {
            val trimmed = line.trim()
            if (trimmed.startsWith("dns://", ignoreCase = true)) {
                saw = true
                parse(trimmed)?.let { entries += it }
            } else rest += line
        }
        if (!saw) return input to emptyList()
        val rank = mapOf("https" to 0, "h3" to 1, "tls" to 2, "quic" to 3, "tcp" to 4, "udp" to 5)
        entries.sortBy { rank[JSONObject(it.outbound).optJSONObject("_out")?.optString("transport")] ?: 9 }
        return rest.filter { it.isNotBlank() }.joinToString("\n") to entries.distinctBy { it.id }
    }

    /** Resolver address for the core's remote-dns-address setting. */
    fun dnsAddress(node: Node): String {
        val out = JSONObject(node.outbound).optJSONObject("_out") ?: JSONObject()
        val transport = out.optString("transport", "https")
        val host = out.optString("server")
        val hostFmt = if (':' in host && !host.startsWith("[")) "[$host]" else host
        val port = out.optInt("server_port", 0)
        val path = if (transport in setOf("https", "h3")) out.optString("path") else ""
        return transport + "://" + hostFmt + (if (port > 0) ":$port" else "") + path
    }
}
