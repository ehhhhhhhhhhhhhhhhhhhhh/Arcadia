package com.bibliotecayt

import com.bibliotecayt.data.StaleCand
import com.bibliotecayt.data.lastUsedAt
import com.bibliotecayt.data.staleDownloads
import org.junit.Assert.assertEquals
import org.junit.Test

class StaleLogicTest {
    private val day = 24L * 60 * 60 * 1000
    private val now = 1_000 * day

    @Test fun onlyOldUnplayedDownloadsAreSuggestedBiggestFirst() {
        val l = staleDownloads(listOf(
            StaleCand("new", 9, now - 10 * day),
            StaleCand("oldSmall", 1, now - 200 * day),
            StaleCand("oldBig", 5, now - 400 * day)
        ), now)
        assertEquals(listOf("oldBig", "oldSmall"), l.map { it.videoId })
    }

    @Test fun favoritesAreNeverSuggested() {
        val l = staleDownloads(listOf(StaleCand("fav", 5, 0L), StaleCand("x", 5, 0L)), now, protectedIds = setOf("fav"))
        assertEquals(listOf("x"), l.map { it.videoId })
    }

    @Test fun listeningResetsTheClock() {
        assertEquals(now - 5 * day, lastUsedAt(now - 300 * day, now - 5 * day))
        assertEquals(now - 300 * day, lastUsedAt(now - 300 * day, null))
        assertEquals(0, staleDownloads(listOf(StaleCand("a", 1, lastUsedAt(now - 300 * day, now - 5 * day))), now).size)
    }

    @Test fun exactBoundaryCounts() {
        assertEquals(1, staleDownloads(listOf(StaleCand("a", 1, now - 180 * day)), now).size)
        assertEquals(0, staleDownloads(listOf(StaleCand("a", 1, now - 179 * day)), now).size)
    }
}
