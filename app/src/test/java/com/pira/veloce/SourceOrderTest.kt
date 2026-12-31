package com.pira.veloce

import org.junit.Assert.assertEquals
import org.junit.Test

class SourceOrderTest {
    private fun src(id: String) = Source(id, id, "", 0L, emptyList())
    private val profile = Profile(sources = listOf(src("a"), src("b"), src("c")))

    @Test fun moveDown() =
        assertEquals(listOf("b", "a", "c"), profile.moveSource("a", 1).sources.map { it.id })

    @Test fun moveUp() =
        assertEquals(listOf("a", "c", "b"), profile.moveSource("c", -1).sources.map { it.id })

    @Test fun edgesStay() {
        assertEquals(listOf("a", "b", "c"), profile.moveSource("a", -1).sources.map { it.id })
        assertEquals(listOf("a", "b", "c"), profile.moveSource("c", 1).sources.map { it.id })
        assertEquals(listOf("a", "b", "c"), profile.moveSource("x", 1).sources.map { it.id })
    }
}
