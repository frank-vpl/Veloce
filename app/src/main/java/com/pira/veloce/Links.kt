/**
 * Share-link and subscription parsing helpers.
 * Also the GitHub release check behind the in-app update note.
 */
package com.pira.veloce

import java.net.URI
import java.net.URLDecoder
import java.net.URLEncoder
import okhttp3.HttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import org.json.JSONObject

/** A subscription link handed to the app from outside. */
data class Incoming(val url: String, val name: String = "")

/** Validates and parses subscription / veloce:// links. */
object Subscriptions {
    fun checked(raw: String): HttpUrl {
        val text = raw.trim()
        require(text.length in 1..8192 && text.none { it.isISOControl() || it == '\\' })
        require(text.startsWith("http://", true) || text.startsWith("https://", true))
        val u = requireNotNull(text.toHttpUrlOrNull())
        require(u.username.isEmpty() && u.password.isEmpty() && u.fragment == null)
        require(u.host.isNotBlank() && u.port in 1..65535)
        return u
    }

    private fun decode(s: String) = URLDecoder.decode(s.replace("+", "%2B"), "UTF-8")

    fun read(text: String): Incoming? =
        runCatching {
                require(text.length <= 25000 && text.startsWith("veloce://", true))
                val tail = text.substring(9)
                val decoded =
                    when {
                        tail.startsWith("http://", true) || tail.startsWith("https://", true) ->
                            Incoming(tail)
                        tail.startsWith("https%3A", true) || tail.startsWith("http%3A", true) ->
                            Incoming(decode(tail))
                        else -> {
                            val u = URI(text)
                            require(
                                u.host?.lowercase() in setOf("add", "import", "sub", "subscribe")
                            )
                            require(u.rawFragment == null && u.rawUserInfo == null && u.port == -1)
                            val path = u.rawPath.orEmpty().trim('/')
                            val fields =
                                u.rawQuery
                                    .orEmpty()
                                    .split('&')
                                    .filter { it.isNotBlank() }
                                    .map {
                                        decode(it.substringBefore('=')) to
                                            decode(it.substringAfter('=', ""))
                                    }
                            val links =
                                fields.filter { it.first == "url" || it.first == "subscription" }
                            require(
                                links.size == 1 && path.isEmpty() ||
                                    links.isEmpty() && path.isNotBlank()
                            )
                            val name =
                                fields
                                    .firstOrNull { it.first == "name" }
                                    ?.second
                                    .orEmpty()
                                    .filterNot {
                                        it.isISOControl() ||
                                            Character.getType(it) == Character.FORMAT.toInt()
                                    }
                                    .take(60)
                            Incoming(links.firstOrNull()?.second ?: decode(path), name)
                        }
                    }
                Incoming(checked(decoded.url).toString(), decoded.name)
            }
            .getOrNull()

    fun create(url: String, name: String): String {
        fun encode(s: String) = URLEncoder.encode(s, "UTF-8").replace("+", "%20")
        return "veloce://import?url=" +
            encode(checked(url).toString()) +
            "&name=" +
            encode(name.take(60))
    }
}

/** Checks GitHub Releases for a newer Veloce version. */
object Releases {
    const val API = "https://api.github.com/repos/frank-vpl/veloce/releases/latest"
    const val REPO = "https://github.com/frank-vpl/veloce"
    const val URL = "$REPO/releases/latest"
    private val version =
        Regex("""^[vV]?([0-9]{1,9})\.([0-9]{1,9})(?:\.([0-9]{1,9}))?(?:\+[A-Za-z0-9.-]+)?$""")

    fun compare(left: String, right: String): Int {
        fun parts(value: String): List<Int> {
            val m = requireNotNull(version.matchEntire(value.trim()))
            return (1..3).map { m.groupValues[it].toIntOrNull() ?: 0 }
        }
        val l = parts(left)
        val r = parts(right)
        for (i in 0..2) if (l[i] != r[i]) return l[i].compareTo(r[i])
        return 0
    }

    fun result(json: String, installed: String): UpdateState {
        val j = JSONObject(json)
        require(!j.optBoolean("draft") && !j.optBoolean("prerelease"))
        val tag = j.getString("tag_name")
        val abi = android.os.Build.SUPPORTED_ABIS?.firstOrNull() ?: "universal"
        val assets = j.optJSONArray("assets")
        var download = URL
        if (assets != null) {
            for (i in 0 until assets.length()) {
                val a = assets.getJSONObject(i)
                if (a.optString("name").endsWith("-" + abi + ".apk"))
                    download = a.optString("browser_download_url", URL)
            }
        }
        return if (compare(tag, installed) > 0)
            UpdateState("Version " + tag + " is available", true, download = download)
        else UpdateState("Up to date · Latest release " + tag)
    }
}

/** Result of the update check, shown in Settings. */
data class UpdateState(
    val note: String = "Check GitHub Releases",
    val available: Boolean = false,
    val checking: Boolean = false,
    val download: String = Releases.URL,
)
