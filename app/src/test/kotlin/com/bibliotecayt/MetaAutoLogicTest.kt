package com.bibliotecayt

import com.bibliotecayt.data.*
import org.junit.Assert.*
import org.junit.Test

class MetaAutoLogicTest {
    private fun r(id: Long, v: String, al: String? = "A", y: Int = 2020, g: String? = "Pop") = MetaRow(id, v, al, y, g)
    private val day = 24L * 3600_000

    @Test fun completeSongsAreSkipped() {
        assertTrue(metaBatch(listOf(r(1, "a")), emptyMap(), 0).isEmpty())
    }

    @Test fun missingGenreAloneNowCounts() {
        assertTrue(metaNeeds("A", 2020, null))
        assertTrue(metaNeeds("A", 0, "Pop"))
        assertTrue(metaNeeds(" ", 2020, "Pop"))
        assertFalse(metaNeeds("A", 2020, "Pop"))
        assertEquals(1, metaBatch(listOf(r(1, "a", g = null)), emptyMap(), 0).size)
    }

    @Test fun recentlyTriedWaitsTwoWeeks() {
        val rows = listOf(r(1, "a", y = 0))
        assertTrue(metaBatch(rows, mapOf("a" to 100L), 100L + 13 * day).isEmpty())
        assertEquals(1, metaBatch(rows, mapOf("a" to 100L), 100L + 15 * day).size)
    }

    @Test fun neverTriedFirstAndCapped() {
        val rows = (1..50).map { r(it.toLong(), "v$it", y = 0) }
        val tried = mapOf("v1" to 5L, "v2" to 1L)
        val b = metaBatch(rows, tried, 100 * day, max = 10)
        assertEquals(10, b.size)
        assertTrue(b.none { it.videoId == "v1" || it.videoId == "v2" })
        assertTrue(metaBatch(rows.take(2), tried, 100 * day).map { it.videoId } == listOf("v2", "v1"))
    }

    @Test fun rowsWithoutVideoIdAreIgnored() {
        assertTrue(metaBatch(listOf(r(1, "", y = 0)), emptyMap(), 0).isEmpty())
    }
}
