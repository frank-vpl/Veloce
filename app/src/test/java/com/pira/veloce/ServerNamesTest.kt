/**
 * Unit tests for duplicate server naming (`Name § 2` from the
 * Hiddify (x-ray, sing-box) core shows as `Name (2)`) and for the
 * Servers page opening on the selected config's subscription.
 */
package com.pira.veloce

import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test

class ServerNamesTest {
    private fun node(id: String, name: String) =
        Node(id, name, "vless", "example.com", 443, """{"_out":{"tag":"$name"}}""")

    @Test
    fun sectionMarkerBecomesParenthesisedNumber() {
        assertEquals("Super Tunnel 1 (2)", displayNodeName("Super Tunnel 1 § 2"))
        assertEquals("A (12)", displayNodeName("A § 12"))
        assertEquals("A (3)", displayNodeName("A§3"))
        assertEquals("A (2) (3)", displayNodeName("A § 2 § 3"))
        assertEquals("(2)", displayNodeName("§ 2"))
    }

    @Test
    fun otherNamesAreUntouched() {
        for (name in listOf("A", "A (2)", "A § B", "§", "A §", "Server § 2 backup"))
            assertEquals(name, displayNodeName(name))
    }

    @Test
    fun duplicatesAreNumberedKeepingIds() {
        val nodes =
            listOf(
                node("1", "Name"),
                node("2", "Name § 2"),
                node("3", "Name (2)"),
                node("4", "Name"),
                node("5", "Other"),
                node("6", "Other"),
            )
        val named = uniqueNodeNames(nodes)
        assertEquals(
            listOf("Name", "Name (2)", "Name (3)", "Name (4)", "Other", "Other (2)"),
            named.map { it.name },
        )
        assertEquals(nodes.map { it.id }, named.map { it.id })
        assertEquals(nodes.map { it.outbound }, named.map { it.outbound })
    }

    @Test
    fun storedNamesRepairOnLoad() {
        // A source saved by an older version, `§` names and all.
        val stored =
            Source(
                "sub",
                "Sub",
                "https://example.com/sub",
                1L,
                listOf(node("1", "Name"), node("2", "Name § 2"), node("3", "Name (2)")),
            )
        val loaded = Source.read(JSONObject(stored.json().toString()))
        assertEquals(listOf("Name", "Name (2)", "Name (3)"), loaded.nodes.map { it.name })
        assertEquals(listOf("1", "2", "3"), loaded.nodes.map { it.id })
        // The stored outbound keeps its original core tag.
        assertTrue(loaded.nodes[1].outbound.contains("Name § 2"))
    }

    @Test
    fun localGroupDuplicatesAreNumbered() {
        val profile =
            Profile(
                listOf(
                    Source(
                        "local",
                        "Local",
                        "",
                        1L,
                        listOf(node("1", "Name")),
                        local = true,
                    )
                ),
                selected = "1",
            )
        val next = profile.withLocalNodes(listOf(node("2", "Name")), "local", "")
        val nodes = next.sources.single().nodes
        assertEquals(listOf("Name", "Name (2)"), nodes.map { it.name })
        assertEquals("1", next.selected)
    }

    @Test
    fun serversOpenOnSelectedConfigsSubscription() {
        val remote =
            Source("remote", "Remote", "https://example.com/sub", 1L, listOf(node("a", "A")))
        val local =
            Source("local", "Local", "", 1L, listOf(node("b", "B")), local = true)
        val manual = Source("manual", "C", "", 1L, listOf(node("c", "C")), manual = true)
        val sources = listOf(remote, local, manual)
        assertEquals("remote", Profile(sources, "a").initialServerSourceId)
        assertEquals("local", Profile(sources, "b").initialServerSourceId)
        assertEquals("manual", Profile(sources, "c").initialServerSourceId)
        // No selection, or a selection that is gone: open on All.
        assertEquals("", Profile(sources, "").initialServerSourceId)
        assertEquals("", Profile(sources, "gone").initialServerSourceId)
        assertEquals("", Profile(emptyList(), "a").initialServerSourceId)
    }
}
