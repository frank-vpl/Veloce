// Data models shared across the app: nodes, profiles and settings.
package com.pira.veloce

import org.json.JSONArray
import org.json.JSONObject

data class Node(
    val id: String,
    val name: String,
    val kind: String,
    val server: String,
    val port: Int,
    val outbound: String,
) {
    fun json() =
        JSONObject()
            .put("ID", id)
            .put("Name", name)
            .put("Type", kind)
            .put("Server", server)
            .put("Port", port)
            .put("Out", JSONObject(outbound))

    val displayKind
        get() =
            when (kind) {
                "shadowsocks" -> "Shadowsocks"
                "hysteria2" -> "Hysteria 2"
                "vmess" -> "VMess"
                "trojan" -> "Trojan"
                else -> kind.uppercase()
            }

    val plain
        get() =
            kind == "native" ||
                kind in setOf("http", "socks", "vless", "trojan") &&
                    JSONObject(outbound).let {
                        (it.optJSONObject("_out") ?: it)
                            .optJSONObject("tls")
                            ?.optBoolean("enabled") != true
                    }

    companion object {
        fun read(j: JSONObject) =
            Node(
                j.getString("ID"),
                j.getString("Name"),
                j.getString("Type"),
                j.getString("Server"),
                j.getInt("Port"),
                j.getJSONObject("Out").toString(),
            )
    }
}

data class Source(
    val id: String,
    val name: String,
    val url: String,
    val updated: Long,
    val nodes: List<Node>,
    val manual: Boolean = false,
) {
    fun json() =
        JSONObject()
            .put("id", id)
            .put("name", name)
            .put("url", url)
            .put("manual", manual)
            .put("updated", updated)
            .put("nodes", JSONArray(nodes.map { it.json() }))

    companion object {
        fun read(j: JSONObject) =
            Source(
                j.getString("id"),
                j.getString("name"),
                j.getString("url"),
                j.getLong("updated"),
                j.getJSONArray("nodes").objects().map { Node.read(it) },
                j.optBoolean("manual", false),
            )
    }
}

fun JSONArray.objects() = List(length()) { getJSONObject(it) }

