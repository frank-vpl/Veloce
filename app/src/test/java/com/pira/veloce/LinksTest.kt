/**
 * Unit tests for share links, release ordering and settings round-trips.
 */
package com.pira.veloce

import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test

class LinksTest {
    @Test
    fun roundTrips() {
        for (url in
            listOf(
                "https://example.org/a?x=a%2Bb&c=d",
                "http://192.168.1.9:8080/sub",
                "http://[2001:db8::3]:8090/a",
            )) {
            val link = Subscriptions.create(url, "Iran + EU")
            val got = Subscriptions.read(link)!!
            assertEquals(Subscriptions.checked(url).toString(), got.url)
            assertEquals("Iran + EU", got.name)
        }
        assertEquals(
            "http://127.0.0.1:8080/a",
            Subscriptions.read("veloce://http://127.0.0.1:8080/a")?.url,
        )
    }

    @Test
    fun rejectOtherSchemes() {
        for (x in
            listOf(
                "veloce://import?url=file:///etc/hosts",
                "veloce://add?url=javascript:x",
                "veloce://import?url=http://a&url=https://b",
                "veloce://https://u:p@a.test/x",
                "other://add?url=http://a",
            )) {
            assertNull(Subscriptions.read(x))
        }
    }

    @Test
    fun releaseOrder() {
        assertTrue(Releases.compare("v1.10.0", "1.9.9") > 0)
        assertTrue(Releases.compare("v0.9", "1.0.0") < 0)
        assertEquals(0, Releases.compare("v1.0.0+build42", "1.0"))
        assertTrue(Releases.result("{\"tag_name\":\"v1.1.0\"}", "1.0.9").available)
        assertTrue(
            runCatching { Releases.result("{\"tag_name\":\"v1.0.1-beta\"}", "1.0") }.isFailure
        )
    }

    @Test
    fun settingsRoundTrip() {
        assertEquals("warn", Policy().logLevel)
        val p =
            Policy(
                shareLan = true,
                lanPort = 8090,
                lanPassword = "sample-pw-only",
                autoUpdate = true,
                fakeDns = true,
                fragment = "record",
                mux = "smux",
                warmDelay = true,
                mtu = 1420,
            )
        assertEquals(p, Policy.read(JSONObject(p.json().toString())))
    }

    @Test
    fun schemaReferences() {
        val defs = JSONObject().put("Name", JSONObject().put("type", "string"))
        val cat = Catalog(JSONObject().put("\$defs", defs))
        assertEquals("string", cat.primitive(JSONObject().put("\$ref", "#/\$defs/Name"), null))
    }
}
