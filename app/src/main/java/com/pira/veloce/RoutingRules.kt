/**
 * User-defined routing rules. Rules are evaluated top to bottom;
 * the first enabled rule that matches decides proxy, direct or
 * block. They are sent to the core in its route-rule settings,
 * ahead of the built-in region rule.
 */
package com.pira.veloce

import java.util.UUID
import org.json.JSONArray
import org.json.JSONObject

/** One user-defined routing rule (see the file header). */
data class CustomRule(
    val id: String = UUID.randomUUID().toString(),
    val name: String = "",
    val enabled: Boolean = true,
    val action: String = "proxy", // proxy | direct | block
    val domainSuffixes: String = "", // comma-separated
    val domainKeywords: String = "",
    val ipCidrs: String = "",
    val ports: String = "", // comma-separated ports or ranges a:b
    val packageNames: String = "", // Android apps
    val processNames: String = "",
    val network: String = "", // "" | tcp | udp
) {
    fun json() =
        JSONObject()
            .put("id", id)
            .put("name", name)
            .put("enabled", enabled)
            .put("action", action)
            .put("domainSuffixes", domainSuffixes)
            .put("domainKeywords", domainKeywords)
            .put("ipCidrs", ipCidrs)
            .put("ports", ports)
            .put("packageNames", packageNames)
            .put("processNames", processNames)
            .put("network", network)

    val summary: String
        get() =
            listOf(
                    domainSuffixes,
                    domainKeywords,
                    ipCidrs,
                    ports,
                    packageNames,
                    processNames,
                )
                .firstOrNull { it.isNotBlank() }
                .orEmpty()

    companion object {
        fun read(j: JSONObject) =
            CustomRule(
                id = j.optString("id").ifBlank { UUID.randomUUID().toString() },
                name = j.optString("name"),
                enabled = j.optBoolean("enabled", true),
                action =
                    j.optString("action").takeIf { it in setOf("proxy", "direct", "block") }
                        ?: "proxy",
                domainSuffixes = j.optString("domainSuffixes"),
                domainKeywords = j.optString("domainKeywords"),
                ipCidrs = j.optString("ipCidrs"),
                ports = j.optString("ports"),
                packageNames = j.optString("packageNames"),
                processNames = j.optString("processNames"),
                network =
                    j.optString("network").takeIf { it in setOf("tcp", "udp") }.orEmpty(),
            )
    }
}

/** Validates rules and renders them for the core. */
object RoutingRules {
    fun csv(value: String): List<String> =
        value.split(',', '\n').map { it.trim() }.filter { it.isNotEmpty() }

    // Translated-message key, or "" when valid.
    fun error(rule: CustomRule): String {
        if (rule.action !in setOf("proxy", "direct", "block"))
            return "Invalid routing rule action"
        if (rule.network !in setOf("", "tcp", "udp"))
            return "Invalid routing rule network"
        val hasCondition =
            listOf(
                    rule.domainSuffixes,
                    rule.domainKeywords,
                    rule.ipCidrs,
                    rule.ports,
                    rule.packageNames,
                    rule.processNames,
                )
                .any { it.isNotBlank() }
        if (!hasCondition) return "Add at least one condition to the rule"
        for (domain in csv(rule.domainSuffixes) + csv(rule.domainKeywords)) {
            val clean = cleanDomain(domain)
            if (clean.isEmpty() || clean.any { it.isWhitespace() })
                return "Invalid domain in routing rule"
        }
        for (cidr in csv(rule.ipCidrs)) if (!isCidr(cidr))
            return "Invalid IP or CIDR in routing rule"
        for (port in csv(rule.ports)) {
            val parts = port.split(':', '-').map { it.trim() }
            val ok =
                parts.size in 1..2 &&
                    parts.all { (it.toIntOrNull() ?: 0) in 1..65535 } &&
                    (parts.size == 1 ||
                        parts[0].toInt() <= parts[1].toInt())
            if (!ok) return "Invalid port in routing rule"
        }
        for (pkg in csv(rule.packageNames))
            if (!Regex("^[A-Za-z][A-Za-z0-9_]*(\\.[A-Za-z0-9_]+)+$").matches(pkg))
                return "Invalid package name in routing rule"
        return ""
    }

    private fun isCidr(value: String): Boolean {
        val ip = value.substringBefore('/').trim()
        val v6 = ':' in ip
        val ipOk =
            if (v6) ip.all { it in "0123456789abcdefABCDEF:." } && ":::" !in ip
            else {
                val parts = ip.split('.')
                parts.size == 4 &&
                    parts.all {
                        it.isNotEmpty() && it.all(Char::isDigit) &&
                            (it.toIntOrNull() ?: 256) in 0..255
                    }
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

    // "https://*.Example.com:443/path" -> "example.com": users paste
    // domains in every shape; the core wants a bare suffix/keyword.
    fun cleanDomain(value: String): String =
        value.trim().lowercase()
            .substringAfter("://")
            .substringBefore('/')
            .substringBefore(':')
            .removePrefix("*.")
            .removePrefix(".")

    /**
     * One rule in the core's route-rule settings format: exactly the
     * proto3 JSON fields of the core's RouteRule (route_rule.proto).
     * Anything else breaks start: network is an enum string, not an
     * array, single ports ride in port_range, and plural aliases are
     * not fields (v1.0.30 sent all three wrong shapes, so a custom
     * rule could stop every config from starting).
     */
    fun coreRule(rule: CustomRule, order: Int): JSONObject {
        val out =
            JSONObject()
                .put("list_order", order)
                .put("enabled", rule.enabled)
                .put("name", rule.name.ifBlank { "custom" })
                .put("outbound", rule.action)
        fun putList(key: String, values: List<String>) {
            if (values.isNotEmpty()) out.put(key, JSONArray(values))
        }
        putList(
            "domain_suffix",
            csv(rule.domainSuffixes).map { cleanDomain(it) }
                .filter { it.isNotEmpty() },
        )
        putList(
            "domain_keyword",
            csv(rule.domainKeywords).map { cleanDomain(it) }
                .filter { it.isNotEmpty() },
        )
        putList("ip_cidr", csv(rule.ipCidrs).map { cidr(it) })
        val ranges =
            csv(rule.ports).map { port ->
                val parts = port.split(':', '-').map { it.trim() }
                if (parts.size == 2) parts[0] + ":" + parts[1] else parts[0]
            }
        putList("port_range", ranges)
        putList("package_name", csv(rule.packageNames))
        putList("process_name", csv(rule.processNames))
        if (rule.network.isNotBlank()) out.put("network", rule.network)
        return out
    }
}