data class Policy(
    val dns: String = "tcp://8.8.8.8",
    val bootstrap: String = "1.1.1.1",
    val dnsDirect: Boolean = false,
    val noCache: Boolean = false,
    val strategy: String = "prefer_ipv6",
    val mtu: Int = 9000,
    val stack: String = "mixed",
    val bypassLan: Boolean = false,
    val regionRoutingMode: String = "off",
    val region: String = "ir",
    val geoIp: Boolean = true,
    val geoSite: Boolean = true,
    val mode: String = "all",
    val packages: Set<String> = emptySet(),
    val accent: Int = 0,
    val motion: Boolean = true,
    val refresh: Boolean = false,
    val fakeDns: Boolean = false,
    val mux: String = "off",
    val muxStreams: Int = 8,
    val muxPadding: Boolean = false,
    val fragment: String = "off",
    val fragmentDelay: Int = 500,
    val logLevel: String = "warn",
    val probeUrl: String = "http://captive.apple.com/hotspot-detect.html",
    val warmDelay: Boolean = false,
    val probeTimeout: Int = 8,
    val testType: String = "url",
    val autoUpdate: Boolean = false,
    val shareLan: Boolean = false,
    val lanPort: Int = 2080,
    val lanPassword: String = "",
    val language: String = "en",
) {
    fun json() =
        JSONObject()
            .put("DNS", dns)
            .put("Bootstrap", bootstrap)
            .put("DNSDirect", dnsDirect)
            .put("NoCache", noCache)
            .put("IPStrategy", strategy)
            .put("MTU", mtu)
            .put("Stack", stack)
            .put("BypassLAN", bypassLan)
            .put("Iran", regionRoutingMode)
            .put("Region", region)
            .put("GeoIP", geoIp)
            .put("GeoSite", geoSite)
            .put("mode", mode)
            .put("packages", JSONArray(packages.toList()))
            .put("accent", accent)
            .put("motion", motion)
            .put("refresh", refresh)
            .put("FakeDNS", fakeDns)
            .put("Mux", mux)
            .put("MuxStreams", muxStreams)
            .put("MuxPadding", muxPadding)
            .put("Fragment", fragment)
            .put("FragmentDelay", fragmentDelay)
            .put("LogLevel", logLevel)
            .put("ProbeURL", probeUrl)
            .put("WarmDelay", warmDelay)
            .put("ProbeTimeout", probeTimeout)
            .put("TestType", testType)
            .put("autoUpdate", autoUpdate)
            .put("ShareLAN", shareLan)
            .put("LANPort", lanPort)
            .put("LANPassword", lanPassword)
            .put("language", language)

    val appSummary
        get() =
            when (mode) {
                "only" -> "Only " + packages.size + " selected"
                "except" -> packages.size.toString() + " excluded"
                else -> "All apps"
            }

    val regionName
        get() =
            when (region) {
                "cn" -> "China"
                "ru" -> "Russia"
                "af" -> "Afghanistan"
                "id" -> "Indonesia"
                "tr" -> "Turkey"
                "br" -> "Brazil"
                "other" -> "Other"
                else -> "Iran"
            }

    val regionFlag
        get() =
            when (region) {
                "cn" -> "🇨🇳"
                "ru" -> "🇷🇺"
                "af" -> "🇦🇫"
                "id" -> "🇮🇩"
                "tr" -> "🇹🇷"
                "br" -> "🇧🇷"
                "other" -> "🌍"
                else -> "🇮🇷"
            }

    val regionRoutingSummary
        get() =
            when (regionRoutingMode) {
                "auto" -> "Automatic"
                "custom" ->
                    listOfNotNull("GeoIP".takeIf { geoIp }, "GeoSite".takeIf { geoSite })
                        .joinToString(" + ")
                        .ifEmpty { "None selected" }
                else -> "Disabled"
            }

    companion object {
        fun read(j: JSONObject): Policy {
            val a = j.optJSONArray("packages") ?: JSONArray()
            return Policy(
                j.getString("DNS"),
                j.getString("Bootstrap"),
                j.getBoolean("DNSDirect"),
                j.getBoolean("NoCache"),
                j.getString("IPStrategy"),
                j.getInt("MTU"),
                j.getString("Stack"),
                j.getBoolean("BypassLAN"),
                j.getString("Iran"),
                j.optString(
                    "Region",
                    if (j.getString("Iran") == "off") "ir" else "ir",
                ),
                j.getBoolean("GeoIP"),
                j.getBoolean("GeoSite"),
                j.getString("mode"),
                List(a.length()) { a.getString(it) }.toSet(),
                j.optInt("accent", 0),
                j.optBoolean("motion", true),
                j.optBoolean("refresh", false),
                j.optBoolean("FakeDNS", false),
                j.optString("Mux", "off"),
                j.optInt("MuxStreams", 8),
                j.optBoolean("MuxPadding", false),
                j.optString("Fragment", "off"),
                j.optInt("FragmentDelay", 500),
                j.optString("LogLevel", "warn"),
                j.optString("ProbeURL", "https://www.gstatic.com/generate_204"),
                j.optBoolean("WarmDelay", false),
                j.optInt("ProbeTimeout", 8),
                j.optString("TestType", "url"),
                j.optBoolean("autoUpdate", false),
                j.optBoolean("ShareLAN", false),
                j.optInt("LANPort", 2080),
                j.optString("LANPassword", ""),
                j.optString("language", "en"),
            )
        }
    }
}

data class Profile(
    val sources: List<Source> = emptyList(),
    val selected: String = "",
    val favorites: Set<String> = emptySet(),
    val policy: Policy = Policy(),
) {
    val nodes by lazy { sources.flatMap { it.nodes }.distinctBy { it.id } }
    val current
        get() = nodes.find { it.id == selected }

    fun json() =
        JSONObject()
            .put("sources", JSONArray(sources.map { it.json() }))
            .put("selected", selected)
            .put("favorites", JSONArray(favorites.toList()))
            .put("policy", policy.json())

    companion object {
        fun read(j: JSONObject): Profile {
            val a = j.getJSONArray("favorites")
            return Profile(
                j.getJSONArray("sources").objects().map { Source.read(it) },
                j.getString("selected"),
                List(a.length()) { a.getString(it) }.toSet(),
                Policy.read(j.getJSONObject("policy")),
            )
        }
    }
}
