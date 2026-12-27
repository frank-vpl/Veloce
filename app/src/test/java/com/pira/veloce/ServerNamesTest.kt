/**
 * Unit tests for duplicate server naming (the core's `Name § 2`
 * marker is stripped and no number is added, so duplicates show
 * the identical name) and for the Servers page opening on the
 * selected config's subscription.
 */
package com.pira.veloce

import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test

class ServerNamesTest {
    private fun node(id: String, name: String) =
        Node(id, name, "vless", "example.com", 443, """{"_out":{"tag":"$name"}}""")

    @Test
    fun sectionMarkerIsStrippedWithNoNumber() {
        assertEquals("Super Tunnel 1", displayNodeName("Super Tunnel 1 § 2"))
        assertEquals("A", displayNodeName("A § 12"))
        assertEquals("A", displayNodeName("A§3"))
        assertEquals("A", displayNodeName("A § 2 § 3"))
        assertEquals("", displayNodeName("§ 2"))
    }

    @Test
    fun otherNamesAreUntouched() {
        for (name in listOf("A", "A (2)", "A (1)", "A § B", "§", "A §", "Server § 2 backup"))
            assertEquals(name, displayNodeName(name))
    }

    @Test
    fun duplicatesShowIdenticalNameKeepingIds() {
        val nodes =
            listOf(
                node("1", "Name"),
                node("2", "Name § 2"),
                node("3", "Name (2)"),
                node("4", "Name"),
                node("5", "Other"),
                node("6", "Other"),
            )
        val cleaned = cleanNodeNames(nodes)
        assertEquals(
            listOf("Name", "Name", "Name", "Name", "Other", "Other"),
            cleaned.map { it.name },
        )
        assertEquals(nodes.map { it.id }, cleaned.map { it.id })
        assertEquals(nodes.map { it.outbound }, cleaned.map { it.outbound })
    }

    @Test
    fun storedNamesRepairOnLoad() {
        // A source saved by an older version: `§` names from the
        // core and `(N)` numbering added by 1.0.41.
        val stored =
            Source(
                "sub",
                "Sub",
                "https://example.com/sub",
                1L,
                listOf(
                    node("1", "Name"),
                    node("2", "Name § 2"),
                    node("3", "Name (2)"),
                    node("4", "Name (3)"),
                ),
            )
        val loaded = Source.read(JSONObject(stored.json().toString()))
        assertEquals(listOf("Name", "Name", "Name", "Name"), loaded.nodes.map { it.name })
        assertEquals(listOf("1", "2", "3", "4"), loaded.nodes.map { it.id })
        // The stored outbound keeps its original core tag.
        assertTrue(loaded.nodes[1].outbound.contains("Name § 2"))
    }

    @Test
    fun genuinelyUniqueParenthesisedNameIsKept() {
        // No base name beside it: `Name (2)` is the config's own
        // name and stays, on clean and on load.
        val nodes = listOf(node("1", "Name (2)"), node("2", "Other"), node("3", "Another (3)"))
        assertEquals(nodes.map { it.name }, cleanNodeNames(nodes).map { it.name })
        val stored = Source("sub", "Sub", "https://example.com/sub", 1L, nodes)
        val loaded = Source.read(JSONObject(stored.json().toString()))
        assertEquals(nodes.map { it.name }, loaded.nodes.map { it.name })
        assertEquals(nodes.map { it.id }, loaded.nodes.map { it.id })
    }

    @Test
    fun localGroupDuplicatesAreNotNumbered() {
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
        val next = profile.withLocalNodes(listOf(node("2", "Name § 2")), "local", "")
        val nodes = next.sources.single().nodes
        assertEquals(listOf("Name", "Name"), nodes.map { it.name })
        assertEquals("1", next.selected)
    }

    @Test
    fun editFormStartsWithConfigNameNotSubscriptionName() {
        // Regression: an Aether config named by the user inside a
        // local subscription opened its edit form with the group's
        // name in the Name field, and saving renamed the config.
        val aether = node("a1", "My Aether")
        val local =
            Source(
                "local",
                "My Group",
                "",
                1L,
                listOf(aether, node("v1", "Other")),
                local = true,
            )
        assertEquals("My Aether", configEditName(aether, local))
        // Legacy single-config source opened without its node: the
        // config's own name still wins over the source name.
        val solo = Source("solo", "Group Name", "", 1L, listOf(aether))
        assertEquals("My Aether", configEditName(null, solo))
        // Adding a brand-new config starts empty.
        assertEquals("", configEditName(null, null))
        // Saving an edit inside a local subscription keeps the
        // group name, the config id and the selection.
        val profile = Profile(listOf(local), selected = "a1")
        val edited = aether.copy(name = "Renamed")
        val next = profile.replacingNode(local, aether, edited)
        assertEquals("My Group", next.sources.single().name)
        assertEquals(listOf("a1", "v1"), next.sources.single().nodes.map { it.id })
        assertEquals("Renamed", next.sources.single().nodes.first().name)
        assertEquals("a1", next.selected)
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
